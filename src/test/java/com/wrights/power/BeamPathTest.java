package com.wrights.power;

import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BeamPathTest {
    private static final int[] UP = {0, 1, 0};
    private static final int[] DOWN = {0, -1, 0};

    private static String path(int x, int y, int z, int[] from, int[] to) {
        return BeamPath.corners(new int[] {x, y, z}, from, to).stream()
            .map(at -> at[0] + "," + at[1] + "," + at[2]).collect(Collectors.joining(" "));
    }

    @Test
    void twoLinksInLineGetOneStraightBeam() {
        assertEquals("0,0,0 5,0,0", path(5, 0, 0, UP, UP));
        assertEquals("0,0,0 0,0,-1", path(0, 0, -1, UP, UP));
        assertEquals("0,0,0 0,9,0", path(0, 9, 0, UP, DOWN));
    }

    @Test
    void aBeamStepsOverHalfway() {
        // Three out, one down, three out.
        assertEquals("0,0,0 3,0,0 3,-1,0 6,-1,0", path(6, -1, 0, UP, UP));
        assertEquals("0,0,0 0,0,-3 1,0,-3 1,0,-7", path(1, 0, -7, UP, UP));
        assertEquals("0,0,0 4,0,0 4,2,0 4,2,3 8,2,3", path(8, 2, 3, UP, UP));
    }

    @Test
    void aBeamGoesRoundTheBlockUnderALink() {
        // Far down and a little out, between two links on floors: out first, then down on the other one.
        assertEquals("0,0,0 2,0,0 2,-10,0", path(2, -10, 0, UP, UP));
        assertEquals("0,0,0 0,10,0 2,10,0", path(2, 10, 0, UP, UP));
    }

    @Test
    void everyBeamGetsThereAlongTheAxesWithoutTurningBack() {
        int[][] faces = {{1, 0, 0}, {-1, 0, 0}, UP, DOWN, {0, 0, 1}, {0, 0, -1}};
        for (int x = -4; x <= 4; x++) {
            for (int y = -4; y <= 4; y++) {
                for (int z = -4; z <= 4; z++) {
                    for (int[] from : faces) {
                        for (int[] to : faces) {
                            check(new int[] {x, y, z}, from, to);
                        }
                    }
                }
            }
        }
    }

    private static void check(int[] way, int[] from, int[] to) {
        List<int[]> path = BeamPath.corners(way, from, to);
        assertArrayEquals(new int[3], path.get(0));
        assertArrayEquals(way, path.get(path.size() - 1));
        int length = 0;
        int before = -1;
        for (int i = 1; i < path.size(); i++) {
            int axis = -1;
            for (int a = 0; a < 3; a++) {
                int step = Math.abs(path.get(i)[a] - path.get(i - 1)[a]);
                if (step > 0) {
                    assertEquals(-1, axis, "one axis at a time");
                    axis = a;
                    length += step;
                }
            }
            assertTrue(axis >= 0 && axis != before, "each corner is a turn");
            before = axis;
        }
        assertEquals(Math.abs(way[0]) + Math.abs(way[1]) + Math.abs(way[2]), length);
    }
}
