package com.wrights.job;

import java.util.BitSet;
import java.util.Random;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShapeProgressTest {
    @Test
    void sequentialScanOnlyNeedsTheCursorUntilACrewLeavesHoles() {
        var progress = new BuildJob.ShapeProgress(512 * 512 * 512);
        for (int i = 0; i < 1000; i++) {
            assertTrue(progress.resolve(i));
        }
        assertEquals(0, progress.save().length);
        progress = BuildJob.ShapeProgress.load(512 * 512 * 512, 1000, progress.save());
        assertTrue(progress.resolve(1002));
        assertTrue(progress.resolve(1001));
        assertFalse(progress.resolve(999));
        assertFalse(progress.resolved(1000));
        assertEquals(1002, progress.count());
    }

    @Test
    void crewRescansAndReloadsCountEveryCellExactlyOnce() {
        int total = 201;
        var progress = new BuildJob.ShapeProgress(total);
        var expected = new BitSet();
        var random = new Random(321);
        for (int i = 0; i < 400; i++) {
            int index = random.nextInt(total);
            assertEquals(!expected.get(index), progress.resolve(index));
            expected.set(index);
            if (i % 17 == 0) {
                progress = BuildJob.ShapeProgress.load(total, progress.count(), progress.save());
            }
            assertEquals(expected.cardinality(), progress.count());
        }
        for (int index = 0; index < total; index++) {
            assertEquals(expected.get(index), progress.resolved(index));
            assertEquals(!expected.get(index), progress.resolve(index));
        }
        assertEquals(total, progress.count());
    }

    @Test
    void badIndicesCannotCompleteUnfinishedWork() {
        var progress = BuildJob.ShapeProgress.load(3, 100, new long[] {0b1111101L});
        assertEquals(2, progress.count());
        assertFalse(progress.resolve(-1));
        assertFalse(progress.resolve(3));
        assertFalse(progress.resolve(2));
        assertTrue(progress.resolve(1));
        assertEquals(3, progress.count());
    }
}
