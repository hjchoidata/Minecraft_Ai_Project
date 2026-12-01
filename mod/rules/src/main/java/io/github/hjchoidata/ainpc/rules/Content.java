package io.github.hjchoidata.ainpc.rules;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 규칙 데이터 한 벌. 사이드카(Python)와 같은 shared/content 파일을 읽는다. */
public record Content(RulesConfig rules, Map<String, QuestDefinition> quests, List<String> fallbackLines) {

    private record QuestFile(int version, List<QuestDefinition> quests) {}

    private record FallbackFile(String npcId, List<String> lines) {}

    public QuestDefinition quest(String id) {
        return quests.get(id);
    }

    /** jar 안의 /ainpc/content (빌드 시 shared/content에서 복사). */
    public static Content fromClasspath() {
        return load(name -> {
            InputStream in = Content.class.getResourceAsStream("/ainpc/content/" + name);
            if (in == null) {
                throw new IOException("classpath에 없음: /ainpc/content/" + name);
            }
            return new InputStreamReader(in, StandardCharsets.UTF_8);
        });
    }

    /** 저장소의 shared/content 디렉터리에서 직접 읽기 (replay-cli, 개발용). */
    public static Content fromDirectory(Path dir) {
        return load(name -> Files.newBufferedReader(dir.resolve(name), StandardCharsets.UTF_8));
    }

    @FunctionalInterface
    private interface Opener {
        Reader open(String name) throws IOException;
    }

    private static Content load(Opener opener) {
        try (Reader rulesReader = opener.open("rules.json");
             Reader questReader = opener.open("quests.json");
             Reader fallbackReader = opener.open("npc/hans_fallback.json")) {
            RulesConfig rules = Json.GSON.fromJson(rulesReader, RulesConfig.class);
            QuestFile questFile = Json.GSON.fromJson(questReader, QuestFile.class);
            FallbackFile fallback = Json.GSON.fromJson(fallbackReader, FallbackFile.class);
            Map<String, QuestDefinition> quests = new LinkedHashMap<>();
            for (QuestDefinition q : questFile.quests()) {
                quests.put(q.id(), q);
            }
            // quests.json 순서를 유지한다 (Map.copyOf는 순서를 보장하지 않음)
            return new Content(rules, Collections.unmodifiableMap(quests), List.copyOf(fallback.lines()));
        } catch (IOException e) {
            throw new IllegalStateException("규칙 데이터를 읽지 못함", e);
        }
    }
}
