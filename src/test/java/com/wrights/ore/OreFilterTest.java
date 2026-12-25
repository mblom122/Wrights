package com.wrights.ore;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which kinds of ore a player looks for. */
class OreFilterTest {
    private static final int NO_LIMIT = Integer.MAX_VALUE;

    @Test
    void aPickGoesOnAndOffAgain() {
        assertEquals(List.of("iron"), OreFilter.toggle(List.of(), "iron", 1));
        assertEquals(List.of(), OreFilter.toggle(List.of("iron"), "iron", 1));
        assertEquals(List.of("iron", "gold"), OreFilter.toggle(List.of("iron", "coal", "gold"), "coal", 3));
    }

    @Test
    void oneTooManyTakesTheOldestOut() {
        assertEquals(List.of("gold"), OreFilter.toggle(List.of("iron"), "gold", 1));
        assertEquals(List.of("gold", "coal"), OreFilter.toggle(List.of("iron", "gold"), "coal", 2));
        assertEquals(List.of("a", "b", "c", "d", "e"), OreFilter.toggle(List.of("a", "b", "c", "d"), "e", NO_LIMIT));
    }

    @Test
    void nothingCanBePickedWithoutALens() {
        assertEquals(List.of(), OreFilter.toggle(List.of(), "iron", 0));
    }

    @Test
    void onlyWhatThePlayerCanTellApartCounts() {
        var saved = List.of("gone_mod:ore", "iron", "diamond", "gold");
        assertEquals(List.of("iron", "gold"), OreFilter.counting(saved, Set.of("iron", "gold")::contains, 2));
        assertEquals(List.of("gold"), OreFilter.counting(saved, Set.of("iron", "gold")::contains, 1), "The newest stays");
        assertEquals(List.of(), OreFilter.counting(saved, kind -> true, 0));
        assertEquals(saved, OreFilter.counting(saved, kind -> true, NO_LIMIT));
    }
}
