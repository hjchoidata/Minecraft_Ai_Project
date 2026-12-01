package io.github.hjchoidata.ainpc.rules;

/** shared/content/quests.json의 한 항목. 아이템·몹은 "minecraft:wheat" 같은 ID 문자열로만 다룬다. */
public record QuestDefinition(
        String id,
        String title,
        Type type,
        String target,
        int count,
        Tier minTier,
        Reward reward,
        int affinityReward) {

    public enum Type {
        @com.google.gson.annotations.SerializedName("fetch") FETCH,
        @com.google.gson.annotations.SerializedName("kill") KILL
    }

    public record Reward(String item, int count) {}
}
