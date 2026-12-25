package com.wrights.release;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

/** The words on the screens of both assemblers. */
class AssemblerWordsTest {
    private static final Pattern MAKE = Pattern.compile("\\b(make|makes|made|making)\\b", Pattern.CASE_INSENSITIVE);
    private final JsonObject lang;

    AssemblerWordsTest() throws Exception {
        try (var in = new InputStreamReader(AssemblerWordsTest.class.getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            lang = JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    private String text(String key) {
        assertTrue(lang.has(key), key);
        return lang.get(key).getAsString();
    }

    @Test
    void neitherAssemblerSaysMake() {
        for (Map.Entry<String, JsonElement> each : lang.entrySet()) {
            String key = each.getKey();
            // "Make room" is about the player's own hands.
            if ((key.startsWith("screen.wrights.advanced_") || key.startsWith("screen.wrights.make_") || key.startsWith("screen.wrights.assembler_")
                    || key.matches("item\\.wrights\\.(can_be_)?made_in_.*")) && !each.getValue().getAsString().startsWith("Make room")) {
                assertFalse(MAKE.matcher(each.getValue().getAsString()).find(), key + ": " + each.getValue());
            }
        }
        assertEquals("Build", text("screen.wrights.make_start"));
    }

    @Test
    void theAdvancedAssemblerCallsEveryNetworkDigitalStorage() {
        for (Map.Entry<String, JsonElement> each : lang.entrySet()) {
            if (each.getKey().startsWith("screen.wrights.advanced_")) {
                assertFalse(each.getValue().getAsString().matches(".*(AE2|Refined).*"), each.toString());
            }
        }
        assertEquals("Digital storage: online", text("screen.wrights.advanced_digital_online"));
        assertEquals("Digital storage: offline", text("screen.wrights.advanced_digital_offline"));
        assertEquals("No storage linked", text("screen.wrights.advanced_no_storage"));
    }

    @Test
    void noTextSendsThePlayerToATabThatIsGone() {
        assertEquals("Build", text("screen.wrights.advanced_build"));
        assertEquals("Storage", text("screen.wrights.advanced_storage"));
        for (Map.Entry<String, JsonElement> each : lang.entrySet()) {
            String text = each.getValue().getAsString();
            assertFalse(text.contains("Parts tab") || text.contains("press Make") || text.contains("see Make") || text.contains("Keep in stock"), each.toString());
            // Only the Basic Assembler still has that tab.
            assertTrue(!text.contains("Components tab") || text.contains("Basic Assembler has a Components tab"), each.toString());
        }
    }
}
