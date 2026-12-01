package io.github.hjchoidata.ainpc.rules;

import com.google.gson.annotations.SerializedName;

/** LLM이 제안할 수 있는 의도. 이름은 스키마 v1(shared/schema/npc_reply.v1.schema.json)과 같다. */
public enum Intent {
    @SerializedName("none") NONE("none"),
    @SerializedName("small_talk") SMALL_TALK("small_talk"),
    @SerializedName("offer_quest") OFFER_QUEST("offer_quest"),
    @SerializedName("check_turn_in") CHECK_TURN_IN("check_turn_in"),
    @SerializedName("refuse") REFUSE("refuse"),
    @SerializedName("end_conversation") END_CONVERSATION("end_conversation");

    private final String wireName;

    Intent(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public static Intent fromWire(String name) {
        for (Intent i : values()) {
            if (i.wireName.equals(name)) {
                return i;
            }
        }
        throw new IllegalArgumentException("unknown intent: " + name);
    }
}
