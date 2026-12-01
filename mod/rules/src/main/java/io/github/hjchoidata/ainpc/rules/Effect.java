package io.github.hjchoidata.ainpc.rules;

/**
 * 판정 결과로 게임에 일어나야 하는 일. rules는 결정만 하고, 실제 적용은 모드가 한다.
 * 모드는 이 목록 밖의 변경을 하지 않는다.
 */
public sealed interface Effect {

    /** 플레이어 인벤토리에서 아이템을 회수한다 (퀘스트 납품). */
    record TakeItems(String itemId, int count) implements Effect {}

    /** 플레이어에게 아이템을 준다 (퀘스트 보상만). */
    record GiveItems(String itemId, int count, String questId) implements Effect {}

    record QuestStateChanged(String questId, QuestState from, QuestState to) implements Effect {}

    record AffinityChanged(int delta, int newValue, String reason) implements Effect {}
}
