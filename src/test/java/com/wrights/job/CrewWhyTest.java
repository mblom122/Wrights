package com.wrights.job;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.Test;

import com.wrights.dig.DigMode;

import static org.junit.jupiter.api.Assertions.*;

class CrewWhyTest {
    /** Also those that are hard to bring about in a test world. */
    @Test
    void everyReasonHasItsWords() throws Exception {
        JsonObject texts;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            texts = JsonParser.parseReader(in).getAsJsonObject();
        }
        for (CrewWhy.Stop stop : CrewWhy.Stop.values()) {
            List<String> keys = switch (stop) {
                case ITEMS -> List.of("menu.wrights.why_items");
                case GEAR -> List.of(stop.key() + "_" + DigMode.FORTUNE.id(), stop.key() + "_" + DigMode.SILK.id());
                default -> List.of(stop.key());
            };
            for (String key : keys) {
                assertTrue(texts.has(key), key);
                assertTrue(stop == CrewWhy.Stop.ITEMS || stop == CrewWhy.Stop.BLOCKED || texts.get(key).getAsString().contains("%s"), key + " does not name the wright");
            }
        }
        for (String key : List.of("limit", "overlap", "someone")) {
            assertTrue(texts.has("message.wrights.crew_why_" + key), key);
        }
    }

    @Test
    void whatEndsByItselfComesFirst() {
        CrewWhy.Stop[] stops = CrewWhy.Stop.values();
        for (int i = 1; i < stops.length; i++) {
            assertFalse(stops[i].passes() && !stops[i - 1].passes(), stops[i] + " comes after " + stops[i - 1]);
        }
    }
}
