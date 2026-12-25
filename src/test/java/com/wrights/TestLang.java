package com.wrights;

import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** The English texts, for tests that check that a key has one. */
public final class TestLang {
    private static final JsonObject TEXTS = read();

    private TestLang() {
    }

    private static JsonObject read() {
        try (var in = new InputStreamReader(TestLang.class.getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static boolean has(String key) {
        return TEXTS.has(key);
    }
}
