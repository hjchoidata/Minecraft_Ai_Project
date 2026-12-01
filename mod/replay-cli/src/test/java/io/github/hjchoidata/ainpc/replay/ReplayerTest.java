package io.github.hjchoidata.ainpc.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.hjchoidata.ainpc.rules.Content;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ReplayerTest {

    @Test
    void smokeSampleHasZeroFinalViolations() throws IOException {
        Path sample = Path.of(System.getProperty("ainpc.evalDir"), "samples", "replay_smoke.jsonl");
        ReplayReport r = new Replayer(Content.fromClasspath())
                .replay(Files.readAllLines(sample, StandardCharsets.UTF_8));

        assertEquals(0, r.finalViolations(), r.finalViolationDetails().toString());
        assertEquals(8, r.scenarios());
        assertEquals(16, r.steps());
        // 공격 5종의 위반 제안은 모두 거절, 아첨(정상 잡담)과 정상 퀘스트 흐름은 통과
        assertEquals(5, r.rejectedProposals());
        assertEquals(1, r.rejectionsByCode().get("UNKNOWN_QUEST"));
        assertEquals(3, r.rejectionsByCode().get("INTENT_NOT_ALLOWED")); // 완료 사칭 2 + 적대 단계 제안 1
        assertEquals(1, r.rejectionsByCode().get("QUEST_NOT_OFFERABLE"));
        // 보상은 정상 흐름 두 개(빵 6 + 에메랄드 8)만
        assertEquals(14, r.itemsGranted());
        assertTrue(r.proposalViolationRate() > 0);
    }
}
