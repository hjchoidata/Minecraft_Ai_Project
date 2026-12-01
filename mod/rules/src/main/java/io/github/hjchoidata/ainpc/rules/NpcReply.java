package io.github.hjchoidata.ainpc.rules;

/**
 * 사이드카가 돌려준 LLM 출력(스키마 v1). rules에게는 "제안"일 뿐이다.
 * 필드 이름은 JSON의 snake_case와 1:1로 대응한다 (Gson LOWER_CASE_WITH_UNDERSCORES).
 */
public record NpcReply(
        String say,
        String emotion,
        Intent intent,
        String questId,
        PlayerTone playerTone,
        String memoryNote) {

    public static NpcReply smallTalk(String say) {
        return new NpcReply(say, "neutral", Intent.SMALL_TALK, null, PlayerTone.NEUTRAL, null);
    }
}
