package com.wrights.dig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class DigRulesTest {
    @Test
    void blocksVanishUntilTheyCanBeKept() {
        for (DigMode mode : DigMode.values()) {
            assertEquals(DigMode.VOID, DigRules.allowed(mode, false, true), mode.name());
            assertEquals(mode, DigRules.allowed(mode, true, true), mode.name());
        }
    }

    @Test
    void aWayIsLockedUntilItsProjectIsDone() {
        java.util.Set<com.wrights.research.ResearchNode> done = new java.util.HashSet<>();
        assertNull(DigRules.missing(DigMode.VOID, done::contains));
        assertEquals(com.wrights.research.ResearchNode.KEEP_BLOCKS, DigRules.missing(DigMode.KEEP, done::contains));
        assertEquals(com.wrights.research.ResearchNode.FORTUNE_1, DigRules.missing(DigMode.FORTUNE, done::contains));
        assertEquals(com.wrights.research.ResearchNode.SILK_TOUCH, DigRules.missing(DigMode.SILK, done::contains));
        done.add(com.wrights.research.ResearchNode.FORTUNE_1);
        assertNull(DigRules.missing(DigMode.FORTUNE, done::contains));
    }

    @Test
    void aServerWithoutVoidAlwaysGivesTheBlocks() {
        assertEquals(DigMode.KEEP, DigRules.allowed(DigMode.VOID, true, false));
        assertEquals(DigMode.FORTUNE, DigRules.allowed(DigMode.FORTUNE, true, false));
        for (DigMode mode : DigMode.values()) {
            assertEquals(DigMode.KEEP, DigRules.allowed(mode, false, false), mode.name());
        }
    }
}
