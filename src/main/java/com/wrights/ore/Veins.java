package com.wrights.ore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Ore blocks of one chunk sorted into veins. A block is one number: x, z * 16 and its height over the bottom * 256. */
final class Veins {
    private Veins() {
    }

    static int cell(int x, int y, int z) {
        return x | z << 4 | y << 8;
    }

    /** Blocks that touch, corners included, are one vein. They come in the order of their first blocks. */
    static List<int[]> of(int[] cells) {
        BitSet left = new BitSet();
        for (int cell : cells) {
            left.set(cell);
        }
        List<int[]> veins = new ArrayList<>();
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int start : cells) {
            if (!left.get(start)) {
                continue;
            }
            left.clear(start);
            open.add(start);
            var vein = java.util.stream.IntStream.builder();
            while (!open.isEmpty()) {
                int at = open.poll();
                vein.add(at);
                int x = at & 15;
                int z = at >> 4 & 15;
                int y = at >> 8;
                for (int ny = Math.max(0, y - 1); ny <= y + 1; ny++) {
                    for (int nz = Math.max(0, z - 1); nz <= Math.min(15, z + 1); nz++) {
                        for (int nx = Math.max(0, x - 1); nx <= Math.min(15, x + 1); nx++) {
                            int next = cell(nx, ny, nz);
                            if (left.get(next)) {
                                left.clear(next);
                                open.add(next);
                            }
                        }
                    }
                }
            }
            veins.add(vein.build().toArray());
        }
        return veins;
    }
}
