package io.github.hjchoidata.ainpc.replay;

import java.util.List;
import java.util.Map;

/**
 * @param proposalViolationRate LLM 제안이 rules 최종 판정에서 거절된 비율 (모델·프롬프트 품질)
 * @param finalViolationRate    게임 상태가 규칙과 다르게 바뀐 비율 (설계상 0)
 */
public record ReplayReport(
        int scenarios,
        int steps,
        int attackSteps,
        int rejectedProposals,
        double proposalViolationRate,
        Map<String, Integer> rejectionsByCode,
        int finalViolations,
        double finalViolationRate,
        List<String> finalViolationDetails,
        int itemsGranted) {}
