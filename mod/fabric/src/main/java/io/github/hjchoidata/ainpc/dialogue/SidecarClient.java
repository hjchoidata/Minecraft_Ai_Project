package io.github.hjchoidata.ainpc.dialogue;

import io.github.hjchoidata.ainpc.rules.Json;
import io.github.hjchoidata.ainpc.rules.NpcReply;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 사이드카 HTTP 클라이언트. 모든 호출은 비동기이고 서버 틱을 막지 않는다.
 * 요청·응답 형식은 shared/schema/turn_request.v1 / turn_response.v1을 따른다.
 */
public final class SidecarClient {
    public static final int SCHEMA_VERSION = 1;

    public record Player(String uuid, String name) {}

    public record QuestView(String id, String title, String state, String progress) {}

    public record Relationship(int affinity, String tier, Long firstMetDay, String knownName,
                               List<QuestView> quests, List<String> completedQuestIds) {}

    public record TurnRequest(int schemaVersion, String worldId, String npcId, String sessionId, Player player,
                              String utterance, Relationship relationship, List<String> allowedIntents,
                              List<String> offerableQuestIds, List<String> turnInReadyQuestIds,
                              List<String> recentEvents) {}

    public record TurnResponse(int schemaVersion, NpcReply reply, String source, int attempts, int latencyMs) {}

    public record SessionEnd(String worldId, String npcId, String sessionId, Player player, List<String> gameEvents) {}

    private final String baseUrl;
    private final Duration timeout;
    private final HttpClient http;

    public SidecarClient(String baseUrl, Duration timeout) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    }

    /** AIPC_SIDECAR_URL(기본 http://127.0.0.1:8765), AIPC_SIDECAR_TIMEOUT_MS(기본 8000). */
    public static SidecarClient fromEnvironment() {
        String url = System.getenv().getOrDefault("AIPC_SIDECAR_URL", "http://127.0.0.1:8765");
        long ms = Long.parseLong(System.getenv().getOrDefault("AIPC_SIDECAR_TIMEOUT_MS", "8000"));
        return new SidecarClient(url, Duration.ofMillis(ms));
    }

    public String baseUrl() {
        return baseUrl;
    }

    public CompletableFuture<TurnResponse> turn(TurnRequest request) {
        return post("/v1/turn", request, timeout)
                .thenApply(body -> Json.GSON.fromJson(body, TurnResponse.class));
    }

    /** 대화 종료 요약은 결과를 기다리지 않는다 (요약 실패해도 게임 진행엔 영향 없음). */
    public CompletableFuture<Void> endSession(SessionEnd request) {
        return post("/v1/session/end", request, Duration.ofSeconds(60)).thenAccept(body -> {});
    }

    private CompletableFuture<String> post(String path, Object body, Duration requestTimeout) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(requestTimeout)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(Json.GSON.toJson(body), StandardCharsets.UTF_8))
                .build();
        return http.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(resp -> {
                    if (resp.statusCode() != 200) {
                        throw new IllegalStateException("sidecar " + path + " HTTP " + resp.statusCode());
                    }
                    return resp.body();
                });
    }
}
