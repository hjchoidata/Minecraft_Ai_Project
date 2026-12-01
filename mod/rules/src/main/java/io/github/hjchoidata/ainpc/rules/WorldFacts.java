package io.github.hjchoidata.ainpc.rules;

import java.util.Map;

/**
 * 판정 시점에 모드가 게임에서 읽어 넘기는 사실. LLM이 아니라 게임이 출처다.
 *
 * @param day       월드 날짜 (하루 상한 계산용)
 * @param inventory 아이템 ID → 플레이어 인벤토리 수량
 */
public record WorldFacts(long day, Map<String, Integer> inventory) {

    public WorldFacts {
        inventory = Map.copyOf(inventory);
    }

    public int count(String itemId) {
        return inventory.getOrDefault(itemId, 0);
    }

    public static WorldFacts empty(long day) {
        return new WorldFacts(day, Map.of());
    }
}
