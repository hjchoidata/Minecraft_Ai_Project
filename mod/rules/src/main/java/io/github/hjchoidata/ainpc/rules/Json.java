package io.github.hjchoidata.ainpc.rules;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** 계약 JSON은 snake_case. rules·replay-cli·모드가 같은 설정을 쓴다. */
public final class Json {
    public static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .disableHtmlEscaping()
            .create();

    private Json() {}
}
