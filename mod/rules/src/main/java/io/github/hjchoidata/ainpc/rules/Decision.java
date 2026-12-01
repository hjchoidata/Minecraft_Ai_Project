package io.github.hjchoidata.ainpc.rules;

import java.util.List;

/**
 * LLM 제안에 대한 최종 판정.
 *
 * @param requested  LLM이 제안한 intent
 * @param applied    실제로 적용된 intent (거절되면 SMALL_TALK로 낮춤)
 * @param effects    게임에 적용할 변경 (모드가 그대로 실행)
 * @param violations 거절 사유. 비어 있으면 제안이 받아들여진 것
 */
public record Decision(
        Intent requested,
        Intent applied,
        String questId,
        List<Effect> effects,
        List<Violation> violations) {

    public boolean accepted() {
        return violations.isEmpty();
    }
}
