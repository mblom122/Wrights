package com.wrights.logistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Reader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import com.wrights.logistics.StorageNets.Outcome;

/** Every click with the Storage task gets an answer the player can read: one that worked, and each reason why not. */
class StorageAnswersTest {
    private static JsonObject texts() throws Exception {
        try (Reader reader = new java.io.InputStreamReader(StorageAnswersTest.class.getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static String key(Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void aTagThatWasSetChangedOrRemovedIsSaid() {
        assertEquals("commands.wrights.storage.now_tagged", key(StorageEdits.answer(null, ChestRole.STORAGE)));
        assertEquals("commands.wrights.storage.now_role", key(StorageEdits.answer(ChestRole.STORAGE, ChestRole.SUPPLY)));
        // A furnace is not called a chest.
        assertEquals("commands.wrights.storage.now_machine", key(StorageEdits.answer(null, ChestRole.MACHINE)));
        assertEquals("commands.wrights.storage.now_machine", key(StorageEdits.answer(ChestRole.STORAGE, ChestRole.MACHINE)));
        assertEquals("commands.wrights.storage.now_role", key(StorageEdits.answer(ChestRole.MACHINE, ChestRole.STORAGE)));
        assertEquals("commands.wrights.storage.tag_removed", key(StorageEdits.answer(ChestRole.DUMP, null)));
        // The role the chest had already: nothing changed, nothing is said.
        assertNull(StorageEdits.answer(ChestRole.DUMP, ChestRole.DUMP));
        assertNull(StorageEdits.answer(null, null));
        // The role is named with the word the row of roles shows.
        Object role = ((TranslatableContents) StorageEdits.answer(null, ChestRole.REQUEST).getContents()).getArgs()[0];
        assertEquals("hud.wrights.storage_role_request", key((Component) role));
    }

    @Test
    void everyAnswerAndEveryRefusalHasItsWords() throws Exception {
        JsonObject texts = texts();
        for (String key : new String[] {"commands.wrights.storage.now_tagged", "commands.wrights.storage.now_role", "commands.wrights.storage.tag_removed",
                "commands.wrights.storage.role_fixed_named", "hud.wrights.storage_remove_warn", "hud.wrights.storage_key_settings", "hud.wrights.storage_settings", "menu.wrights.storage_pick_role"}) {
            assertNotNull(texts.get(key), key);
        }
        for (Outcome outcome : Outcome.values()) {
            if (outcome == Outcome.OK || outcome == Outcome.NEEDS_RESEARCH || outcome == Outcome.NEEDS_CHESTS) {
                // The two research refusals name the project, with the words every locked thing uses.
                continue;
            }
            String key = StorageEdits.messageKey(outcome);
            assertNotNull(texts.get(key), outcome + " has no words: " + key);
            assertTrue(texts.get(key).getAsString().length() > 10, key);
        }
        for (ChestRole role : ChestRole.values()) {
            assertNotNull(texts.get("hud.wrights.storage_role_" + role.id()), role.id());
            assertNotNull(texts.get("hud.wrights.storage_role_tip_" + role.id()), role.id());
        }
        // The fixed-role text names the chest and does not send the player off to break it.
        String fixed = texts.get("commands.wrights.storage.role_fixed_named").getAsString();
        assertTrue(fixed.contains("%s") && !fixed.toLowerCase(java.util.Locale.ROOT).contains("break"), fixed);
    }
}
