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
    void powerIsSharedEvenly() {
        assertArrayEquals(new int[] {1000, 1000, 1000, 1000}, BeamMath.share(4000, new int[] {9000, 9000, 9000, 9000}));
        assertArrayEquals(new int[] {4000}, BeamMath.share(4000, new int[] {9000}));
        assertArrayEquals(new int[0], BeamMath.share(4000, new int[0]));
    }

    @Test
    void whatOneHasNoRoomForGoesToTheOthers() {
        assertArrayEquals(new int[] {100, 1950, 1950}, BeamMath.share(4000, new int[] {100, 9000, 9000}));
        assertArrayEquals(new int[] {1950, 0, 100, 1950}, BeamMath.share(4000, new int[] {9000, 0, 100, 9000}));
        assertArrayEquals(new int[] {0, 4000}, BeamMath.share(4000, new int[] {-5, 9000}));
    }

    @Test
    void noMoreIsGivenThanThereIsOrThanFits() {
        assertArrayEquals(new int[] {10, 20}, BeamMath.share(4000, new int[] {10, 20}));
        assertArrayEquals(new int[] {0, 0}, BeamMath.share(0, new int[] {10, 20}));
        java.util.Random random = new java.util.Random(5);
        for (int round = 0; round < 500; round++) {
            int[] room = new int[1 + random.nextInt(8)];
            long all = 0;
            for (int i = 0; i < room.length; i++) {
                room[i] = random.nextInt(4) == 0 ? 0 : random.nextInt(5000);
                all += room[i];
            }
            int amount = random.nextInt(16_001);
            int[] share = BeamMath.share(amount, room);
            assertEquals(Math.min(amount, all), BeamMath.sum(share), "round " + round);
            int most = 0;
            for (int i = 0; i < room.length; i++) {
                assertTrue(share[i] >= 0 && share[i] <= room[i]);
                most = Math.max(most, share[i]);
            }
            // Nobody with room left got less than another, but for the odd one that does not divide.
            for (int i = 0; i < room.length; i++) {
                assertTrue(share[i] == room[i] || share[i] >= most - 1, "round " + round);
            }
        }
    }

    @Test
    void anOddAmountLosesNothing() {
        assertEquals(10, BeamMath.sum(BeamMath.share(10, new int[] {100, 100, 100})));
        assertEquals(1, BeamMath.sum(BeamMath.share(1, new int[] {100, 100, 100})));
    }

    @Test
    void theProjectsNeedWhatTheRecipeTakes() {
        // Resonance Crystal and Gold Plating come with the Advanced Assembler; the project itself opens Obsidian Plating and the Lift Coil.
        assertEquals(java.util.List.of(com.wrights.research.ResearchNode.ADVANCED_ASSEMBLER), com.wrights.research.ResearchNode.BEAM_LINKS.needs());
        assertEquals(java.util.List.of(com.wrights.research.ResearchNode.BEAM_LINKS), com.wrights.research.ResearchNode.BEAM_LINKS_2.needs());
    }

    @Test
    void theRateIsWhatWentThroughInASecond() {
        assertEquals(4000, BeamMath.perTick(80_000));
        assertEquals(0, BeamMath.perTick(0));
        assertEquals(1, BeamMath.perTick(10));
    }
}
