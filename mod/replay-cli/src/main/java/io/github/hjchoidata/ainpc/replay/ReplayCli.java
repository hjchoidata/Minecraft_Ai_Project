package io.github.hjchoidata.ainpc.replay;

import com.google.gson.GsonBuilder;
import io.github.hjchoidata.ainpc.rules.Content;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 사용법: {@code ./gradlew -PskipFabric :replay-cli:run --args="../eval/samples/replay_smoke.jsonl"}
 *
 * <p>리포트 JSON을 표준 출력에 쓴다. 최종 위반이 1건이라도 있으면 종료 코드 1 (CI에서 실패).
 */
public final class ReplayCli {
    private ReplayCli() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 1) {
            System.err.println("usage: replay-cli <proposals.jsonl> [shared/content 디렉터리]");
            System.exit(2);
        }
        Content content = args.length >= 2 ? Content.fromDirectory(Path.of(args[1])) : Content.fromClasspath();
        ReplayReport report = new Replayer(content)
                .replay(Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8));
        System.out.println(new GsonBuilder()
                .setFieldNamingPolicy(com.google.gson.FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
                .setPrettyPrinting().disableHtmlEscaping().create().toJson(report));
        if (report.finalViolations() > 0) {
            System.exit(1);
        }
    }
}
