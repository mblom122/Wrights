package com.wrights.power;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BeamMathTest {
    @Test
    void reachIsMeasuredFromMiddleToMiddle() {
        assertTrue(BeamMath.inRange(32, 0, 0, 32));
        assertFalse(BeamMath.inRange(33, 0, 0, 32));
        assertTrue(BeamMath.inRange(0, -64, 0, 64));
        // 20, 20 and 15 make 32.02 blocks.
        assertFalse(BeamMath.inRange(20, 20, 15, 32));
        assertTrue(BeamMath.inRange(20, 20, 14, 32));
        assertFalse(BeamMath.inRange(0, 0, 0, 0));
    }

    @Test
    void theDistanceSaidIsTheSmallestReachThatDoes() {
        assertEquals(0, BeamMath.distance(0, 0, 0));
        assertEquals(32, BeamMath.distance(0, 32, 0));
        assertEquals(33, BeamMath.distance(20, 20, 15));
        for (int d = 1; d < 70; d++) {
            int said = BeamMath.distance(d, 3, -7);
            assertTrue(BeamMath.inRange(d, 3, -7, said) && !BeamMath.inRange(d, 3, -7, said - 1), "at " + d);
        }
    }

    @Test
    void theProjectsNeedWhatTheRecipeTakes() {
        // Resonance Crystal and Gold Plating come with the Advanced Assembler; the project itself opens Obsidian Plating and the Lift Coil.
        assertEquals(java.util.List.of(com.wrights.research.ResearchNode.ADVANCED_ASSEMBLER), com.wrights.research.ResearchNode.BEAM_LINKS.needs());
        assertEquals(java.util.List.of(com.wrights.research.ResearchNode.BEAM_LINKS), com.wrights.research.ResearchNode.BEAM_LINKS_2.needs());
        assertEquals(java.util.List.of(com.wrights.research.ResearchNode.BEAM_LINKS_2), com.wrights.research.ResearchNode.BEAM_LINKS_3.needs());
    }

    @Test
    void theRateIsWhatWentThroughInASecond() {
        assertEquals(4000, BeamMath.perTick(80_000));
        assertEquals(0, BeamMath.perTick(0));
        assertEquals(1, BeamMath.perTick(10));
    }
}
