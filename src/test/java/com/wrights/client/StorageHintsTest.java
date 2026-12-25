package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Reader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import com.wrights.client.StorageClicks.Aim;
import com.wrights.client.StorageClicks.Do;
import com.wrights.client.StorageClicks.Pick;
import com.wrights.logistics.ChestRole;

/** Whatever is picked and looked at, the hint names the button for what a click does. */
class StorageHintsTest {
    @Test
    void everyStateHasAHintThatNamesTheButton() throws Exception {
        JsonObject texts;
        try (Reader reader = new java.io.InputStreamReader(StorageHintsTest.class.getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            texts = JsonParser.parseReader(reader).getAsJsonObject();
        }
        Pick[] picks = {Pick.of(ChestRole.DUMP), Pick.of(ChestRole.STORAGE), Pick.of(ChestRole.SUPPLY), Pick.of(ChestRole.REQUEST), Pick.of(null)};
        ChestRole[] roles = {null, ChestRole.DUMP, ChestRole.STORAGE, ChestRole.SUPPLY, ChestRole.REQUEST};
        for (Pick pick : picks) {
            for (ChestRole tagged : roles) {
                for (ChestRole fixed : new ChestRole[] {null, tagged == null ? ChestRole.SUPPLY : tagged}) {
                    for (boolean opens : new boolean[] {true, false}) {
                        Aim aim = new Aim(tagged, fixed, opens, false);
                        String state = pick + " on " + aim;
                        String key = StorageClicks.hint(pick, aim);
                        assertNotNull(texts.get(key), state + ": " + key);
                        String text = texts.get(key).getAsString();
                        Do use = StorageClicks.use(pick, aim);
                        if (use == Do.TAG || use == Do.CHANGE || use == Do.OPEN || use == Do.SETTINGS) {
                            assertTrue(text.contains("Right-click"), state + ": " + text);
                        }
                        if (StorageClicks.attack(aim, true) == Do.REMOVE) {
                            assertTrue(text.contains("Left-click: remove tag"), state + ": " + text);
                        } else {
                            assertTrue(!text.contains("Left-click"), state + ": " + text);
                        }
                        // A right-click with a role picked never leaves an ordinary untagged container untagged.
                        if (pick.role() != null && tagged == null) {
                            assertTrue(use == Do.TAG, state + " does " + use);
                        }
                    }
                }
            }
        }
    }
}
