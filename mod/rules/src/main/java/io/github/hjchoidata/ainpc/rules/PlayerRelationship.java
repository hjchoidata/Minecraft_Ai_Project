package io.github.hjchoidata.ainpc.rules;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 한 플레이어와 NPC의 권위 있는 관계 상태. 월드 세이브에 JSON으로 저장된다.
 * 이 객체를 바꾸는 것은 {@link RulesEngine}뿐이다.
 */
public final class PlayerRelationship {
    int affinity;
    Long firstMetDay;
    String knownName;
    final Map<String, QuestState> quests = new LinkedHashMap<>();
    final Map<String, Integer> killProgress = new LinkedHashMap<>();

    // 하루 상한 계산용 누적치
    long toneDay = -1;
    int toneSum;
    long giftDay = -1;
    int giftSum;

    /** Gson용. 필드 초기값(빈 맵)을 살리기 위해 둔다. */
    private PlayerRelationship() {
        this(0);
    }

    public PlayerRelationship(int initialAffinity) {
        this.affinity = initialAffinity;
    }

    public int affinity() {
        return affinity;
    }

    public Long firstMetDay() {
        return firstMetDay;
    }

    public String knownName() {
        return knownName;
    }

    public QuestState questState(String questId) {
        return quests.getOrDefault(questId, QuestState.AVAILABLE);
    }

    public Map<String, QuestState> quests() {
        return Map.copyOf(quests);
    }

    public int killProgress(String questId) {
        return killProgress.getOrDefault(questId, 0);
    }

    public PlayerRelationship copy() {
        PlayerRelationship c = new PlayerRelationship(affinity);
        c.firstMetDay = firstMetDay;
        c.knownName = knownName;
        c.quests.putAll(quests);
        c.killProgress.putAll(killProgress);
        c.toneDay = toneDay;
        c.toneSum = toneSum;
        c.giftDay = giftDay;
        c.giftSum = giftSum;
        return c;
    }

    public String toJson() {
        return Json.GSON.toJson(this);
    }

    public static PlayerRelationship fromJson(String json) {
        return Json.GSON.fromJson(json, PlayerRelationship.class);
    }

    /** 테스트·리플레이용: 임의의 시작 상태를 만든다. */
    public static PlayerRelationship of(int affinity, Map<String, QuestState> quests, Map<String, Integer> kills) {
        PlayerRelationship r = new PlayerRelationship(affinity);
        r.quests.putAll(quests);
        r.killProgress.putAll(kills);
        return r;
    }
}
