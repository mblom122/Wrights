package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wrights.client.ToolClicks.Back;
import com.wrights.client.ToolClicks.Now;
import com.wrights.client.ToolClicks.Use;

class ToolClicksTest {
    private static final Now NOTHING = new Now(false, false, false, false, false, false);

    @Test
    void leftClickIsTheOrdinaryOneWhenThereIsNothingToLetGoOf() {
        assertEquals(Back.NONE, ToolClicks.back(NOTHING));
    }

    /** One thing a click: the spot before the anchor, and the pin before the copy. */
    @Test
    void leftClickLetsGoOfTheLastThingFirst() {
        assertEquals(Back.SPOT, ToolClicks.back(new Now(false, false, true, true, false, false)));
        assertEquals(Back.ANCHOR, ToolClicks.back(new Now(false, false, false, true, false, false)));
        assertEquals(Back.PIN, ToolClicks.back(new Now(false, false, false, false, true, true)));
        assertEquals(Back.COPY, ToolClicks.back(new Now(false, false, false, false, false, true)));
    }

    /** Choosing a chest comes before what the tool under it has. */
    @Test
    void leftClickStopsChoosingAChest() {
        assertEquals(Back.PICK, ToolClicks.back(new Now(true, true, true, true, true, true)));
    }

    /** In Link mode the picked Beam Link is what goes, and nothing else needs to be there. */
    @Test
    void leftClickLetsGoOfThePickedBeamLink() {
        assertEquals(Back.BEAM, ToolClicks.back(new Now(false, true, false, false, false, false)));
        assertEquals(Back.BEAM, ToolClicks.back(new Now(false, true, true, true, true, true)));
        assertEquals("hud.wrights.back_beam", Back.BEAM.key());
    }

    /** However fast it comes, Shift + right-click is the menu, and never a click of the tool. */
    @Test
    void shiftAndRightClickOpensTheMenu() {
        assertTrue(ToolClicks.opensMenu(true, false, true));
        assertFalse(ToolClicks.opensMenu(false, false, true), "Without Shift");
        assertFalse(ToolClicks.opensMenu(true, true, true), "Ctrl + Shift opens the tool's page");
        assertFalse(ToolClicks.opensMenu(true, false, false), "Over a chest, or while one is chosen");
    }

    @Test
    void everyClickHasItsWords() throws Exception {
        JsonObject texts;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            texts = JsonParser.parseReader(in).getAsJsonObject();
        }
        for (Use use : Use.values()) {
            String text = texts.get(use.key()).getAsString();
            assertTrue(text.startsWith("Right-click") || text.startsWith("Ctrl+right-click"), text);
        }
        for (Back back : Back.values()) {
            if (back != Back.NONE && back != Back.COPY) {
                assertTrue(texts.get(back.key()).getAsString().startsWith("Left-click: "), back.key());
            }
        }
    }

    /** The old quick click is gone from every tool, so no text may tell of it, but for the chest's settings and the tool's page. */
    @Test
    void noTextTellsOfTheOldShiftClick() throws Exception {
        // A chest's settings, whatever tool is picked. That one stays.
        var chest = java.util.Set.of("help.wrights.chests.p_rules", "help.wrights.keys.p2", "hud.wrights.storage_filter_hint", "hud.wrights.storage_key_settings");
        JsonObject texts;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            texts = JsonParser.parseReader(in).getAsJsonObject();
        }
        for (String key : texts.keySet()) {
            String said = texts.get(key).getAsString().toLowerCase(java.util.Locale.ROOT).replace(" ", "").replace("ctrl+shift", "");
            boolean tells = said.contains("shift+right-click") || said.contains("shift+air") || said.contains("sneak-click") || said.contains("orsneak") || said.contains("shifttweaks");
            assertFalse(tells && !chest.contains(key), key);
        }
    }
}
