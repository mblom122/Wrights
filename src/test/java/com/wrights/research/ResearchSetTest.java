package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ResearchSetTest {
    /** Numbers past 64 are projects of their own, and not the first ones once more. */
    @Test
    void holdsFarMoreThanSixtyFourProjects() {
        var set = ResearchSet.EMPTY;
        for (int i = 0; i < 300; i += 3) {
            set = set.with(i);
        }
        assertEquals(100, set.size());
        for (int i = 0; i < 400; i++) {
            assertEquals(i < 300 && i % 3 == 0, set.has(i), "Project " + i);
        }
        assertFalse(ResearchSet.EMPTY.with(64).has(0));
        assertFalse(ResearchSet.EMPTY.with(0).has(64));
        assertTrue(set.without(297).has(294));
        assertFalse(set.without(297).has(297));
    }

    @Test
    void equalSetsAreEqualHoweverTheyWereMade() {
        assertEquals(ResearchSet.EMPTY, ResearchSet.EMPTY.with(130).without(130));
        assertEquals(ResearchSet.EMPTY.with(2).with(90), ResearchSet.EMPTY.with(90).with(2));
        assertEquals(ResearchSet.EMPTY.with(2).hashCode(), ResearchSet.EMPTY.with(2).with(200).without(200).hashCode());
        assertNotEquals(ResearchSet.EMPTY.with(2), ResearchSet.EMPTY.with(66));
        assertTrue(ResearchSet.EMPTY.isEmpty() && !ResearchSet.EMPTY.with(99).isEmpty());
    }

    @Test
    void knowsWhatIsNewSinceAnother() {
        var before = ResearchSet.EMPTY.with(3).with(70);
        assertFalse(before.addsTo(before));
        assertFalse(before.without(70).addsTo(before));
        assertTrue(before.with(71).addsTo(before));
        assertTrue(before.addsTo(ResearchSet.EMPTY));
    }

    /** The lab's screen gets numbers that fit in a short. */
    @Test
    void travelsInPartsThatFitInAShort() {
        var set = ResearchSet.EMPTY.with(0).with(14).with(15).with(63).with(64).with(65).with(149);
        int[] parts = new int[ResearchSet.parts(150)];
        assertEquals(10, parts.length);
        for (int i = 0; i < parts.length; i++) {
            parts[i] = (short) set.part(i);
            assertTrue(parts[i] >= 0);
        }
        assertEquals(set, ResearchSet.ofParts(parts.length, i -> parts[i]));
        assertEquals(1, ResearchSet.parts(1));
        assertEquals(2, ResearchSet.parts(16));
    }

    @Test
    void travelsByNameAndSkipsWhatIsNotKnownHere() {
        var set = ResearchSet.of(ResearchNode.MINING, ResearchNode.ASSEMBLER_HYPER);
        assertEquals(List.of("mining", "assembler_hyper"), set.ids());
        assertEquals(set, ResearchSet.ofIds(List.of("assembler_hyper", "not_made_yet", "mining")));
        assertEquals(ResearchNode.count(), ResearchSet.all().size());
        assertTrue(ResearchSet.all().has(ResearchNode.ASSEMBLER_HYPER));
        assertFalse(ResearchSet.all().has(null));
    }
}
