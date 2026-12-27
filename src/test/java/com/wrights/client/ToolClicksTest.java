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
    private static final Now NOTHING = new Now(false, false, false, false, false, false, false);

    @Test
    void leftClickIsTheOrdinaryOneWhenThereIsNothingToLetGoOf() {
        assertEquals(Back.NONE, ToolClicks.back(NOTHING));
    }

    /** One thing a click: the spot before the anchor, and the pin before the copy. */
    @Test
    void leftClickLetsGoOfTheLastThingFirst() {
        assertEquals(Back.SPOT, ToolClicks.back(new Now(false, false, true, true, false, false, false)));
        assertEquals(Back.ANCHOR, ToolClicks.back(new Now(false, false, false, true, false, false, false)));
        assertEquals(Back.PIN, ToolClicks.back(new Now(false, false, false, false, true, false, true)));
        assertEquals(Back.CORNER, ToolClicks.back(new Now(false, false, false, false, false, true, false)));
        assertEquals(Back.COPY, ToolClicks.back(new Now(false, false, false, false, false, false, true)));
    }

    /** Choosing a chest comes before what the tool under it has. */
    @Test
    void leftClickStopsChoosingAChest() {
        assertEquals(Back.PICK, ToolClicks.back(new Now(true, true, true, true, true, true, true)));
    }

    /** In Link mode the picked Beam Link is what goes, and nothing else needs to be there. */
    @Test
    void leftClickLetsGoOfThePickedBeamLink() {
        assertEquals(Back.BEAM, ToolClicks.back(new Now(false, true, false, false, false, false, false)));
        assertEquals(Back.BEAM, ToolClicks.back(new Now(false, true, true, true, true, true, true)));
        assertEquals("hud.wrights.back_beam", Back.BEAM.key());
    }

    /** Shift and a click almost at once: the key is down, and the player does not crouch yet. */
    @Test
    void aClickRightBehindShiftComesWithShift() {
        assertTrue(ToolClicks.shift(true, false));
        assertTrue(ToolClicks.shift(true, true));
        assertTrue(ToolClicks.shift(false, true));
        assertFalse(ToolClicks.shift(false, false));
        assertTrue(ToolClicks.opensMenu(true, ToolClicks.shift(true, false), false, true), "The block must not be hit");
    }

    /** However fast it comes, a click with Shift held is the menu's, and never one of the tool or the world. */
    @Test
    void aClickWithShiftOpensTheMenu() {
        assertTrue(ToolClicks.opensMenu(false, true, false, true));
        assertTrue(ToolClicks.opensMenu(true, true, false, true));
        assertTrue(ToolClicks.opensMenu(true, true, true, true), "Ctrl + Shift + left-click must not hit the world");
        assertFalse(ToolClicks.opensMenu(false, false, false, true), "Without Shift");
        assertFalse(ToolClicks.opensMenu(true, false, false, true), "Without Shift");
        assertFalse(ToolClicks.opensMenu(false, true, true, true), "Ctrl + Shift + right-click opens the tool's page");
        assertFalse(ToolClicks.opensMenu(true, true, false, false), "Over a chest, or while one is chosen");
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

    /** In the Shift menu a left-click goes on and a right-click goes back. No text may say it the other way round. */
    @Test
    void noTextTurnsTheMenuClicksRound() throws Exception {
        JsonObject texts;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), StandardCharsets.UTF_8)) {
            texts = JsonParser.parseReader(in).getAsJsonObject();
        }
        for (String key : texts.keySet()) {
            String said = texts.get(key).getAsString().toLowerCase(java.util.Locale.ROOT).replace("shift + ", "shift+");
            for (String old : java.util.List.of("left-click to go back", "left-click goes back", "left-click goes one level", "scroll to build and right-click", "scroll to dig and right-click", "scroll to copy and right-click",
                    "right-click to go in", "right-click goes in", "right-click goes on:", "right-click build to", "right-click a tool", "shift+right-click opens the quick", "shift+right-click opens quick")) {
                assertFalse(said.contains(old), key + " says " + old);
            }
        }
    }

    /** Ctrl + Shift + right-click opens the tool's own page, and a tool that needs a blueprint opens the blueprints. */
    @Test
    void everyToolHasItsPage() {
        assertEquals("shape", ToolClicks.page("build/shape/box", false));
        assertEquals("copy", ToolClicks.page("build/copy/corners", false));
        assertEquals("copy", ToolClicks.page("build/copy/use", true));
        assertEquals("blueprints", ToolClicks.page("build/copy/use", false));
        assertEquals("blueprints", ToolClicks.page("build/mirror/blueprints", false));
        assertEquals("mirror", ToolClicks.page("build/mirror/blocks", false));
        assertEquals("dig", ToolClicks.page("dig/scan", false));
        assertEquals("harvest_tool", ToolClicks.page("routines/harvest", false));
        assertEquals("storage", ToolClicks.page("storage/dump", false));
        assertEquals("stock", ToolClicks.page("wrights/info", false));
        assertEquals("link", ToolClicks.page("link", false));
        assertEquals("jobs", ToolClicks.page("jobs", false));
        org.junit.jupiter.api.Assertions.assertNull(ToolClicks.page("", false));
    }
}
