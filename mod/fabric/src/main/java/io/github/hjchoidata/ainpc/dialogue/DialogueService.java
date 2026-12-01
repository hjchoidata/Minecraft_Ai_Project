package io.github.hjchoidata.ainpc.dialogue;

import io.github.hjchoidata.ainpc.AiNpcMod;
import io.github.hjchoidata.ainpc.entity.HansEntity;
import io.github.hjchoidata.ainpc.net.ModPayloads;
import io.github.hjchoidata.ainpc.rules.Decision;
import io.github.hjchoidata.ainpc.rules.Effect;
import io.github.hjchoidata.ainpc.rules.Intent;
import io.github.hjchoidata.ainpc.rules.NpcReply;
import io.github.hjchoidata.ainpc.rules.PlayerRelationship;
import io.github.hjchoidata.ainpc.rules.QuestDefinition;
import io.github.hjchoidata.ainpc.rules.QuestState;
import io.github.hjchoidata.ainpc.rules.RulesEngine;
import io.github.hjchoidata.ainpc.rules.WorldFacts;
import io.github.hjchoidata.ainpc.state.RelationshipState;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * 대화 한 턴의 흐름 (서버 스레드 기준):
 *
 * <ol>
 *   <li>플레이어 발화 수신 → rules가 단계·허용 intent·후보 퀘스트를 계산해 요청을 만든다.</li>
 *   <li>사이드카를 비동기로 호출한다. 서버 틱은 기다리지 않는다.</li>
 *   <li>응답(또는 타임아웃 시 대체 대사)을 {@code server.execute}로 서버 스레드에 돌려,
 *       그 시점의 인벤토리로 rules가 최종 판정한다.</li>
 *   <li>판정이 만든 Effect만 적용하고, 대사를 클라이언트에 보낸다.</li>
 * </ol>
 */
public final class DialogueService {
    private static final int MAX_EVENTS = 5;
    private static final int MAX_UTTERANCE = 200;

    private final RulesEngine engine;
    private final SidecarClient sidecar;

    private final Map<UUID, String> sessions = new HashMap<>();
    private final Map<UUID, Integer> talkingTo = new HashMap<>();
    private final Set<UUID> inFlight = new HashSet<>();
    private final Map<UUID, Deque<String>> recentEvents = new HashMap<>();
    private final Map<UUID, List<String>> sessionEvents = new HashMap<>();
    private int fallbackIdx;

    public DialogueService(RulesEngine engine, SidecarClient sidecar) {
        this.engine = engine;
        this.sidecar = sidecar;
    }

    public RulesEngine engine() {
        return engine;
    }

    public PlayerRelationship relationship(ServerPlayerEntity player) {
        return RelationshipState.get(server(player)).get(player.getUuid(), engine);
    }

    // ---------- 대화 화면 ----------

    public void open(ServerPlayerEntity player, HansEntity npc) {
        PlayerRelationship rel = relationship(player);
        engine.onMeet(rel, day(player));
        markDirty(player);
        sessions.put(player.getUuid(), UUID.randomUUID().toString());
        talkingTo.put(player.getUuid(), npc.getId());
        ServerPlayNetworking.send(player, new ModPayloads.OpenDialogue(npc.getId()));
    }

    public void onClose(ServerPlayerEntity player) {
        UUID id = player.getUuid();
        String session = sessions.remove(id);
        talkingTo.remove(id);
        List<String> events = sessionEvents.remove(id);
        if (session == null) {
            return;
        }
        sidecar.endSession(new SidecarClient.SessionEnd(worldId(player), "hans", session,
                        new SidecarClient.Player(id.toString(), player.getName().getString()),
                        events == null ? List.of() : events))
                .exceptionally(e -> {
                    AiNpcMod.LOG.debug("대화 요약 저장 실패 (무시): {}", e.toString());
                    return null;
                });
    }

    public void onPlayerSay(ServerPlayerEntity player, int entityId, String rawText) {
        UUID id = player.getUuid();
        String text = rawText.strip();
        if (text.isEmpty() || !Integer.valueOf(entityId).equals(talkingTo.get(id)) || !inFlight.add(id)) {
            return; // 대화 중이 아니거나, 이전 요청이 아직 처리 중
        }
        if (text.length() > MAX_UTTERANCE) {
            text = text.substring(0, MAX_UTTERANCE);
        }
        final String utterance = text;
        MinecraftServer server = server(player);
        PlayerRelationship rel = relationship(player);
        WorldFacts facts = facts(player);

        SidecarClient.TurnRequest request = buildRequest(player, rel, facts, utterance);
        sidecar.turn(request)
                .handle((resp, error) -> {
                    if (error != null || resp == null || resp.reply() == null) {
                        AiNpcMod.LOG.warn("사이드카 응답 없음, 대체 대사 사용: {}", error == null ? "empty" : error.toString());
                        return new Turn(fallbackReply(), true);
                    }
                    return new Turn(resp.reply(), "fallback".equals(resp.source()));
                })
                .thenAccept(turn -> server.execute(() -> finishTurn(player, utterance, turn)));
    }

    private record Turn(NpcReply reply, boolean fallback) {}

    /** 서버 스레드. 응답이 도착한 "지금"의 인벤토리로 다시 판정한다. */
    private void finishTurn(ServerPlayerEntity player, String utterance, Turn turn) {
        inFlight.remove(player.getUuid());
        if (player.isRemoved()) {
            return;
        }
        PlayerRelationship rel = relationship(player);
        WorldFacts facts = facts(player);
        Decision decision = engine.adjudicate(rel, turn.reply(), facts);
        EffectApplier.apply(player, decision.effects());
        markDirty(player);
        recordEffects(player, decision.effects());
        DecisionLog.write(player.getUuidAsString(), utterance, turn.fallback() ? "fallback" : "llm", decision);

        String offered = "";
        String title = "";
        if (decision.applied() == Intent.OFFER_QUEST && decision.questId() != null) {
            offered = decision.questId();
            title = engine.content().quest(offered).title();
        }
        ServerPlayNetworking.send(player, new ModPayloads.NpcSay(turn.reply().say(),
                java.util.Objects.toString(turn.reply().emotion(), "neutral"), offered, title, turn.fallback()));
    }

    public void onAcceptQuest(ServerPlayerEntity player, String questId) {
        PlayerRelationship rel = relationship(player);
        List<Effect> effects = engine.acceptQuest(rel, questId);
        if (!effects.isEmpty()) {
            markDirty(player);
            recordEffects(player, effects);
        }
    }

    public boolean onAbandon(ServerPlayerEntity player, String questId) {
        List<Effect> effects = engine.abandonQuest(relationship(player), questId);
        if (effects.isEmpty()) {
            return false;
        }
        markDirty(player);
        recordEffects(player, effects);
        return true;
    }

    // ---------- 게임 이벤트 ----------

    public void onHit(ServerPlayerEntity player) {
        List<Effect> effects = engine.onNpcHit(relationship(player));
        markDirty(player);
        recordEffects(player, effects);
    }

    public void onKill(ServerPlayerEntity player, LivingEntity killed) {
        String entityId = Registries.ENTITY_TYPE.getId(killed.getType()).toString();
        engine.onKill(relationship(player), entityId);
        markDirty(player);
    }

    // ---------- 요청 조립 ----------

    private SidecarClient.TurnRequest buildRequest(ServerPlayerEntity player, PlayerRelationship rel,
                                                   WorldFacts facts, String utterance) {
        List<String> ready = engine.turnInReadyQuests(rel, facts);
        List<SidecarClient.QuestView> quests = new ArrayList<>();
        List<String> completed = new ArrayList<>();
        for (QuestDefinition q : engine.content().quests().values()) {
            QuestState s = rel.questState(q.id());
            switch (s) {
                case OFFERED, ACTIVE, READY_TO_TURN_IN -> quests.add(new SidecarClient.QuestView(
                        q.id(), q.title(), s.name(), engine.progressText(rel, q, facts)));
                case COMPLETED -> completed.add(q.id());
                default -> { }
            }
        }
        SidecarClient.Relationship relationship = new SidecarClient.Relationship(
                rel.affinity(), engine.tier(rel).name(), rel.firstMetDay(), rel.knownName(), quests, completed);
        List<String> intents = engine.allowedIntents(rel, facts).stream().map(Intent::wireName).toList();
        return new SidecarClient.TurnRequest(SidecarClient.SCHEMA_VERSION, worldId(player), "hans",
                sessions.getOrDefault(player.getUuid(), "none"),
                new SidecarClient.Player(player.getUuidAsString(), player.getName().getString()),
                utterance, relationship, intents, engine.offerableQuests(rel), ready,
                List.copyOf(recentEvents.getOrDefault(player.getUuid(), new ArrayDeque<>())));
    }

    private WorldFacts facts(ServerPlayerEntity player) {
        Map<String, Integer> inv = new HashMap<>();
        for (QuestDefinition q : engine.content().quests().values()) {
            if (q.type() == QuestDefinition.Type.FETCH) {
                inv.put(q.target(), EffectApplier.count(player.getInventory(), q.target()));
            }
        }
        return new WorldFacts(day(player), inv);
    }

    private void recordEffects(ServerPlayerEntity player, List<Effect> effects) {
        for (Effect e : effects) {
            String text = switch (e) {
                case Effect.QuestStateChanged q when q.to() == QuestState.COMPLETED ->
                        "플레이어가 부탁 '" + engine.content().quest(q.questId()).title() + "'을 끝냈다";
                case Effect.QuestStateChanged q when q.to() == QuestState.ACTIVE ->
                        "플레이어가 부탁 '" + engine.content().quest(q.questId()).title() + "'을 맡았다";
                case Effect.QuestStateChanged q when q.to() == QuestState.ABANDONED ->
                        "플레이어가 부탁 '" + engine.content().quest(q.questId()).title() + "'을 포기했다";
                case Effect.AffinityChanged a when a.reason().equals("npc_hit") -> "플레이어가 한스를 때렸다";
                default -> null;
            };
            if (text == null) {
                continue;
            }
            Deque<String> events = recentEvents.computeIfAbsent(player.getUuid(), k -> new ArrayDeque<>());
            events.addLast(text);
            while (events.size() > MAX_EVENTS) {
                events.removeFirst();
            }
            if (sessions.containsKey(player.getUuid())) {
                sessionEvents.computeIfAbsent(player.getUuid(), k -> new ArrayList<>()).add(text);
            }
        }
    }

    private NpcReply fallbackReply() {
        List<String> lines = engine.content().fallbackLines();
        return NpcReply.smallTalk(lines.get(fallbackIdx++ % lines.size()));
    }

    private static MinecraftServer server(Entity entity) {
        return entity.getServer();
    }

    private static long day(ServerPlayerEntity player) {
        return player.getWorld().getTimeOfDay() / 24000L;
    }

    private static String worldId(ServerPlayerEntity player) {
        return player.getServer().getSaveProperties().getLevelName();
    }

    private static void markDirty(ServerPlayerEntity player) {
        RelationshipState.get(player.getServer()).markDirty();
    }
}
