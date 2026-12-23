package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import com.wrights.blueprint.Shapes;

/** Which blocks the quick settings hologram is made of. */
final class QuickEditPreview {
    /** Longest side of the hologram in blocks. Bigger shapes are shown smaller. */
    static final int CAP = 13;
    /** Fixed, so a random mix does not flicker. */
    static final long SEED = 0x57524947L;

    private QuickEditPreview() {
    }

    /** One side of a shape whose longest side is {@code longest}, in the hologram. */
    static int cap(int value, int longest) {
        return longest <= CAP ? value : Math.max(1, Math.round(value * (float) CAP / longest));
    }

    /** The blocks with at least one open side; the rest cannot be seen. */
    static List<BlockPos> outer(List<BlockPos> cells) {
        Set<BlockPos> filled = new HashSet<>(cells);
        List<BlockPos> shown = new ArrayList<>();
        for (BlockPos cell : cells) {
            for (Direction side : Direction.values()) {
                if (!filled.contains(cell.relative(side))) {
                    shown.add(cell);
                    break;
                }
            }
        }
        return shown;
    }

    /**
     * The number that decides the material of each shown block, as a real job counts it: by its place in the box
     * around the whole shape, or for paths ({@code listOrder}) by its place in the list.
     */
    static int[] planIndexes(List<BlockPos> cells, List<BlockPos> shown, boolean listOrder) {
        int[] indexes = new int[shown.size()];
        if (listOrder) {
            Map<BlockPos, Integer> order = new HashMap<>();
            for (BlockPos cell : cells) {
                order.putIfAbsent(cell, order.size());
            }
            for (int i = 0; i < indexes.length; i++) {
                indexes[i] = order.get(shown.get(i));
            }
            return indexes;
        }
        Shapes.Bounds box = new Shapes.Bounds(Shapes.origin(cells), Shapes.extent(cells));
        for (int i = 0; i < indexes.length; i++) {
            indexes[i] = SelectionRenderer.shapeIndex(box, shown.get(i));
        }
        return indexes;
    }
}
