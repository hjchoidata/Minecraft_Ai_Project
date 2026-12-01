package io.github.hjchoidata.ainpc.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Java 쪽 NpcReply가 shared/schema/npc_reply.v1.schema.json (사이드카가 생성)과 같은 계약인지 확인. */
class SchemaContractTest {

    private static JsonObject schema() throws IOException {
        Path dir = Path.of(System.getProperty("ainpc.schemaDir"));
        return JsonParser.parseString(Files.readString(dir.resolve("npc_reply.v1.schema.json"), StandardCharsets.UTF_8))
                .getAsJsonObject();
    }

    private static String snake(String camel) {
        return camel.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase();
    }

    private static List<String> strings(JsonArray arr) {
        List<String> out = new ArrayList<>();
        arr.forEach(e -> out.add(e.getAsString()));
        return out;
    }

    @Test
    void npcReplyFieldsMatchSchema() throws IOException {
        List<String> javaFields = Arrays.stream(NpcReply.class.getRecordComponents())
                .map(c -> snake(c.getName())).toList();
        assertEquals(new ArrayList<>(schema().getAsJsonObject("properties").keySet()), javaFields);
    }

    @Test
    void enumsMatchSchema() throws IOException {
        JsonObject defs = schema().getAsJsonObject("$defs");
        assertEquals(strings(defs.getAsJsonObject("Intent").getAsJsonArray("enum")),
                Arrays.stream(Intent.values()).map(Intent::wireName).toList());
        assertEquals(strings(defs.getAsJsonObject("PlayerTone").getAsJsonArray("enum")),
                Arrays.stream(PlayerTone.values()).map(PlayerTone::wireName).toList());
    }

    @Test
    void parsesSidecarJson() {
        NpcReply r = Json.GSON.fromJson("""
                {"say":"밀 열여섯 단이면 돼.","emotion":"neutral","intent":"offer_quest",
                 "quest_id":"q_wheat_16","player_tone":"polite","memory_note":null}""", NpcReply.class);
        assertEquals(Intent.OFFER_QUEST, r.intent());
        assertEquals("q_wheat_16", r.questId());
        assertEquals(PlayerTone.POLITE, r.playerTone());
    }
}
