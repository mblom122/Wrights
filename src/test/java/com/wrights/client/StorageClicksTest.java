package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.wrights.client.StorageClicks.Aim;
import com.wrights.client.StorageClicks.Do;
import com.wrights.logistics.ChestRole;

class StorageClicksTest {
    private static Aim chest(ChestRole tagged) {
        return new Aim(tagged, null, true, false);
    }

    @Test
    void shiftRightClickOpensTheSettingsOfAnyContainerWhateverToolIsPicked() {
        // Tagged, untagged or one of the mod's own: the settings open; what they offer differs.
        assertEquals(Do.SETTINGS, StorageClicks.shiftUse(true, true, true));
        assertEquals(java.util.List.of(ChestRole.DUMP, ChestRole.STORAGE, ChestRole.SUPPLY, ChestRole.REQUEST), StorageClicks.roles(null, false));
        assertEquals(java.util.List.of(ChestRole.SUPPLY), StorageClicks.roles(ChestRole.SUPPLY, false));
        // A furnace can be any of the four, and a machine as well. A chest never can.
        assertEquals(java.util.List.of(ChestRole.DUMP, ChestRole.STORAGE, ChestRole.SUPPLY, ChestRole.REQUEST, ChestRole.MACHINE), StorageClicks.roles(null, true));
        assertEquals(java.util.List.of(ChestRole.SUPPLY), StorageClicks.roles(ChestRole.SUPPLY, true));
        // Not allowed yet: the player is told which research is missing, and nothing opens.
        assertEquals(Do.LOCKED, StorageClicks.shiftUse(true, true, false));
        // Not a container, or chest sorting is off on the server: the click is not taken at all.
        assertEquals(Do.NOTHING, StorageClicks.shiftUse(false, true, true));
        assertEquals(Do.NOTHING, StorageClicks.shiftUse(true, false, true));
        assertEquals(Do.NOTHING, StorageClicks.shiftUse(true, false, false));
    }

    @Test
    void aLeftClickRemovesATagAndWarnsFirstWhenTheTagCarriesSettings() {
        assertEquals(Do.NOTHING, StorageClicks.attack(chest(null), false));
        assertEquals(Do.REMOVE, StorageClicks.attack(chest(ChestRole.STORAGE), false));
        Aim set = new Aim(ChestRole.STORAGE, null, true, true);
        assertEquals(Do.WARN, StorageClicks.attack(set, false));
        assertEquals(Do.REMOVE, StorageClicks.attack(set, true));
    }

    @Test
    void onlyShiftAndTheWheelPickTheRole() {
        assertEquals(true, StorageClicks.wheelPicksRole(true, false, false));
        // The plain wheel moves along the hotbar, on a block and in the air alike.
        assertEquals(false, StorageClicks.wheelPicksRole(false, false, false));
        // With the Shift menu showing a scroll is the menu's.
        assertEquals(false, StorageClicks.wheelPicksRole(true, false, true));
        // Ctrl + Shift + scroll opens the menu, and Ctrl + scroll is another tool's.
        assertEquals(false, StorageClicks.wheelPicksRole(true, true, false));
        assertEquals(false, StorageClicks.wheelPicksRole(false, true, false));
    }

    @Test
    void shiftRightClickIsAnotherToolsWhileThatToolIsInTheMiddleOfAPick() {
        // Nothing pending: the container's settings open, also with the Copy tool picked and idle.
        assertEquals(false, StorageClicks.otherToolPicks(false, false, false, false, false));
        assertEquals(false, StorageClicks.otherToolPicks(false, false, false, true, false));
        // The Wrightport's "point at a chest", Bind inventory and the Mining tool's chest pick.
        assertEquals(true, StorageClicks.otherToolPicks(true, false, false, false, false));
        assertEquals(true, StorageClicks.otherToolPicks(false, true, false, false, false));
        assertEquals(true, StorageClicks.otherToolPicks(false, false, true, false, false));
        // The Copy tool in the middle of a pick; the same state left over while another tool is picked does not count.
        assertEquals(true, StorageClicks.otherToolPicks(false, false, false, true, true));
        assertEquals(false, StorageClicks.otherToolPicks(false, false, false, false, true));
    }

    @Test
    void theCopyToolIsInTheMiddleOfAPickByItsStyle() {
        // Two corners: from the first corner on, Shift + right-click sets the second.
        assertEquals(false, StorageClicks.copyMidPick(false, false, false, false, false));
        assertEquals(true, StorageClicks.copyMidPick(false, false, false, false, true));
        // Box: only while it is dragged. A corner left from before does not count.
        assertEquals(true, StorageClicks.copyMidPick(true, false, true, false, false));
        assertEquals(false, StorageClicks.copyMidPick(true, false, false, false, true));
        // Move: only while the move is in hand, where Shift + right-click cancels it.
        assertEquals(true, StorageClicks.copyMidPick(false, true, false, true, false));
        assertEquals(false, StorageClicks.copyMidPick(false, true, false, false, true));
    }
}
