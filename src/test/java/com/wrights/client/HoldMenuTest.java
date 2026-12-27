package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.client.HoldMenu.Entry;

class HoldMenuTest {
    private final List<String> picked = new ArrayList<>();
    private List<Entry> tree = new ArrayList<>();
    private HoldMenu menu;

    @BeforeEach
    void setUp() {
        tree = new ArrayList<>(List.of(
                entry("build", true, null,
                        entry("shape", false, null, entry("circle", false, null), entry("sphere", true, null)),
                        entry("bridge", true, null)),
                entry("copy", false, null, entry("new", false, null)),
                entry("mirror", false, "locked"),
                entry("wrights", false, null)));
        menu = new HoldMenu(() -> tree);
    }

    private Entry entry(String id, boolean on, String lock, Entry... children) {
        return new Entry(id, "label." + id, id, lock, on, () -> picked.add(id), List.of(children));
    }

    private String selectedId() {
        return menu.entries().get(menu.selected()).id();
    }

    @Test
    void opensOnTheToolInUseWithoutPickingIt() {
        assertFalse(menu.isOpen());
        menu.openTop();
        assertTrue(menu.isOpen());
        assertEquals(0, menu.level());
        assertEquals("build", selectedId());
        assertEquals(List.of(), picked);
        assertEquals(List.of(), menu.parents());
    }

    @Test
    void scrollPicksTheNextEntryOnce() {
        menu.openTop();
        menu.scroll(1);
        assertEquals("copy", selectedId());
        assertEquals(List.of("copy"), picked);
    }

    @Test
    void scrollSkipsLockedEntriesAndWraps() {
        menu.openTop();
        menu.scroll(-1);
        assertEquals("wrights", selectedId());
        menu.scroll(-1);
        assertEquals("copy", selectedId());
        menu.scroll(1);
        menu.scroll(1);
        assertEquals("build", selectedId());
        assertEquals(List.of("wrights", "copy", "wrights", "build"), picked);
    }

    @Test
    void scrollStaysWhenEverythingElseIsLocked() {
        tree = List.of(entry("a", true, null), entry("b", false, "locked"), entry("c", false, "locked"));
        menu.openTop();
        menu.scroll(1);
        menu.scroll(-1);
        assertEquals("a", selectedId());
        assertEquals(List.of(), picked);
    }

    @Test
    void enterOpensOnTheChildInUse() {
        menu.openTop();
        assertTrue(menu.enter());
        assertEquals(1, menu.level());
        assertEquals("bridge", selectedId());
        assertEquals(1, menu.parents().size());
        assertEquals("build", menu.parents().get(0).entries().get(menu.parents().get(0).selected()).id());
        assertEquals(List.of(), picked);
    }

    @Test
    void enterDoesNothingOnALeaf() {
        menu.openTop();
        menu.enter();
        assertFalse(menu.enter());
        assertEquals(1, menu.level());
        assertEquals("bridge", selectedId());
    }

    @Test
    void enterReachesTheThirdLevel() {
        menu.openTop();
        menu.enter();
        menu.scroll(1);
        assertEquals("shape", selectedId());
        assertTrue(menu.enter());
        assertEquals(2, menu.level());
        assertEquals("sphere", selectedId());
        assertEquals(2, menu.parents().size());
    }

    @Test
    void backReturnsToTheParentItCameFrom() {
        menu.openTop();
        menu.enter();
        menu.scroll(1);
        menu.enter();
        assertTrue(menu.back());
        assertEquals(1, menu.level());
        assertEquals("shape", selectedId());
        assertTrue(menu.back());
        assertEquals("build", selectedId());
        assertFalse(menu.back());
        assertEquals(0, menu.level());
    }

    @Test
    void openingAgainStartsAtTheFirstLevel() {
        menu.openTop();
        menu.enter();
        menu.close();
        assertFalse(menu.isOpen());
        menu.openTop();
        assertEquals(0, menu.level());
        assertEquals("build", selectedId());
    }

    @Test
    void anEmptyTreeHasNothingSelected() {
        tree = List.of();
        menu.openTop();
        menu.scroll(1);
        assertFalse(menu.enter());
        assertFalse(menu.back());
        assertEquals(-1, menu.selected());
        assertEquals(0, menu.level());
        assertEquals(List.of(), menu.entries());
    }

    @Test
    void scrollFromNothingInUsePicksTheFirstEntryThatIsOpen() {
        tree = List.of(entry("a", false, "locked"), entry("b", false, null), entry("c", false, null));
        menu.openTop();
        assertEquals(-1, menu.selected());
        menu.scroll(1);
        assertEquals("b", selectedId());
        menu.close();
        menu.openTop();
        menu.scroll(-1);
        assertEquals("c", selectedId());
    }

    @Test
    void fallsBackWhenTheOpenedEntryDisappears() {
        menu.openTop();
        menu.enter();
        tree = List.of(entry("copy", true, null), entry("wrights", false, null));
        assertEquals(0, menu.level());
        assertEquals("copy", selectedId());
        menu.scroll(1);
        assertEquals("wrights", selectedId());
        assertEquals(0, menu.level());
    }

    @Test
    void fallsBackWhenTheOpenedEntryIsLocked() {
        menu.openTop();
        menu.enter();
        tree = List.of(entry("build", true, "locked", entry("bridge", true, null)), entry("copy", false, null));
        assertEquals(0, menu.level());
        assertEquals("build", selectedId());
        assertFalse(menu.enter());
        menu.scroll(1);
        assertEquals("copy", selectedId());
    }

    @Test
    void theSelectionMovesToTheEntryInUseWhenItsOwnDisappears() {
        menu.openTop();
        menu.scroll(1);
        tree = List.of(entry("build", false, null), entry("wrights", true, null));
        assertEquals("wrights", selectedId());
    }

    @Test
    void theSelectionKeepsItsIdWhenTheOrderChanges() {
        tree = List.of(entry("a", true, null), entry("b", false, "locked"), entry("c", false, null));
        menu.openTop();
        menu.scroll(1);
        assertEquals("c", selectedId());
        tree = List.of(entry("c", true, null), entry("a", false, null), entry("b", false, null));
        assertEquals("c", selectedId());
        assertEquals(List.of("c"), picked);
    }

    @Test
    void theOpenedEntryKeepsItsIdWhenTheOrderChanges() {
        menu.openTop();
        menu.enter();
        tree = List.of(entry("copy", false, null), entry("build", true, null, entry("bridge", true, null), entry("shape", false, null)));
        assertEquals(1, menu.level());
        assertEquals("bridge", selectedId());
        assertEquals(1, menu.parents().get(0).selected());
    }

    /** Hold Shift and scroll straight through what you were on. */
    @Test
    void opensAtTheLevelOfTheToolInUse() {
        tree = List.of(entry("build", true, null,
                entry("place", false, null, entry("bridge", false, null)),
                entry("shape", true, null, entry("circle", false, null), entry("sphere", true, null))), entry("dig", false, null));
        menu.open();
        assertEquals(2, menu.level());
        assertEquals("sphere", selectedId());
        assertEquals(List.of(), picked);
        menu.scroll(1);
        assertEquals(List.of("circle"), picked);
        assertTrue(menu.back());
        assertEquals("shape", selectedId());
        assertTrue(menu.back());
        assertEquals("build", selectedId());
        assertFalse(menu.back());
    }

    @Test
    void aToolWithoutAThirdLevelOpensAtItsOwn() {
        menu.open();
        assertEquals(1, menu.level());
        assertEquals("bridge", selectedId());
    }

    @Test
    void opensAtTheTopWithNothingInUse() {
        tree = List.of(entry("build", false, null, entry("shape", false, null)), entry("dig", false, null));
        menu.open();
        assertEquals(0, menu.level());
        assertEquals(-1, menu.selected());
    }

    @Test
    void openingAgainFollowsAToolChangedElsewhere() {
        menu.open();
        menu.close();
        tree = List.of(entry("build", false, null, entry("shape", false, null)), entry("dig", true, null, entry("quarry", false, null), entry("tunnel", true, null)));
        menu.open();
        assertEquals(1, menu.level());
        assertEquals("tunnel", selectedId());
    }

    @Test
    void aLockedToolOpensAtTheNearestLevelThereIs() {
        tree = List.of(entry("build", true, null, entry("place", false, null), entry("shape", true, "research", entry("circle", true, null))));
        menu.open();
        assertEquals(1, menu.level());
        assertEquals("shape", selectedId());
        tree = List.of(entry("build", true, "research", entry("place", true, null)), entry("dig", false, null));
        menu.close();
        menu.open();
        assertEquals(0, menu.level());
    }

    /** Ctrl + Shift goes to the tools, and the menu stays there when Ctrl is let go of. */
    @Test
    void openTopGoesOutFromAnyLevelAndTheNextOpenComesBack() {
        menu.open();
        assertEquals(1, menu.level());
        menu.openTop();
        assertEquals(0, menu.level());
        assertEquals("build", selectedId());
        assertEquals(List.of(), picked);
        menu.close();
        menu.open();
        assertEquals(1, menu.level());
    }

    @Test
    void thePathNamesWhatIsSelected() {
        menu.open();
        assertEquals("build/bridge", menu.path());
        menu.back();
        assertEquals("build", menu.path());
        tree = List.of();
        assertEquals("", menu.path());
    }

    private HoldMenu.Act click() {
        return menu.click(path -> !path.endsWith("bridge"));
    }

    /** Shift opens on the tool in use, and a left-click there is its quick settings at once. */
    @Test
    void aLeftClickOnTheToolInUseIsItsSettings() {
        tree = List.of(entry("shape", true, null, entry("circle", false, null), entry("sphere", true, null)));
        menu.open();
        assertEquals(HoldMenu.Act.SETTINGS, click());
        assertEquals("shape/sphere", menu.path());
        assertEquals(List.of(), picked);
    }

    /** The scroll already switched to it, so there is nothing left to choose: the first click opens its settings. */
    @Test
    void oneLeftClickIsEnoughAfterAScroll() {
        tree = List.of(entry("shape", true, null, entry("circle", false, null), entry("sphere", true, null)));
        menu.open();
        menu.scroll(-1);
        assertEquals("shape/circle", menu.path());
        assertEquals(HoldMenu.Act.SETTINGS, click());
        assertEquals(List.of("circle"), picked);
    }

    /** One without quick settings says so on the second click. The first one only confirms it. */
    @Test
    void aToolWithoutSettingsIsConfirmedFirst() {
        tree = List.of(entry("box", true, null), entry("bridge", false, null));
        menu.open();
        menu.scroll(1);
        assertEquals(HoldMenu.Act.CHOOSE, click());
        assertEquals(HoldMenu.Act.NO_SETTINGS, click());
    }

    @Test
    void scrollingAwayAndBackIsStillTheToolInUse() {
        tree = List.of(entry("shape", true, null, entry("circle", false, null), entry("sphere", true, null)));
        menu.open();
        menu.scroll(1);
        menu.scroll(1);
        assertEquals("shape/sphere", menu.path());
        assertEquals(HoldMenu.Act.SETTINGS, click());
    }

    @Test
    void aLeftClickOpensAGroupAndStandsOnTheToolInUseThere() {
        menu.openTop();
        assertEquals(HoldMenu.Act.OPEN, click());
        assertEquals("build/bridge", menu.path());
        assertEquals(HoldMenu.Act.NO_SETTINGS, click());
        assertEquals("build/bridge", menu.path());
    }

    @Test
    void aLockedOneAndNothingAtAllDoNothing() {
        tree = List.of(entry("mirror", true, "locked"));
        menu.open();
        assertEquals(HoldMenu.Act.LOCKED, click());
        tree = List.of(entry("copy", false, null));
        assertEquals(HoldMenu.Act.NONE, click());
    }

    /** One level a click, from the innermost to the top, and there it stops. */
    @Test
    void aRightClickGoesBackFromEveryLevel() {
        tree = List.of(entry("build", true, null, entry("shape", true, null, entry("sphere", true, null))));
        menu.open();
        assertEquals(2, menu.level());
        assertTrue(menu.back());
        assertEquals(HoldMenu.Act.OPEN, menu.act(path -> true));
        assertTrue(menu.back());
        assertEquals(0, menu.level());
        assertFalse(menu.back());
    }

    /** The menu names what both buttons do with what is marked, and each line has its words. */
    @Test
    void theHintsNameBothButtons() {
        assertEquals("settings", does("left_click", 1, false, HoldMenu.Act.SETTINGS));
        assertEquals("open", does("left_click", 0, false, HoldMenu.Act.OPEN));
        assertEquals("choose", does("left_click", 1, false, HoldMenu.Act.CHOOSE));
        assertEquals(null, does("left_click", 1, false, HoldMenu.Act.NO_SETTINGS));
        assertEquals("back", does("right_click", 1, false, HoldMenu.Act.OPEN));
        assertEquals(null, does("right_click", 0, false, HoldMenu.Act.OPEN), "It does nothing at the top");
        // Ctrl + Shift: the tool's page.
        assertEquals("options", does("right_click", 0, true, HoldMenu.Act.OPEN));
        assertEquals("open", does("left_click", 0, true, HoldMenu.Act.OPEN));
        for (int level = 0; level < 3; level++) {
            for (HoldMenu.Act act : HoldMenu.Act.values()) {
                for (boolean options : new boolean[] {false, true}) {
                    for (String[] row : HoldMenuHud.rows(level, options, act)) {
                        assertTrue(com.wrights.TestLang.has("hud.wrights.hold_key_" + row[0]), row[0]);
                        assertTrue(com.wrights.TestLang.has("hud.wrights.hold_do_" + row[1]), row[1]);
                    }
                }
            }
        }
    }

    private static String does(String button, int level, boolean options, HoldMenu.Act act) {
        return HoldMenuHud.rows(level, options, act).stream().filter(row -> row[0].equals(button)).map(row -> row[1]).findFirst().orElse(null);
    }
}
