package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.client.ControllerAim.Click;
import com.wrights.client.ControllerAim.Settings;

class ControllerAimTest {
    private static final boolean DATA = true;

    /** A spawner stays when it is dug, but a wright can move it. The hint says how, or what is missing for it. */
    @Test
    void aSpecialBlockSaysHowItCanBeMoved() {
        assertEquals("hud.wrights.aim_special", ControllerAim.special(false, true, true, true));
        assertEquals("hud.wrights.aim_special", ControllerAim.special(true, false, true, true));
        assertEquals("hud.wrights.aim_carry_research", ControllerAim.special(true, true, false, false));
        assertEquals("hud.wrights.aim_carry_module", ControllerAim.special(true, true, true, false));
        assertEquals("hud.wrights.aim_carry", ControllerAim.special(true, true, true, true));
        for (String key : List.of("aim_special", "aim_carry_research", "aim_carry_module", "aim_carry")) {
            assertTrue(com.wrights.TestLang.has("hud.wrights." + key), key);
        }
    }

    @Test
    void toolsThatWorkWhereYouAimRestOverAChest() {
        for (String path : List.of("dig/quarry", "dig/tunnel", "dig/stairs_down", "dig/stairs_up", "dig/mine_ores", "routines/harvest",
                "build/shape/circle", "build/place/to_me", "build/place/bridge", "build/place/stairs_up", "build/swap/floor")) {
            assertTrue(ControllerAim.rests(path, DATA, false), path);
            assertFalse(ControllerAim.rests(path, false, false), path);
        }
    }

    /** A pack can put an ordinary floor among the blocks that are never dug. You build on it as on any other, and Dig and Swap rest. */
    @Test
    void buildingGoesOnOverABlockThatIsOnlyNeverDug() {
        for (String path : List.of("build/shape/sphere", "build/place/to_me", "build/place/bridge", "build/place/stairs_up", "build/copy/use", "build/mirror/blocks", "build/carry/pick_up")) {
            assertFalse(ControllerAim.rests(path, DATA, true), path);
        }
        for (String path : List.of("dig/quarry", "dig/tunnel", "dig/stairs_down", "dig/mine_ores", "routines/harvest", "build/swap/floor")) {
            assertTrue(ControllerAim.rests(path, DATA, true), path);
        }
        assertEquals("This block is protected here", com.wrights.TestLang.text(net.minecraft.network.chat.Component.translatable("hud.wrights.aim_protected")));
    }

    @Test
    void theOthersGoOnOverAChest() {
        for (String path : List.of("build/carry/pick_up", "routines/storage", "wrights/link", "jobs", "wrights/info", "dig/scan",
                "build/copy/corners", "build/copy/box", "build/copy/move", "build/copy/use", "build/mirror/blocks", "build", "")) {
            assertFalse(ControllerAim.rests(path, DATA, false), path);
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

    /** Nothing may happen without a word: the player who holds Shift over a chest is told why no menu comes. */
    @Test
    void whenNoMenuComesThePlayerIsToldWhy() {
        assertEquals("hud.wrights.aim_no_menu", ControllerAim.menuAway(true, true, false, false));
        assertTrue(com.wrights.TestLang.has("hud.wrights.aim_no_menu"));
        assertNull(ControllerAim.menuAway(false, true, false, false));
        assertNull(ControllerAim.menuAway(true, false, false, false));
        assertNull(ControllerAim.menuAway(true, true, true, false));
        assertNull(ControllerAim.menuAway(true, true, false, true));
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
        assertEquals(Settings.DIG, ControllerAim.settings("routines/harvest"));
        assertEquals(Settings.NONE, ControllerAim.settings("jobs"));
        assertEquals(Settings.NONE, ControllerAim.settings("build/carry/drop"));
        assertEquals(Settings.NONE, ControllerAim.settings(""));
    }
}
