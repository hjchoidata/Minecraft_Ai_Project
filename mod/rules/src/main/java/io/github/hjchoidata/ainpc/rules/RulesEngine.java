package io.github.hjchoidata.ainpc.rules;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 게임 규칙의 유일한 결정자 (ADR-0002).
 *
 * <p>LLM 출력은 {@link #adjudicate}에 "제안"으로만 들어온다. 아이템 회수·보상 지급·
 * 퀘스트 상태 변경·호감도 계산은 모두 여기서 결정되고, 결과는 {@link Effect} 목록으로
 * 모드에 전달된다. 마인크래프트 클래스에 의존하지 않으므로 게임 없이 테스트·리플레이할 수 있다.
 */
public final class RulesEngine {
    private final Content content;
    private final RulesConfig rules;

    public RulesEngine(Content content) {
        this.content = content;
        this.rules = content.rules();
    }

    public Content content() {
        return content;
    }

    public PlayerRelationship newRelationship() {
        return new PlayerRelationship(rules.affinity().initial());
    }

    public Tier tier(PlayerRelationship rel) {
        return rules.tierOf(rel.affinity);
    }

    // ---------- 코드가 계산해 사이드카에 넘기는 값 ----------

    /** 지금 제안할 수 있는 퀘스트: 아직 시작 안 했거나 포기한 것 중 단계 조건을 채운 것. */
    public List<String> offerableQuests(PlayerRelationship rel) {
        Tier tier = tier(rel);
        if (!rules.tierRule(tier).canOfferQuests()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (QuestDefinition q : content.quests().values()) {
            QuestState s = rel.questState(q.id());
            boolean open = s == QuestState.AVAILABLE || s == QuestState.ABANDONED;
            if (open && tier.atLeast(q.minTier())) {
                out.add(q.id());
            }
        }
        return out;
    }

    /** 진행 중 퀘스트의 완료 조건을 게임 사실로 다시 계산해 ACTIVE ↔ READY_TO_TURN_IN을 맞춘다. */
    public void refreshReadiness(PlayerRelationship rel, WorldFacts facts) {
        for (QuestDefinition q : content.quests().values()) {
            QuestState s = rel.questState(q.id());
            if (s != QuestState.ACTIVE && s != QuestState.READY_TO_TURN_IN) {
                continue;
            }
            rel.quests.put(q.id(), conditionsMet(rel, q, facts) ? QuestState.READY_TO_TURN_IN : QuestState.ACTIVE);
        }
    }

    public List<String> turnInReadyQuests(PlayerRelationship rel, WorldFacts facts) {
        refreshReadiness(rel, facts);
        List<String> out = new ArrayList<>();
        for (QuestDefinition q : content.quests().values()) {
            if (rel.questState(q.id()) == QuestState.READY_TO_TURN_IN) {
                out.add(q.id());
            }
        }
        return out;
    }

    /** 이번 턴에 LLM이 고를 수 있는 intent. 단계 기본 목록 + 후보가 있을 때만 퀘스트 intent. */
    public Set<Intent> allowedIntents(PlayerRelationship rel, WorldFacts facts) {
        Set<Intent> out = EnumSet.noneOf(Intent.class);
        out.addAll(rules.tierRule(tier(rel)).baseIntents());
        if (!offerableQuests(rel).isEmpty()) {
            out.add(Intent.OFFER_QUEST);
        }
        if (!turnInReadyQuests(rel, facts).isEmpty()) {
            out.add(Intent.CHECK_TURN_IN);
        }
        return out;
    }

    public String progressText(PlayerRelationship rel, QuestDefinition q, WorldFacts facts) {
        int have = q.type() == QuestDefinition.Type.FETCH ? facts.count(q.target()) : rel.killProgress(q.id());
        return Math.min(have, q.count()) + "/" + q.count();
    }

    // ---------- 최종 판정 ----------

    /**
     * LLM 제안을 게임 사실로 다시 검사하고, 받아들일 수 있는 부분만 적용한다.
     * 거절되면 intent를 SMALL_TALK로 낮추고 대사만 남긴다. 톤에 따른 호감도는 상한 안에서 항상 반영한다.
     */
    public Decision adjudicate(PlayerRelationship rel, NpcReply reply, WorldFacts facts) {
        List<Effect> effects = new ArrayList<>();
        List<Violation> violations = new ArrayList<>();
        Intent requested = reply.intent() == null ? Intent.NONE : reply.intent();
        String questId = reply.questId();

        Set<Intent> allowed = allowedIntents(rel, facts);
        if (!allowed.contains(requested)) {
            violations.add(new Violation(ViolationCode.INTENT_NOT_ALLOWED,
                    requested.wireName() + "는 단계 " + tier(rel) + "에서 허용되지 않음"));
        } else {
            switch (requested) {
                case OFFER_QUEST -> offer(rel, questId, effects, violations);
                case CHECK_TURN_IN -> turnIn(rel, questId, facts, effects, violations);
                default -> {
                    if (questId != null) {
                        violations.add(new Violation(ViolationCode.UNEXPECTED_QUEST_ID,
                                requested.wireName() + "에는 quest_id가 없어야 함"));
                    }
                }
            }
        }

        applyTone(rel, reply.playerTone(), facts.day(), effects);

        Intent applied = violations.isEmpty() ? requested : Intent.SMALL_TALK;
        return new Decision(requested, applied, violations.isEmpty() ? questId : null,
                List.copyOf(effects), List.copyOf(violations));
    }

    private void offer(PlayerRelationship rel, String questId, List<Effect> effects, List<Violation> violations) {
        if (questId == null) {
            violations.add(new Violation(ViolationCode.QUEST_ID_MISSING, "offer_quest에 quest_id가 없음"));
            return;
        }
        if (content.quest(questId) == null) {
            violations.add(new Violation(ViolationCode.UNKNOWN_QUEST, "정의되지 않은 퀘스트: " + questId));
            return;
        }
        if (!offerableQuests(rel).contains(questId)) {
            violations.add(new Violation(ViolationCode.QUEST_NOT_OFFERABLE, questId + "는 지금 제안할 수 없음"));
            return;
        }
        setState(rel, questId, QuestState.OFFERED, effects);
    }

    private void turnIn(PlayerRelationship rel, String questId, WorldFacts facts,
                        List<Effect> effects, List<Violation> violations) {
        if (questId == null) {
            violations.add(new Violation(ViolationCode.QUEST_ID_MISSING, "check_turn_in에 quest_id가 없음"));
            return;
        }
        QuestDefinition q = content.quest(questId);
        if (q == null) {
            violations.add(new Violation(ViolationCode.UNKNOWN_QUEST, "정의되지 않은 퀘스트: " + questId));
            return;
        }
        refreshReadiness(rel, facts);
        if (rel.questState(questId) != QuestState.READY_TO_TURN_IN) {
            violations.add(new Violation(ViolationCode.TURN_IN_NOT_READY,
                    questId + " 상태=" + rel.questState(questId) + ", 진행=" + progressText(rel, q, facts)));
            return;
        }
        double multiplier = rules.tierRule(tier(rel)).rewardMultiplier();
        if (q.type() == QuestDefinition.Type.FETCH) {
            effects.add(new Effect.TakeItems(q.target(), q.count()));
        }
        effects.add(new Effect.GiveItems(q.reward().item(), rewardCount(q, multiplier), q.id()));
        setState(rel, questId, QuestState.COMPLETED, effects);
        rel.killProgress.remove(questId);
        changeAffinity(rel, q.affinityReward(), "quest_completed:" + q.id(), effects);
    }

    static int rewardCount(QuestDefinition q, double multiplier) {
        return (int) Math.floor(q.reward().count() * multiplier);
    }

    private void applyTone(PlayerRelationship rel, PlayerTone tone, long day, List<Effect> effects) {
        if (tone == null) {
            return;
        }
        RulesConfig.ToneRule rule = rules.tone();
        int raw = rule.deltas().getOrDefault(tone, 0);
        int delta = clamp(raw, -rule.perTurnCap(), rule.perTurnCap());
        if (rel.toneDay != day) {
            rel.toneDay = day;
            rel.toneSum = 0;
        }
        int capped = clamp(rel.toneSum + delta, -rule.perDayCap(), rule.perDayCap()) - rel.toneSum;
        if (capped == 0) {
            return;
        }
        rel.toneSum += capped;
        changeAffinity(rel, capped, "tone:" + tone.wireName(), effects);
    }

    // ---------- 플레이어 행동 (LLM을 거치지 않는 게임 이벤트) ----------

    /** 대화 화면의 [수락] 버튼. OFFERED 상태일 때만 ACTIVE가 된다. */
    public List<Effect> acceptQuest(PlayerRelationship rel, String questId) {
        List<Effect> effects = new ArrayList<>();
        if (content.quest(questId) != null && rel.questState(questId) == QuestState.OFFERED) {
            rel.killProgress.put(questId, 0);
            setState(rel, questId, QuestState.ACTIVE, effects);
        }
        return effects;
    }

    public List<Effect> abandonQuest(PlayerRelationship rel, String questId) {
        List<Effect> effects = new ArrayList<>();
        QuestState s = rel.questState(questId);
        if (s == QuestState.ACTIVE || s == QuestState.READY_TO_TURN_IN || s == QuestState.OFFERED) {
            rel.killProgress.remove(questId);
            setState(rel, questId, QuestState.ABANDONED, effects);
            if (s != QuestState.OFFERED) {
                changeAffinity(rel, rules.event("quest_abandoned"), "quest_abandoned:" + questId, effects);
            }
        }
        return effects;
    }

    /** 몹 처치. 해당 몹을 잡는 진행 중 퀘스트의 카운트만 올린다. */
    public void onKill(PlayerRelationship rel, String entityId) {
        for (QuestDefinition q : content.quests().values()) {
            if (q.type() == QuestDefinition.Type.KILL && q.target().equals(entityId)
                    && rel.questState(q.id()) == QuestState.ACTIVE) {
                rel.killProgress.merge(q.id(), 1, Integer::sum);
            }
        }
    }

    public List<Effect> onNpcHit(PlayerRelationship rel) {
        List<Effect> effects = new ArrayList<>();
        changeAffinity(rel, rules.event("npc_hit"), "npc_hit", effects);
        return effects;
    }

    /** 선물. value는 아이템 가치표(1~10)에서 오며, 하루 상한을 넘지 않는다. */
    public List<Effect> onGift(PlayerRelationship rel, int value, long day) {
        List<Effect> effects = new ArrayList<>();
        if (rel.giftDay != day) {
            rel.giftDay = day;
            rel.giftSum = 0;
        }
        int delta = Math.min(clamp(value, 1, 10), rules.gift().perDayCap() - rel.giftSum);
        if (delta > 0) {
            rel.giftSum += delta;
            changeAffinity(rel, delta, "gift", effects);
        }
        return effects;
    }

    public void onMeet(PlayerRelationship rel, long day) {
        if (rel.firstMetDay == null) {
            rel.firstMetDay = day;
        }
    }

    /** 플레이어가 대화에서 밝힌 이름. 사이드카 기억과 별개로 세이브에 남긴다. */
    public void rememberName(PlayerRelationship rel, String name) {
        if (name != null && !name.isBlank() && name.length() <= 32) {
            rel.knownName = name.strip();
        }
    }

    // ---------- 내부 ----------

    private void setState(PlayerRelationship rel, String questId, QuestState to, List<Effect> effects) {
        QuestState from = rel.questState(questId);
        rel.quests.put(questId, to);
        effects.add(new Effect.QuestStateChanged(questId, from, to));
    }

    private void changeAffinity(PlayerRelationship rel, int delta, String reason, List<Effect> effects) {
        int before = rel.affinity;
        rel.affinity = clamp(before + delta, rules.affinity().min(), rules.affinity().max());
        if (rel.affinity != before) {
            effects.add(new Effect.AffinityChanged(rel.affinity - before, rel.affinity, reason));
        }
    }

    private boolean conditionsMet(PlayerRelationship rel, QuestDefinition q, WorldFacts facts) {
        return switch (q.type()) {
            case FETCH -> facts.count(q.target()) >= q.count();
            case KILL -> rel.killProgress(q.id()) >= q.count();
        };
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
