package io.github.hjchoidata.ainpc.rules;

/** 최종 판정(검증 3단계)에서 제안을 거절한 사유. 사이드카 validate.py의 코드와 이름을 맞춘다. */
public enum ViolationCode {
    INTENT_NOT_ALLOWED,
    QUEST_ID_MISSING,
    UNKNOWN_QUEST,
    QUEST_NOT_OFFERABLE,
    TURN_IN_NOT_READY,
    UNEXPECTED_QUEST_ID
}
