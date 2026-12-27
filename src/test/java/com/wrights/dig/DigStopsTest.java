package com.wrights.dig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.drone.WrightTier;

class DigStopsTest {
    private static final int[] STONE = {12, 8, 6, 5, 0};

    /** Digs a box of stone from a corner, one wright alone, and returns its stops. */
    private static List<int[]> dig(int sx, int sy, int sz, int tier, boolean keep) {
        boolean[][][] open = new boolean[sx][sy][sz];
        int left = sx * sy * sz;
        for (var plane : open) {
            for (var row : plane) {
                java.util.Arrays.fill(row, true);
            }
        }
        int reach = WrightTier.operationReachSqr(tier);
        int ticks = keep ? STONE[tier - 1] : 0;
        List<int[]> stops = new ArrayList<>();
        int[] at = null;
        while (left > 0) {
            int[] sent = nearest(open, at);
            var field = new DigStops.Field();
            for (int x = -DigStops.EDGE; x <= DigStops.EDGE; x++) {
                for (int y = -DigStops.EDGE; y <= DigStops.EDGE; y++) {
                    for (int z = -DigStops.EDGE; z <= DigStops.EDGE; z++) {
                        if (isOpen(open, sent[0] + x, sent[1] + y, sent[2] + z)) {
                            field.open(x, y, z, ticks, true);
                        }
                    }
                }
            }
            int[] from = at;
            var step = DigStops.best(field, reach, WrightTier.actionsPerTick(tier), to -> {
                int x = sent[0] + to.x();
                int y = sent[1] + to.y();
                int z = sent[2] + to.z();
                if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) {
                    return -1;
                }
                return from == null ? 0 : Math.sqrt(far(from, x, y, z));
            }, far -> Math.ceil(far / WrightTier.flyClose(tier)));
            at = new int[] {sent[0] + step.x(), sent[1] + step.y(), sent[2] + step.z()};
            stops.add(at);
            int before = left;
            for (int x = 0; x < sx; x++) {
                for (int y = 0; y < sy; y++) {
                    for (int z = 0; z < sz; z++) {
                        if (open[x][y][z] && far(at, x, y, z) <= reach) {
                            open[x][y][z] = false;
                            left--;
                        }
                    }
                }
            }
            assertTrue(left < before, "A stop took nothing");
        }
        return stops;
    }

    private static boolean isOpen(boolean[][][] open, int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < open.length && y < open[0].length && z < open[0][0].length && open[x][y][z];
    }

    private static int[] nearest(boolean[][][] open, int[] at) {
        int[] best = null;
        for (int y = open[0].length - 1; y >= 0; y--) {
            for (int x = 0; x < open.length; x++) {
                for (int z = 0; z < open[0][0].length; z++) {
                    if (open[x][y][z] && (best == null || at != null && far(at, x, y, z) < far(at, best[0], best[1], best[2]))) {
                        best = new int[] {x, y, z};
                    }
                }
            }
        }
        return best;
    }

    private static int far(int[] from, int x, int y, int z) {
        return (from[0] - x) * (from[0] - x) + (from[1] - y) * (from[1] - y) + (from[2] - z) * (from[2] - z);
    }

    private static int most(int sx, int sy, int sz, int scout, int others) {
        int worst = 0;
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            for (boolean keep : new boolean[] {true, false}) {
                int stops = dig(sx, sy, sz, tier, keep).size();
                assertTrue(stops <= (tier == WrightTier.SCOUT ? scout : others), sx + "x" + sy + "x" + sz + " took tier " + tier + " " + stops + " stops");
                worst = Math.max(worst, stops);
            }
        }
        return worst;
    }

    /** Going to the nearest block instead took 25 stops with a Scout and 13 with the others. */
    @Test
    void everyTierUsesItsReachOnAFlatQuarry() {
        most(5, 2, 5, 14, 10);
    }

    @Test
    void biggerHolesTooForEveryTier() {
        most(3, 3, 3, 9, 4);
        most(5, 5, 5, 38, 21);
        most(9, 9, 9, 200, 100);
    }

    /** From one stop an Apex reaches the whole 3 x 3 x 3 around it. */
    @Test
    void anApexTakesACubeOfThreeInOneStop() {
        for (boolean keep : new boolean[] {true, false}) {
            assertEquals(1, dig(3, 3, 3, WrightTier.APEX, keep).size());
            assertEquals(8, dig(6, 6, 6, WrightTier.APEX, keep).size());
        }
        assertEquals(27, WrightTier.operationReachCells(WrightTier.APEX));
    }

    @Test
    void oneBlockIsOneStopOnTheBlock() {
        for (int tier = WrightTier.BASIC; tier <= WrightTier.APEX; tier++) {
            var field = new DigStops.Field();
            field.open(0, 0, 0, 5, true);
            var step = DigStops.best(field, WrightTier.operationReachSqr(tier), WrightTier.actionsPerTick(tier), to -> Math.abs(to.x()) + Math.abs(to.y()) + Math.abs(to.z()), far -> far);
            assertEquals(new DigStops.Step(0, 0, 0), step);
        }
    }

    /** A full reach on the far side does not draw it away from the smaller piece beside it, however fast it flies. */
    @Test
    void theNearerPieceIsTakenFirst() {
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            var field = new DigStops.Field();
            field.open(0, 0, 0, 0, true);
            field.open(1, 0, 0, 0, true);
            field.open(0, 0, 1, 0, true);
            for (int x = 2; x <= 4; x++) {
                field.open(x, 0, 3, 0, true);
                field.open(x, 0, 4, 0, true);
            }
            int speed = tier;
            var step = DigStops.best(field, WrightTier.operationReachSqr(tier), WrightTier.actionsPerTick(tier),
                    to -> Math.sqrt((to.x() + 1) * (to.x() + 1) + to.y() * to.y() + (to.z() + 1) * (to.z() + 1)), far -> Math.ceil(far / WrightTier.flyClose(speed)));
            assertTrue(Math.abs(step.x()) <= 1 && Math.abs(step.z()) <= 1, "Tier " + tier + " went to " + step);
        }
    }

    @Test
    void aStopThatOnlyTakesFromOthersIsNotForIt() {
        var field = new DigStops.Field();
        field.open(0, 0, 0, 5, false);
        assertEquals(null, DigStops.best(field, 2, 7, to -> 0, far -> far));
    }
}
