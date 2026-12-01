package io.github.hjchoidata.ainpc.rules;

/** 호감도 단계. 경계값은 rules.json에서 읽는다. 순서가 곧 친밀도 순서다. */
public enum Tier {
    HOSTILE("적대"),
    WARY("경계"),
    NEUTRAL("중립"),
    FRIENDLY("우호"),
    TRUSTED("신뢰");

    private final String label;

    Tier(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean atLeast(Tier other) {
        return ordinal() >= other.ordinal();
    }
}
