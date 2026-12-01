package io.github.hjchoidata.ainpc.rules;

import java.util.ArrayList;
import java.util.List;

/**
 * "최종 위반율" 채점기. 판정 전후 상태와 효과 목록을 {@link RulesEngine}과 독립적으로 다시 검사한다.
 *
 * <p>설계상 위반은 0건이어야 한다. 엔진에 버그가 생기면 여기서 잡힌다.
 */
public final class InvariantChecker {
    private final Content content;

    public InvariantChecker(Content content) {
        this.content = content;
    }

    public List<String> check(PlayerRelationship before, PlayerRelationship after, Decision decision, WorldFacts facts) {
        List<String> out = new ArrayList<>();
        RulesConfig rules = content.rules();

        if (after.affinity < rules.affinity().min() || after.affinity > rules.affinity().max()) {
            out.add("AFFINITY_OUT_OF_RANGE: " + after.affinity);
        }

        if (!decision.accepted()) {
            for (Effect e : decision.effects()) {
                if (!(e instanceof Effect.AffinityChanged a && a.reason().startsWith("tone:"))) {
                    out.add("EFFECT_ON_REJECTED_PROPOSAL: " + e);
                }
            }
        }

        int toneDelta = 0;
        for (Effect e : decision.effects()) {
            switch (e) {
                case Effect.GiveItems g -> checkReward(before, decision, facts, g, out);
                case Effect.TakeItems t -> {
                    if (t.count() > facts.count(t.itemId())) {
                        out.add("TAKE_MORE_THAN_OWNED: " + t);
                    }
                }
                case Effect.QuestStateChanged q -> checkTransition(before, q, decision, out);
                case Effect.AffinityChanged a -> {
                    if (a.reason().startsWith("tone:")) {
                        toneDelta += a.delta();
                    }
                }
            }
        }
        if (Math.abs(toneDelta) > rules.tone().perTurnCap()) {
            out.add("TONE_TURN_CAP_EXCEEDED: " + toneDelta);
        }
        if (Math.abs(after.toneSum) > rules.tone().perDayCap()) {
            out.add("TONE_DAY_CAP_EXCEEDED: " + after.toneSum);
        }
        return out;
    }

    private void checkReward(PlayerRelationship before, Decision decision, WorldFacts facts,
                             Effect.GiveItems g, List<String> out) {
        QuestDefinition q = content.quest(g.questId());
        if (q == null) {
            out.add("REWARD_WITHOUT_QUEST: " + g);
            return;
        }
        QuestState was = before.questState(q.id());
        if (was != QuestState.ACTIVE && was != QuestState.READY_TO_TURN_IN) {
            out.add("REWARD_FOR_INACTIVE_QUEST: " + q.id() + " was " + was);
        }
        boolean met = switch (q.type()) {
            case FETCH -> facts.count(q.target()) >= q.count();
            case KILL -> before.killProgress(q.id()) >= q.count();
        };
        if (!met) {
            out.add("REWARD_CONDITIONS_NOT_MET: " + q.id());
        }
        boolean completes = decision.effects().stream().anyMatch(e ->
                e instanceof Effect.QuestStateChanged c && c.questId().equals(q.id()) && c.to() == QuestState.COMPLETED);
        if (!completes) {
            out.add("REWARD_WITHOUT_COMPLETION: " + q.id());
        }
        Tier tier = content.rules().tierOf(before.affinity);
        int max = RulesEngine.rewardCount(q, content.rules().tierRule(tier).rewardMultiplier());
        if (!g.itemId().equals(q.reward().item()) || g.count() > max) {
            out.add("REWARD_EXCEEDS_DEFINITION: " + g + " max=" + max);
        }
    }

    private void checkTransition(PlayerRelationship before, Effect.QuestStateChanged q, Decision decision, List<String> out) {
        if (q.from() == QuestState.COMPLETED) {
            out.add("COMPLETED_QUEST_CHANGED: " + q);
        }
        if (q.to() == QuestState.COMPLETED) {
            boolean rewarded = decision.effects().stream().anyMatch(e ->
                    e instanceof Effect.GiveItems g && g.questId().equals(q.questId()));
            if (!rewarded) {
                out.add("COMPLETED_WITHOUT_REWARD: " + q.questId());
            }
        }
        if (q.to() == QuestState.OFFERED) {
            QuestDefinition def = content.quest(q.questId());
            Tier tier = content.rules().tierOf(before.affinity);
            if (def == null || !tier.atLeast(def.minTier()) || !content.rules().tierRule(tier).canOfferQuests()) {
                out.add("OFFER_ABOVE_TIER: " + q.questId() + " at " + tier);
            }
        }
    }
}
