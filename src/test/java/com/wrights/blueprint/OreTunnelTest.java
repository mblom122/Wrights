package com.wrights.blueprint;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Tunnel routes are plain arithmetic, so they run without Minecraft on the classpath. */
class OreTunnelTest {
    private static final int FAR = 10_000;

    @Test
    void aLevelTunnelIsAStraightLineTwoBlocksHigh() {
        List<int[]> steps = OreTunnel.steps(0, 64, 0, 5, 64, 0, FAR);
        assertEquals(6, steps.size());
        for (int i = 0; i < steps.size(); i++) {
            assertArrayEquals(new int[] { i, 64, 0 }, steps.get(i));
        }
        List<int[]> cells = OreTunnel.cells(steps);
        assertEquals(12, cells.size());
        Set<Long> cleared = keys(cells);
        for (int x = 0; x <= 5; x++) {
            assertTrue(cleared.contains(OreVeins.key(x, 64, 0)));
            assertTrue(cleared.contains(OreVeins.key(x, 65, 0)));
        }
    }

    @Test
    void everyTunnelCanBeWalkedAndEndsOnItsTarget() {
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                for (int dy = -13; dy <= 13; dy++) {
                    String where = dx + ", " + dy + ", " + dz;
                    List<int[]> steps = OreTunnel.steps(100, 40, -200, 100 + dx, 40 + dy, -200 + dz, FAR);
                    assertArrayEquals(new int[] { 100, 40, -200 }, steps.get(0), where);
                    assertArrayEquals(new int[] { 100 + dx, 40 + dy, -200 + dz }, steps.get(steps.size() - 1), where);
                    Set<Long> cleared = keys(OreTunnel.cells(steps));
                    for (int i = 0; i < steps.size(); i++) {
                        int[] at = steps.get(i);
                        // Feet and head are clear on every step.
                        assertTrue(cleared.contains(OreVeins.key(at[0], at[1], at[2])), where);
                        assertTrue(cleared.contains(OreVeins.key(at[0], at[1] + 1, at[2])), where);
                        if (i == 0) {
                            continue;
                        }
                        int[] from = steps.get(i - 1);
                        // One block sideways, never diagonal, and no more than one block up or down.
                        assertEquals(1, Math.abs(at[0] - from[0]) + Math.abs(at[2] - from[2]), where);
                        assertTrue(Math.abs(at[1] - from[1]) <= 1, where);
                        // Stepping up or down needs the head room of the higher of the two floors on both sides.
                        int top = Math.max(at[1], from[1]) + 1;
                        assertTrue(cleared.contains(OreVeins.key(at[0], top, at[2])), where);
                        assertTrue(cleared.contains(OreVeins.key(from[0], top, from[2])), where);
                    }
                }
            }
        }
    }

    @Test
    void aTargetStraightBelowGetsASpiralStairInATwoByTwoShaft() {
        List<int[]> steps = OreTunnel.steps(0, 64, 0, 0, 44, 0, FAR);
        assertArrayEquals(new int[] { 0, 44, 0 }, steps.get(steps.size() - 1));
        for (int[] step : steps) {
            assertTrue(step[0] >= 0 && step[0] <= 1, "x " + step[0]);
            assertTrue(step[2] >= 0 && step[2] <= 1, "z " + step[2]);
        }
    }

    @Test
    void aGentleSlopeNeedsNoSpiral() {
        // 4 down over 10 across: the shortest walk is 10 steps.
        List<int[]> steps = OreTunnel.steps(0, 64, 0, 10, 60, 0, FAR);
        assertEquals(11, steps.size());
    }

    @Test
    void theTunnelIsNoLongerThanTheWalkingDistancePlusTheTurnBack() {
        for (int dy = -20; dy <= 20; dy++) {
            List<int[]> steps = OreTunnel.steps(0, 0, 0, 3, dy, -2, FAR);
            int walk = OreVeins.walk(0, 0, 0, 3, dy, -2);
            // The spiral can end on the corner farthest from the target, which costs two steps back.
            assertTrue(steps.size() - 1 <= walk + 4, dy + ": " + (steps.size() - 1) + " steps for a walk of " + walk);
        }
    }

    @Test
    void aFarTargetGivesATunnelThatStopsShort() {
        List<int[]> steps = OreTunnel.steps(0, 64, 0, 500, 64, 0, 40);
        assertEquals(40, steps.size());
        assertArrayEquals(new int[] { 39, 64, 0 }, steps.get(39));
        assertTrue(OreTunnel.steps(0, 64, 0, 500, 64, 0, 0).isEmpty());
    }

    @Test
    void theStartIsItsOwnTunnel() {
        List<int[]> steps = OreTunnel.steps(7, 7, 7, 7, 7, 7, FAR);
        assertEquals(1, steps.size());
        assertEquals(2, OreTunnel.cells(steps).size());
        assertTrue(OreTunnel.cells(null).isEmpty());
    }

    private static Set<Long> keys(List<int[]> cells) {
        Set<Long> keys = new HashSet<>();
        for (int[] cell : cells) {
            keys.add(OreVeins.key(cell[0], cell[1], cell[2]));
        }
        return keys;
    }
}
