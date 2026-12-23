package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.wrights.blueprint.Shapes;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GhostBatchTest {
    @Test
    void nearbyPreviewAndActiveJobsShareOneBudgetAndRange() {
        GhostBatch batch = new GhostBatch();
        batch.begin(3, 25);
        offer(batch, 25);
        offer(batch, 26);
        assertEquals(List.of(25), ids(batch));
        offer(batch, 14);
        offer(batch, 5);
        offer(batch, 2);
        offer(batch, 10);
        offer(batch, 20);
        assertEquals(List.of(2, 5, 10), ids(batch));
    }

    @Test
    void zeroAndSmallerBudgetsDiscardPreviousFrames() {
        GhostBatch batch = new GhostBatch();
        batch.begin(5, 100);
        offer(batch, 1);
        batch.begin(0, 100);
        assertFalse(batch.accepts(0));
        offer(batch, 0);
        assertTrue(batch.isEmpty());
        batch.begin(1, 100);
        offer(batch, 20);
        offer(batch, 3);
        offer(batch, 7);
        assertEquals(List.of(3), ids(batch));
    }

    @Test
    void growingAndReplacingTheHeapKeepsTheClosestCellsIncludingTies() {
        GhostBatch batch = new GhostBatch();
        List<Integer> distances = new Random(314).ints(8192, 0, 500).boxed().toList();
        for (int budget : new int[] {1, 7, 256, 513, 4096, 8192}) {
            batch.begin(budget, 400);
            distances.forEach(distance -> offer(batch, distance));
            assertEquals(distances.stream().filter(d -> d <= 400).sorted().limit(budget).toList(), ids(batch));
        }
    }

    @Test
    void orderedShapeMaterialsUseTheJobBoxEvenWhenHolesAreSkipped() {
        BlockPos origin = new BlockPos(-25, -31, 840);
        Shapes.Bounds box = new Shapes.Bounds(origin, origin.offset(4, 2, 3));
        assertEquals(0, SelectionRenderer.shapeIndex(box, origin));
        assertEquals(4, SelectionRenderer.shapeIndex(box, origin.offset(4, 0, 0)));
        assertEquals(5, SelectionRenderer.shapeIndex(box, origin.above()));
        assertEquals(15, SelectionRenderer.shapeIndex(box, origin.south()));
        assertEquals(59, SelectionRenderer.shapeIndex(box, box.max()));
    }

    private static void offer(GhostBatch batch, int distance) {
        batch.offer(distance, distance - 1000, distance + 2000, -distance, distance);
    }

    private static List<Integer> ids(GhostBatch batch) {
        List<Integer> values = new ArrayList<>();
        batch.forEach((x, y, z, id) -> {
            assertEquals(id - 1000, x);
            assertEquals(id + 2000, y);
            assertEquals(-id, z);
            values.add(id);
        });
        return values.stream().sorted().toList();
    }
}
