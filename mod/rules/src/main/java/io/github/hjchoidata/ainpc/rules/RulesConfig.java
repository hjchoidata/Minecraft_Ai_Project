package io.github.hjchoidata.ainpc.rules;

import java.util.List;
import java.util.Map;

/** shared/content/rules.json. 호감도 경계, 단계별 허용 intent, 변화량 표와 상한. */
public record RulesConfig(
        int version,
        AffinityRange affinity,
        List<TierRule> tiers,
        Map<String, Integer> affinityEvents,
        ToneRule tone,
        GiftRule gift) {

    public record AffinityRange(int min, int max, int initial) {}

    public record TierRule(
            Tier id,
            String label,
            int min,
            int max,
            List<Intent> baseIntents,
            boolean canOfferQuests,
            double rewardMultiplier) {}

    public record ToneRule(Map<PlayerTone, Integer> deltas, int perTurnCap, int perDayCap) {}

    public record GiftRule(int perDayCap) {}

    public TierRule tierRule(Tier tier) {
        return tiers.stream()
                .filter(t -> t.id() == tier)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("rules.json에 단계가 없음: " + tier));
    }

    public Tier tierOf(int affinityValue) {
        for (TierRule t : tiers) {
            if (affinityValue >= t.min() && affinityValue <= t.max()) {
                return t.id();
            }
        }
        throw new IllegalArgumentException("어느 단계에도 속하지 않는 호감도: " + affinityValue);
    }

    public int event(String name) {
        Integer v = affinityEvents.get(name);
        if (v == null) {
            throw new IllegalStateException("rules.json affinity_events에 없음: " + name);
        }
        return v;
    }
}
