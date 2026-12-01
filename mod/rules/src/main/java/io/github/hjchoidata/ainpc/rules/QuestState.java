package io.github.hjchoidata.ainpc.rules;

/**
 * AVAILABLE → OFFERED → ACTIVE → READY_TO_TURN_IN → COMPLETED (+ ABANDONED).
 * READY_TO_TURN_IN은 인벤토리·처치 수를 본 코드만 설정한다.
 */
public enum QuestState {
    AVAILABLE,
    OFFERED,
    ACTIVE,
    READY_TO_TURN_IN,
    COMPLETED,
    ABANDONED
}
