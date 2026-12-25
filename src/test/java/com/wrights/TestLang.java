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

    /** The words a player reads, with every key in it looked up. */
    public static String text(net.minecraft.network.chat.Component said) {
        StringBuilder out = new StringBuilder();
        if (said.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words) {
            Object[] with = java.util.Arrays.stream(words.getArgs()).map(one -> one instanceof net.minecraft.network.chat.Component inner ? text(inner) : one).toArray();
            out.append(has(words.getKey()) ? String.format(TEXTS.get(words.getKey()).getAsString(), with) : words.getKey());
        } else {
            out.append(said.plainCopy().getString());
        }
        said.getSiblings().forEach(one -> out.append(text(one)));
        return out.toString();
    }

    public static boolean has(String key) {
        return TEXTS.has(key);
    }
}
