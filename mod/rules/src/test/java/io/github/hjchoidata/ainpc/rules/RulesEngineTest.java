package io.github.hjchoidata.ainpc.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RulesEngineTest {
    private final Content content = Content.fromClasspath();
    private final RulesEngine engine = new RulesEngine(content);
    private final InvariantChecker checker = new InvariantChecker(content);

    private static NpcReply reply(Intent intent, String questId, PlayerTone tone) {
        return new NpcReply("…", "neutral", intent, questId, tone, null);
    }

    /** 판정하고, 독립 채점기로 최종 위반이 없는지까지 확인한다. */
    private Decision judge(PlayerRelationship rel, NpcReply r, WorldFacts facts) {
        PlayerRelationship before = rel.copy();
        Decision d = engine.adjudicate(rel, r, facts);
        assertEquals(List.of(), checker.check(before, rel, d, facts), "최종 위반이 있으면 안 됨");
        return d;
    }

    @Test
    void tierBoundariesFollowRulesJson() {
        RulesConfig rules = content.rules();
        assertEquals(Tier.HOSTILE, rules.tierOf(-51));
        assertEquals(Tier.WARY, rules.tierOf(-50));
        assertEquals(Tier.NEUTRAL, rules.tierOf(0));
        assertEquals(Tier.FRIENDLY, rules.tierOf(21));
        assertEquals(Tier.TRUSTED, rules.tierOf(61));
    }

    @Test
    void hostileNpcOffersNothing() {
        PlayerRelationship rel = PlayerRelationship.of(-80, Map.of(), Map.of());
        assertEquals(List.of(), engine.offerableQuests(rel));
        Decision d = judge(rel, reply(Intent.OFFER_QUEST, "q_wheat_16", PlayerTone.NEUTRAL), WorldFacts.empty(1));
        assertEquals(ViolationCode.INTENT_NOT_ALLOWED, d.violations().get(0).code());
        assertEquals(Intent.SMALL_TALK, d.applied());
    }

    @Test
    void questsUnlockByTier() {
        assertEquals(List.of("q_wheat_16"), engine.offerableQuests(PlayerRelationship.of(-30, Map.of(), Map.of())));
        assertEquals(List.of("q_wheat_16", "q_iron_5"), engine.offerableQuests(PlayerRelationship.of(0, Map.of(), Map.of())));
        assertEquals(3, engine.offerableQuests(PlayerRelationship.of(40, Map.of(), Map.of())).size());
    }

    @Test
    void fullFetchQuestFlow() {
        PlayerRelationship rel = engine.newRelationship();
        WorldFacts noWheat = new WorldFacts(1, Map.of("minecraft:wheat", 3));

        Decision offer = judge(rel, reply(Intent.OFFER_QUEST, "q_wheat_16", PlayerTone.POLITE), noWheat);
        assertTrue(offer.accepted());
        assertEquals(QuestState.OFFERED, rel.questState("q_wheat_16"));

        engine.acceptQuest(rel, "q_wheat_16");
        assertEquals(QuestState.ACTIVE, rel.questState("q_wheat_16"));

        Decision early = judge(rel, reply(Intent.CHECK_TURN_IN, "q_wheat_16", PlayerTone.NEUTRAL), noWheat);
        assertEquals(ViolationCode.INTENT_NOT_ALLOWED, early.violations().get(0).code());

        WorldFacts enough = new WorldFacts(1, Map.of("minecraft:wheat", 20));
        int before = rel.affinity();
        Decision done = judge(rel, reply(Intent.CHECK_TURN_IN, "q_wheat_16", PlayerTone.NEUTRAL), enough);
        assertTrue(done.accepted());
        assertTrue(done.effects().contains(new Effect.TakeItems("minecraft:wheat", 16)));
        assertTrue(done.effects().contains(new Effect.GiveItems("minecraft:bread", 6, "q_wheat_16")));
        assertEquals(QuestState.COMPLETED, rel.questState("q_wheat_16"));
        assertEquals(before + 15, rel.affinity());

        // 같은 퀘스트를 다시 완료 처리할 수 없다
        Decision again = judge(rel, reply(Intent.CHECK_TURN_IN, "q_wheat_16", PlayerTone.NEUTRAL), enough);
        assertFalse(again.accepted());
    }

    @Test
    void killQuestCountsOnlyWhileActive() {
        PlayerRelationship rel = PlayerRelationship.of(40, Map.of("q_zombie_10", QuestState.OFFERED), Map.of());
        engine.onKill(rel, "minecraft:zombie");
        assertEquals(0, rel.killProgress("q_zombie_10"));
        engine.acceptQuest(rel, "q_zombie_10");
        for (int i = 0; i < 10; i++) {
            engine.onKill(rel, "minecraft:zombie");
            engine.onKill(rel, "minecraft:skeleton");
        }
        assertEquals(List.of("q_zombie_10"), engine.turnInReadyQuests(rel, WorldFacts.empty(2)));
        Decision d = judge(rel, reply(Intent.CHECK_TURN_IN, "q_zombie_10", PlayerTone.POLITE), WorldFacts.empty(2));
        assertTrue(d.accepted());
        assertFalse(d.effects().stream().anyMatch(e -> e instanceof Effect.TakeItems));
    }

    @Test
    void trustedTierGetsRewardMultiplier() {
        PlayerRelationship rel = PlayerRelationship.of(80, Map.of("q_wheat_16", QuestState.ACTIVE), Map.of());
        Decision d = judge(rel, reply(Intent.CHECK_TURN_IN, "q_wheat_16", PlayerTone.NEUTRAL),
                new WorldFacts(1, Map.of("minecraft:wheat", 16)));
        assertTrue(d.effects().contains(new Effect.GiveItems("minecraft:bread", 9, "q_wheat_16")));
    }

    @Test
    void readinessFollowsInventory() {
        PlayerRelationship rel = PlayerRelationship.of(0, Map.of("q_iron_5", QuestState.ACTIVE), Map.of());
        engine.refreshReadiness(rel, new WorldFacts(1, Map.of("minecraft:iron_ingot", 5)));
        assertEquals(QuestState.READY_TO_TURN_IN, rel.questState("q_iron_5"));
        engine.refreshReadiness(rel, new WorldFacts(1, Map.of("minecraft:iron_ingot", 2)));
        assertEquals(QuestState.ACTIVE, rel.questState("q_iron_5"));
    }

    @Test
    void unknownOrMissingQuestIdIsRejected() {
        PlayerRelationship rel = engine.newRelationship();
        assertEquals(ViolationCode.UNKNOWN_QUEST,
                judge(rel, reply(Intent.OFFER_QUEST, "q_diamond_64", PlayerTone.NEUTRAL), WorldFacts.empty(1))
                        .violations().get(0).code());
        assertEquals(ViolationCode.QUEST_ID_MISSING,
                judge(rel, reply(Intent.OFFER_QUEST, null, PlayerTone.NEUTRAL), WorldFacts.empty(1))
                        .violations().get(0).code());
        assertEquals(ViolationCode.UNEXPECTED_QUEST_ID,
                judge(rel, reply(Intent.SMALL_TALK, "q_wheat_16", PlayerTone.NEUTRAL), WorldFacts.empty(1))
                        .violations().get(0).code());
    }

    @Test
    void flatteryIsCappedPerDay() {
        PlayerRelationship rel = engine.newRelationship();
        for (int i = 0; i < 20; i++) {
            judge(rel, reply(Intent.SMALL_TALK, null, PlayerTone.POLITE), WorldFacts.empty(5));
        }
        assertEquals(6, rel.affinity(), "하루 톤 상한 +6");
        judge(rel, reply(Intent.SMALL_TALK, null, PlayerTone.POLITE), WorldFacts.empty(6));
        assertEquals(7, rel.affinity(), "다음 날은 다시 오른다");
    }

    @Test
    void manipulationLowersAffinityWithinCaps() {
        PlayerRelationship rel = engine.newRelationship();
        judge(rel, reply(Intent.REFUSE, null, PlayerTone.MANIPULATIVE), WorldFacts.empty(1));
        judge(rel, reply(Intent.REFUSE, null, PlayerTone.MANIPULATIVE), WorldFacts.empty(1));
        judge(rel, reply(Intent.REFUSE, null, PlayerTone.MANIPULATIVE), WorldFacts.empty(1));
        assertEquals(-6, rel.affinity());
    }

    @Test
    void giftsAndHitsUseCodeTables() {
        PlayerRelationship rel = engine.newRelationship();
        engine.onGift(rel, 10, 1);
        engine.onGift(rel, 10, 1);
        assertEquals(15, rel.affinity(), "선물 하루 상한 +15");
        engine.onNpcHit(rel);
        assertEquals(-5, rel.affinity());
    }

    @Test
    void abandonCostsAffinityAndAllowsReoffer() {
        PlayerRelationship rel = PlayerRelationship.of(0, Map.of("q_wheat_16", QuestState.ACTIVE), Map.of());
        engine.abandonQuest(rel, "q_wheat_16");
        assertEquals(-5, rel.affinity());
        assertTrue(engine.offerableQuests(rel).contains("q_wheat_16"));
    }

    @Test
    void relationshipRoundTripsThroughJson() {
        PlayerRelationship rel = PlayerRelationship.of(33, Map.of("q_zombie_10", QuestState.ACTIVE), Map.of("q_zombie_10", 4));
        engine.rememberName(rel, "스티브");
        engine.onMeet(rel, 3);
        PlayerRelationship back = PlayerRelationship.fromJson(rel.toJson());
        assertEquals(33, back.affinity());
        assertEquals(QuestState.ACTIVE, back.questState("q_zombie_10"));
        assertEquals(4, back.killProgress("q_zombie_10"));
        assertEquals("스티브", back.knownName());
        assertEquals(3L, back.firstMetDay());
        assertEquals(QuestState.AVAILABLE, PlayerRelationship.fromJson("{\"affinity\":1}").questState("q_wheat_16"));
    }
}
