package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.wrights.client.StorageClicks.Aim;
import com.wrights.client.StorageClicks.Do;
import com.wrights.client.StorageClicks.Pick;
import com.wrights.logistics.ChestRole;

class StorageClicksTest {
    private static final Pick STORAGE = Pick.of(ChestRole.STORAGE);
    private static final Pick NO_TAG = Pick.of(null);

    private static Aim chest(ChestRole tagged) {
        return new Aim(tagged, null, true, false);
    }

    private static Aim barrelWithoutScreen(ChestRole tagged) {
        return new Aim(tagged, null, false, false);
    }

    private static Aim own(ChestRole tagged) {
        return new Aim(tagged, ChestRole.SUPPLY, true, false);
    }

    @Test
    void aRightClickOnAnUntaggedChestTagsItAsThePickedRole() {
        assertEquals(Do.TAG, StorageClicks.use(STORAGE, chest(null)));
        assertEquals(ChestRole.STORAGE, StorageClicks.sets(STORAGE, chest(null)));
        assertEquals(Do.TAG, StorageClicks.use(STORAGE, barrelWithoutScreen(null)));
        assertEquals("hud.wrights.storage_hint_tag", StorageClicks.hint(STORAGE, chest(null)));
    }

    @Test
    void aRightClickOnAChestThatHasThePickedRoleOpensIt() {
        assertEquals(Do.OPEN, StorageClicks.use(STORAGE, chest(ChestRole.STORAGE)));
        assertEquals("hud.wrights.storage_hint_open_remove", StorageClicks.hint(STORAGE, chest(ChestRole.STORAGE)));
    }

    @Test
    void aContainerWithNoScreenOfItsOwnOpensItsSettingsInstead() {
        assertEquals(Do.SETTINGS, StorageClicks.use(STORAGE, barrelWithoutScreen(ChestRole.STORAGE)));
        assertEquals("hud.wrights.storage_hint_settings", StorageClicks.hint(STORAGE, barrelWithoutScreen(ChestRole.STORAGE)));
    }

    @Test
    void aRightClickWithAnotherRolePickedChangesTheRole() {
        Pick supply = Pick.of(ChestRole.SUPPLY);
        assertEquals(Do.CHANGE, StorageClicks.use(supply, chest(ChestRole.STORAGE)));
        assertEquals(ChestRole.SUPPLY, StorageClicks.sets(supply, chest(ChestRole.STORAGE)));
        assertEquals("hud.wrights.storage_hint_change", StorageClicks.hint(supply, chest(ChestRole.STORAGE)));
    }

    @Test
    void withNoTagPickedARightClickOpensTheChest() {
        assertEquals(Do.OPEN, StorageClicks.use(NO_TAG, chest(null)));
        assertEquals(Do.OPEN, StorageClicks.use(NO_TAG, chest(ChestRole.DUMP)));
        assertEquals("hud.wrights.storage_hint_open", StorageClicks.hint(NO_TAG, chest(null)));
        assertEquals("hud.wrights.storage_hint_open_remove", StorageClicks.hint(NO_TAG, chest(ChestRole.DUMP)));
        // Nothing to open and nothing to set.
        assertEquals(Do.NOTHING, StorageClicks.use(NO_TAG, barrelWithoutScreen(null)));
        assertEquals("hud.wrights.storage_hint_pick", StorageClicks.hint(NO_TAG, barrelWithoutScreen(null)));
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
    void oneOfTheModsOwnChestsKeepsItsRoleWhateverIsPicked() {
        for (Pick pick : new Pick[] {STORAGE, Pick.of(ChestRole.SUPPLY), Pick.of(ChestRole.DUMP), NO_TAG}) {
            assertEquals(Do.OPEN, StorageClicks.use(pick, own(ChestRole.SUPPLY)), pick.toString());
            assertEquals("hud.wrights.storage_hint_fixed", StorageClicks.hint(pick, own(ChestRole.SUPPLY)));
        }
        assertEquals(Do.FIXED, StorageClicks.attack(own(ChestRole.SUPPLY), false));
        assertEquals(Do.FIXED, StorageClicks.attack(new Aim(ChestRole.SUPPLY, ChestRole.SUPPLY, true, true), true));
        // One that lost its tag gets its own role back, whatever role is picked.
        assertEquals(Do.TAG, StorageClicks.use(STORAGE, own(null)));
        assertEquals(ChestRole.SUPPLY, StorageClicks.sets(STORAGE, own(null)));
    }

    @Test
    void aScrollOverAContainerPicksTheRoleWithShiftTooWhileTheMenuIsNotShowing() {
        assertEquals(true, StorageClicks.scrollPicksRole(true, false, false, false));
        assertEquals(true, StorageClicks.scrollPicksRole(true, false, true, false));
        // With the Shift menu showing a scroll is the menu's, and Ctrl + scroll is another tool's.
        assertEquals(false, StorageClicks.scrollPicksRole(true, false, true, true));
        assertEquals(false, StorageClicks.scrollPicksRole(true, true, false, false));
        assertEquals(false, StorageClicks.scrollPicksRole(false, false, false, false));
        // In the air too, but there Shift opens the menu, and a controller in the other hand leaves the wheel to the hotbar.
        assertEquals(true, StorageClicks.scrollsAnywhere(true, false));
        assertEquals(false, StorageClicks.scrollsAnywhere(true, true));
        assertEquals(false, StorageClicks.scrollsAnywhere(false, false));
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

    @Test
    void theMachineRoleSaysWhereItCanBeSetAndNeverCallsAFurnaceAChest() {
        Pick machine = Pick.of(ChestRole.MACHINE);
        // On a furnace: a line of its own for tagging, the usual one for changing the role.
        assertEquals("hud.wrights.storage_hint_tag_machine", StorageClicks.hint(machine, chest(null), true));
        assertEquals("hud.wrights.storage_hint_change", StorageClicks.hint(machine, chest(ChestRole.STORAGE), true));
        // On a chest a right-click sets nothing, and the line says why.
        assertEquals("hud.wrights.storage_hint_not_machine", StorageClicks.hint(machine, chest(null), false));
        assertEquals("hud.wrights.storage_hint_not_machine", StorageClicks.hint(machine, chest(ChestRole.STORAGE), false));
        // A machine that is one already opens or shows its settings, as every tagged block does.
        assertEquals("hud.wrights.storage_hint_open_remove", StorageClicks.hint(machine, chest(ChestRole.MACHINE), true));
        // One of the mod's own chests keeps its own line, and every other role its usual one.
        assertEquals("hud.wrights.storage_hint_fixed", StorageClicks.hint(machine, own(ChestRole.SUPPLY), false));
        assertEquals("hud.wrights.storage_hint_tag", StorageClicks.hint(STORAGE, chest(null), true));
        assertEquals("hud.wrights.storage_hint_tag", StorageClicks.hint(STORAGE, chest(null), false));
    }
}
