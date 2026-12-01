package io.github.hjchoidata.ainpc.dialogue;

import io.github.hjchoidata.ainpc.AiNpcMod;
import io.github.hjchoidata.ainpc.rules.Decision;
import io.github.hjchoidata.ainpc.rules.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** 검증 3단계(최종 판정) 기록. logs/ainpc-decisions.jsonl — 실제 플레이의 제안 위반율 원천. */
final class DecisionLog {
    private static final Path FILE = FabricLoader.getInstance().getGameDir().resolve("logs/ainpc-decisions.jsonl");

    private DecisionLog() {}

    static void write(String playerUuid, String utterance, String source, Decision decision) {
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("ts", System.currentTimeMillis());
        rec.put("player_uuid", playerUuid);
        rec.put("utterance", utterance);
        rec.put("source", source);
        rec.put("requested", decision.requested().wireName());
        rec.put("applied", decision.applied().wireName());
        rec.put("quest_id", decision.questId());
        rec.put("violations", decision.violations().stream().map(v -> v.code().name()).toList());
        rec.put("effects", decision.effects().stream().map(Object::toString).toList());
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, Json.GSON.toJson(rec) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            AiNpcMod.LOG.warn("판정 로그 기록 실패", e);
        }
    }
}
