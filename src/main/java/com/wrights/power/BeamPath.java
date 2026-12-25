package com.wrights.power;

import java.util.ArrayList;
import java.util.List;

/**
 * The way a beam goes from one Beam Link to another: through the middle of every block on it, along the axes only, with square turns.
 * Two links in line get one straight beam. Others get a beam that goes half the way, steps over, and goes the rest: three blocks out,
 * one down and three out again. No game classes here, so it can be tested on its own.
 */
public final class BeamPath {
    private static final int[][] ORDERS = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};

    private BeamPath() {
    }

    /**
     * The places the beam starts, turns and ends, as whole blocks from the first link. The first is {0, 0, 0} and the last {@code way}.
     * Where it can, the beam neither leaves nor reaches a link through the block that link sits on.
     *
     * @param way  how far the second link is from the first, as x, y and z
     * @param from the way the first link faces, away from the block it sits on, as x, y and z
     * @param to   the same for the second link
     */
    public static List<int[]> corners(int[] way, int[] from, int[] to) {
        List<int[]> best = List.of();
        int least = Integer.MAX_VALUE;
        int main = longest(way);
        // Half the longest way at each end, and all the rest between. A longest way of one block cannot be halved.
        if (Math.abs(way[main]) > 1) {
            int half = way[main] / 2;
            for (int[] order : ORDERS) {
                if (order[0] != main) {
                    continue;
                }
                List<int[]> path = new ArrayList<>();
                int[] at = start(path);
                go(path, at, main, half);
                go(path, at, order[1], way[order[1]]);
                go(path, at, order[2], way[order[2]]);
                go(path, at, main, way[main] - half);
                int bad = through(path, from, to);
                if (bad < least) {
                    least = bad;
                    best = path;
                }
            }
        }
        // With one turn for each axis, when the way above goes through the block under a link.
        for (int[] order : ORDERS) {
            List<int[]> path = new ArrayList<>();
            int[] at = start(path);
            for (int axis : order) {
                go(path, at, axis, way[axis]);
            }
            int bad = through(path, from, to);
            if (bad < least) {
                least = bad;
                best = path;
            }
        }
        return best;
    }

    private static int longest(int[] way) {
        int main = 0;
        for (int axis = 1; axis < 3; axis++) {
            if (Math.abs(way[axis]) > Math.abs(way[main])) {
                main = axis;
            }
        }
        return main;
    }

    private static int[] start(List<int[]> path) {
        path.add(new int[3]);
        return new int[3];
    }

    /** Goes on along one axis. Two legs the same way become one. */
    private static void go(List<int[]> path, int[] at, int axis, int blocks) {
        if (blocks == 0) {
            return;
        }
        int size = path.size();
        if (size > 1 && path.get(size - 1)[axis] != path.get(size - 2)[axis]) {
            path.remove(size - 1);
        }
        at[axis] += blocks;
        path.add(at.clone());
    }

    /** How many of its two ends go through the block the link there sits on. */
    private static int through(List<int[]> path, int[] from, int[] to) {
        int size = path.size();
        if (size < 2) {
            return 0;
        }
        int bad = 0;
        if (along(path.get(0), path.get(1), from) < 0) {
            bad++;
        }
        if (along(path.get(size - 2), path.get(size - 1), to) > 0) {
            bad++;
        }
        return bad;
    }

    private static int along(int[] a, int[] b, int[] facing) {
        return (b[0] - a[0]) * facing[0] + (b[1] - a[1]) * facing[1] + (b[2] - a[2]) * facing[2];
    }
}
