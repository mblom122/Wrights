package com.wrights.blueprint;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sorts scanned ore blocks into veins and works out a short way to walk between them.
 * Plain integer maths with no game classes, so it can be tested on its own.
 */
public final class OreVeins {
    private OreVeins() {
    }

    /** One tunnel to dig: from a spot the player can already reach to the nearest block of a vein. */
    public record Link(int vein, int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
    }

    /**
     * Groups blocks that touch, corners included, into veins. Each cell is {x, y, z}.
     * Veins come back in the order their first block appears in {@code cells}.
     */
    public static List<int[][]> group(int[][] cells) {
        List<int[][]> veins = new ArrayList<>();
        if (cells == null || cells.length == 0) {
            return veins;
        }
        Map<Long, Integer> index = new HashMap<>(cells.length * 2);
        for (int i = 0; i < cells.length; i++) {
            index.putIfAbsent(key(cells[i][0], cells[i][1], cells[i][2]), i);
        }
        boolean[] seen = new boolean[cells.length];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int start = 0; start < cells.length; start++) {
            if (seen[start] || index.get(key(cells[start][0], cells[start][1], cells[start][2])) != start) {
                continue;
            }
            List<int[]> vein = new ArrayList<>();
            seen[start] = true;
            open.add(start);
            while (!open.isEmpty()) {
                int[] at = cells[open.poll()];
                vein.add(at);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) {
                                continue;
                            }
                            Integer next = index.get(key(at[0] + dx, at[1] + dy, at[2] + dz));
                            if (next != null && !seen[next]) {
                                seen[next] = true;
                                open.add(next);
                            }
                        }
                    }
                }
            }
            veins.add(vein.toArray(new int[0][]));
        }
        return veins;
    }

    /**
     * The order to tunnel in. Starts at the player and always digs next to the vein that is
     * closest to somewhere already reached, so veins share tunnels instead of each getting its own.
     */
    public static List<Link> links(int startX, int startY, int startZ, List<int[][]> veins) {
        List<Link> links = new ArrayList<>();
        if (veins == null || veins.isEmpty()) {
            return links;
        }
        int count = veins.size();
        boolean[] done = new boolean[count];
        int[] bestSteps = new int[count];
        int[][] bestFrom = new int[count][];
        int[][] bestTo = new int[count][];
        java.util.Arrays.fill(bestSteps, Integer.MAX_VALUE);
        int[] reached = { startX, startY, startZ };
        for (int round = 0; round < count; round++) {
            int pick = -1;
            for (int vein = 0; vein < count; vein++) {
                if (done[vein]) {
                    continue;
                }
                for (int[] cell : veins.get(vein)) {
                    int steps = walk(reached[0], reached[1], reached[2], cell[0], cell[1], cell[2]);
                    if (steps < bestSteps[vein]) {
                        bestSteps[vein] = steps;
                        bestFrom[vein] = reached;
                        bestTo[vein] = cell;
                    }
                }
                if (pick < 0 || bestSteps[vein] < bestSteps[pick]) {
                    pick = vein;
                }
            }
            if (pick < 0 || bestTo[pick] == null) {
                break;
            }
            done[pick] = true;
            int[] from = bestFrom[pick];
            int[] to = bestTo[pick];
            links.add(new Link(pick, from[0], from[1], from[2], to[0], to[1], to[2]));
            reached = to;
        }
        return links;
    }

    /** Steps a walkable tunnel needs between two spots: one block sideways per step, one block up or down at most. */
    public static int walk(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
        return Math.max(Math.abs(toX - fromX) + Math.abs(toZ - fromZ), Math.abs(toY - fromY));
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFFL);
    }
}
