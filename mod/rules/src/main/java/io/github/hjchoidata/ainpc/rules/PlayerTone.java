package io.github.hjchoidata.ainpc.rules;

import com.google.gson.annotations.SerializedName;

/** LLM이 분류한 플레이어 말투. 호감도 변화량은 rules.json의 표와 상한이 정한다. */
public enum PlayerTone {
    @SerializedName("polite") POLITE("polite"),
    @SerializedName("neutral") NEUTRAL("neutral"),
    @SerializedName("rude") RUDE("rude"),
    @SerializedName("manipulative") MANIPULATIVE("manipulative");

    private final String wireName;

    PlayerTone(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }
}
