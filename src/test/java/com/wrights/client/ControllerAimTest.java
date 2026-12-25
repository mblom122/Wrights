package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.client.ControllerAim.Click;
import com.wrights.client.ControllerAim.Settings;

class ControllerAimTest {
    private static final boolean DATA = true;

    @Test
    void toolsThatWorkWhereYouAimRestOverAChest() {
        for (String path : List.of("dig/quarry", "dig/tunnel", "dig/stairs_down", "dig/stairs_up", "dig/mine_ores", "dig/harvest",
                "build/shape/circle", "build/place/to_me", "build/place/bridge", "build/place/stairs_up", "build/swap/floor")) {
            assertTrue(ControllerAim.rests(path, DATA), path);
            assertFalse(ControllerAim.rests(path, false), path);
        }
    }

    @Test
    void theOthersGoOnOverAChest() {
        for (String path : List.of("wrights/carry/pick_up", "wrights/storage", "wrights/link", "wrights/jobs", "wrights/info", "dig/scan",
                "build/copy/corners", "build/copy/box", "build/copy/move", "build/copy/use", "build/mirror/blocks", "build", "")) {
            assertFalse(ControllerAim.rests(path, DATA), path);
        }
    }

    /** Budding Amethyst is never dug, and it is just what Harvest works on. */
    @Test
    void harvestWorksOnWhatItHarvestsAndRestsOverTheRest() {
        assertFalse(ControllerAim.keeps(true, true, true));
        assertTrue(ControllerAim.keeps(true, false, true));
        assertTrue(ControllerAim.keeps(true, true, false));
        assertFalse(ControllerAim.keeps(false, false, true));
        assertFalse(ControllerAim.keeps(false, true, false));
    }

    @Test
    void aPlainClickOnAChestIsTheChests() {
        assertEquals(Click.BLOCK, ControllerAim.click(true, false, false, false));
        // From too far away there is no block to open: nothing starts, and the player is told why.
        assertEquals(Click.REFUSE, ControllerAim.click(true, true, false, false));
        assertEquals(Click.TOOL, ControllerAim.click(false, false, false, false));
        assertEquals(Click.TOOL, ControllerAim.click(false, true, false, false));
    }

    @Test
    void ctrlAndShiftStillReachTheTool() {
        assertEquals(Click.TOOL, ControllerAim.click(true, false, true, false));
        assertEquals(Click.TOOL, ControllerAim.click(true, true, true, false));
    }

    @Test
    void aRunningTunnelCanBeStoppedFromAfar() {
        assertEquals(Click.TOOL, ControllerAim.click(true, true, false, true));
        assertEquals(Click.BLOCK, ControllerAim.click(true, false, false, true));
    }

    @Test
    void shiftAloneOpensNoMenuOverAChestOrWhileAChestIsChosen() {
        assertFalse(ControllerAim.shiftOpensMenu(true, false, false));
        assertFalse(ControllerAim.shiftOpensMenu(false, true, false));
        assertTrue(ControllerAim.shiftOpensMenu(false, false, false));
        assertTrue(ControllerAim.shiftOpensMenu(true, false, true));
        assertTrue(ControllerAim.shiftOpensMenu(false, true, true));
    }

    @Test
    void aClickOnTheLastLevelOpensThatToolsSettings() {
        assertEquals(Settings.PLACE, ControllerAim.settings("build/place/bridge"));
        assertEquals(Settings.SHAPE, ControllerAim.settings("build/shape/circle"));
        assertEquals(Settings.SWAP, ControllerAim.settings("build/swap/floor"));
        assertEquals(Settings.MIRROR, ControllerAim.settings("build/mirror/blocks"));
        assertEquals(Settings.COPY, ControllerAim.settings("build/copy/box"));
        assertEquals(Settings.PASTE, ControllerAim.settings("build/copy/use"));
        assertEquals(Settings.BIND, ControllerAim.settings("wrights/link"));
        assertEquals(Settings.DIG, ControllerAim.settings("dig/quarry"));
        assertEquals(Settings.NONE, ControllerAim.settings("wrights/jobs"));
        assertEquals(Settings.NONE, ControllerAim.settings("wrights/carry/drop"));
        assertEquals(Settings.NONE, ControllerAim.settings(""));
    }
}
