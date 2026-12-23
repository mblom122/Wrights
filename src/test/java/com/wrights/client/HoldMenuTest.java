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
        menu.open();
        assertTrue(menu.isOpen());
        assertEquals(0, menu.level());
        assertEquals("build", selectedId());
        assertEquals(List.of(), picked);
        assertEquals(List.of(), menu.parents());
    }

    @Test
    void scrollPicksTheNextEntryOnce() {
        menu.open();
        menu.scroll(1);
        assertEquals("copy", selectedId());
        assertEquals(List.of("copy"), picked);
    }

    @Test
    void scrollSkipsLockedEntriesAndWraps() {
        menu.open();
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
        menu.open();
        menu.scroll(1);
        menu.scroll(-1);
        assertEquals("a", selectedId());
        assertEquals(List.of(), picked);
    }

    @Test
    void enterOpensOnTheChildInUse() {
        menu.open();
        assertTrue(menu.enter());
        assertEquals(1, menu.level());
        assertEquals("bridge", selectedId());
        assertEquals(1, menu.parents().size());
        assertEquals("build", menu.parents().get(0).entries().get(menu.parents().get(0).selected()).id());
        assertEquals(List.of(), picked);
    }

    @Test
    void enterDoesNothingOnALeaf() {
        menu.open();
        menu.enter();
        assertFalse(menu.enter());
        assertEquals(1, menu.level());
        assertEquals("bridge", selectedId());
    }

    @Test
    void enterReachesTheThirdLevel() {
        menu.open();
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
        menu.open();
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
        menu.open();
        menu.enter();
        menu.close();
        assertFalse(menu.isOpen());
        menu.open();
        assertEquals(0, menu.level());
        assertEquals("build", selectedId());
    }

    @Test
    void anEmptyTreeHasNothingSelected() {
        tree = List.of();
        menu.open();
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
        menu.open();
        assertEquals(-1, menu.selected());
        menu.scroll(1);
        assertEquals("b", selectedId());
        menu.close();
        menu.open();
        menu.scroll(-1);
        assertEquals("c", selectedId());
    }

    @Test
    void fallsBackWhenTheOpenedEntryDisappears() {
        menu.open();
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
        menu.open();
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
        menu.open();
        menu.scroll(1);
        tree = List.of(entry("build", false, null), entry("wrights", true, null));
        assertEquals("wrights", selectedId());
    }

    @Test
    void theSelectionKeepsItsIdWhenTheOrderChanges() {
        tree = List.of(entry("a", true, null), entry("b", false, "locked"), entry("c", false, null));
        menu.open();
        menu.scroll(1);
        assertEquals("c", selectedId());
        tree = List.of(entry("c", true, null), entry("a", false, null), entry("b", false, null));
        assertEquals("c", selectedId());
        assertEquals(List.of("c"), picked);
    }

    @Test
    void theOpenedEntryKeepsItsIdWhenTheOrderChanges() {
        menu.open();
        menu.enter();
        tree = List.of(entry("copy", false, null), entry("build", true, null, entry("bridge", true, null), entry("shape", false, null)));
        assertEquals(1, menu.level());
        assertEquals("bridge", selectedId());
        assertEquals(1, menu.parents().get(0).selected());
    }
}
