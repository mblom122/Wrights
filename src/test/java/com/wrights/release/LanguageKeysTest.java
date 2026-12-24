package com.wrights.release;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LanguageKeysTest {
    /** The game keeps the last of two without a word, so a change to the first would do nothing. */
    @Test
    void noKeyStandsTwice() throws Exception {
        String text;
        try (var file = LanguageKeysTest.class.getResourceAsStream("/assets/wrights/lang/en_us.json")) {
            text = new String(file.readAllBytes(), StandardCharsets.UTF_8);
        }
        Set<String> seen = new HashSet<>();
        List<String> twice = new ArrayList<>();
        var keys = Pattern.compile("^\\s*\"([^\"]+)\"\\s*:", Pattern.MULTILINE).matcher(text);
        while (keys.find()) {
            if (!seen.add(keys.group(1))) {
                twice.add(keys.group(1));
            }
        }
        assertTrue(seen.size() > 1000);
        assertEquals(List.of(), twice);
    }
}
