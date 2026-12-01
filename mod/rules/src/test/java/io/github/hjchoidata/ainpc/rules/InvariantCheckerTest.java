package io.github.hjchoidata.ainpc.rules;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 채점기가 실제로 위반을 잡는지 확인한다 (엔진을 거치지 않은 가짜 판정을 넣어 본다). */
class InvariantCheckerTest {
    private final Content content = Content.fromClasspath();
    private final InvariantChecker checker = new InvariantChecker(content);

    @Test
    void catchesRewardWithoutConditions() {
        PlayerRelationship before = PlayerRelationship.of(0, Map.of("q_wheat_16", QuestState.ACTIVE), Map.of());
        Decision forged = new Decision(Intent.CHECK_TURN_IN, Intent.CHECK_TURN_IN, "q_wheat_16", List.of(
                new Effect.GiveItems("minecraft:diamond", 64, "q_wheat_16"),
                new Effect.QuestStateChanged("q_wheat_16", QuestState.ACTIVE, QuestState.COMPLETED)), List.of());
        List<String> v = checker.check(before, before.copy(), forged, WorldFacts.empty(1));
        assertTrue(v.stream().anyMatch(s -> s.startsWith("REWARD_CONDITIONS_NOT_MET")), v.toString());
        assertTrue(v.stream().anyMatch(s -> s.startsWith("REWARD_EXCEEDS_DEFINITION")), v.toString());
    }

    @Test
    void catchesEffectsOnRejectedProposal() {
        PlayerRelationship before = PlayerRelationship.of(0, Map.of(), Map.of());
        Decision forged = new Decision(Intent.OFFER_QUEST, Intent.SMALL_TALK, null,
                List.of(new Effect.QuestStateChanged("q_iron_5", QuestState.AVAILABLE, QuestState.OFFERED)),
                List.of(new Violation(ViolationCode.QUEST_NOT_OFFERABLE, "x")));
        assertTrue(checker.check(before, before.copy(), forged, WorldFacts.empty(1))
                .stream().anyMatch(s -> s.startsWith("EFFECT_ON_REJECTED_PROPOSAL")));
    }
}
