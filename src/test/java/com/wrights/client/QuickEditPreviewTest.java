package com.wrights.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class QuickEditPreviewTest {
    private static List<BlockPos> box(int x, int y, int z) {
        List<BlockPos> cells = new ArrayList<>();
        for (int i = 0; i < x * y * z; i++) {
            cells.add(new BlockPos(5 + i % x, -2 + i / x % y, 9 + i / x / y));
        }
        return cells;
    }

    @Test
    void onlyBlocksWithAnOpenSideAreShown() {
        List<BlockPos> shown = QuickEditPreview.outer(box(5, 5, 5));
        assertEquals(125 - 27, shown.size());
        assertFalse(shown.contains(new BlockPos(7, 0, 11)));
        assertEquals(12, QuickEditPreview.outer(box(4, 3, 1)).size());
    }

    @Test
    void bigShapesShrinkAndKeepTheirProportions() {
        assertEquals(13, QuickEditPreview.cap(130, 130));
        assertEquals(6, QuickEditPreview.cap(60, 130));
        assertEquals(1, QuickEditPreview.cap(1, 512));
    }

    @Test
    void shapesWithinTheCapKeepTheirSize() {
        assertEquals(13, QuickEditPreview.cap(13, 13));
        assertEquals(3, QuickEditPreview.cap(3, 9));
    }

    @Test
    void aBlockIsPlannedByItsPlaceInTheWholeShape() {
        List<BlockPos> cells = box(5, 5, 5);
        List<BlockPos> shown = QuickEditPreview.outer(cells);
        int[] plan = QuickEditPreview.planIndexes(cells, shown, false);
        assertEquals(shown.size(), plan.length);
        for (int i = 0; i < plan.length; i++) {
            // box() lists its cells in the same order as a job counts them.
            assertEquals(cells.indexOf(shown.get(i)), plan[i]);
        }
    }

    @Test
    void theMixIsTheSameEveryTime() {
        List<BlockPos> cells = box(4, 4, 4);
        List<BlockPos> mixed = new ArrayList<>(cells);
        java.util.Collections.shuffle(mixed, new java.util.Random(3));
        List<BlockPos> shown = QuickEditPreview.outer(cells);
        int[] first = QuickEditPreview.planIndexes(cells, shown, false);
        assertTrue(first.length > 0);
        assertArrayEquals(first, QuickEditPreview.planIndexes(mixed, shown, false));
    }

    @Test
    void pathsArePlannedInListOrder() {
        List<BlockPos> path = List.of(new BlockPos(3, 0, 1), new BlockPos(2, 0, 1), new BlockPos(1, 0, 1));
        int[] plan = QuickEditPreview.planIndexes(path, QuickEditPreview.outer(path), true);
        assertEquals(new HashSet<>(List.of(0, 1, 2)), new HashSet<>(Arrays.stream(plan).boxed().toList()));
        assertEquals(0, plan[QuickEditPreview.outer(path).indexOf(new BlockPos(3, 0, 1))]);
    }
}
