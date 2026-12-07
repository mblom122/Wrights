package com.wrights.blueprint;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Mining boxes are plain arithmetic, so they run without Minecraft on the classpath. */
class MineBoxesTest {
    @Test
    void quarryOnTheGroundDigsDownFromTheAimedBlock() {
        // Aimed at the top of (10, 64, 10), facing north: width runs east, height runs north, depth runs down.
        int[] box = MineBoxes.quarry(10, 64, 10, 0, -1, 0, 1, 0, 0, 0, 0, -1, 5, 3, 4);
        assertArrayEquals(new int[] {8, 61, 9, 12, 64, 11}, box);
        assertEquals(5 * 3 * 4, MineBoxes.volume(box));
    }

    @Test
    void quarryOnAWallDigsIntoIt() {
        // Aimed at the south face of (0, 70, 0): depth runs north, width runs along X, height runs up.
        int[] box = MineBoxes.quarry(0, 70, 0, 0, 0, -1, -1, 0, 0, 0, 1, 0, 3, 3, 6);
        assertArrayEquals(new int[] {-1, 69, -5, 1, 71, 0}, box);
    }

    @Test
    void evenQuarrySidesPutTheExtraBlockOnThePositiveStep() {
        int[] box = MineBoxes.quarry(0, 0, 0, 0, -1, 0, 1, 0, 0, 0, 0, 1, 4, 2, 1);
        assertArrayEquals(new int[] {-1, 0, 0, 2, 0, 1}, box);
    }

    @Test
    void quarryOfOneIsTheAimedBlock() {
        int[] box = MineBoxes.quarry(3, 4, 5, 1, 0, 0, 0, 0, 1, 0, 1, 0, 1, 1, 1);
        assertArrayEquals(new int[] {3, 4, 5, 3, 4, 5}, box);
    }

    @Test
    void quarrySizesBelowOneAreTreatedAsOne() {
        int[] box = MineBoxes.quarry(3, 4, 5, 1, 0, 0, 0, 0, 1, 0, 1, 0, 0, -2, 0);
        assertEquals(1, MineBoxes.volume(box));
    }

    @Test
    void digStartsOneBlockAheadAndKeepsTheFeetLevel() {
        // Facing east from (0, 64, 0).
        int[] box = MineBoxes.dig(0, 64, 0, 1, 0, 3, 3, 4);
        assertArrayEquals(new int[] {1, 64, -1, 4, 66, 1}, box);
    }

    @Test
    void digFacingNorthRunsTowardNegativeZ() {
        int[] box = MineBoxes.dig(5, 10, 5, 0, -1, 1, 2, 3);
        assertArrayEquals(new int[] {5, 10, 2, 5, 11, 4}, box);
    }

    @Test
    void digNeverIncludesTheBlockThePlayerStandsIn() {
        int[][] facings = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] facing : facings) {
            int[] box = MineBoxes.dig(0, 0, 0, facing[0], facing[1], 9, 9, 12);
            boolean holdsFeet = box[0] <= 0 && box[3] >= 0 && box[2] <= 0 && box[5] >= 0;
            assertFalse(holdsFeet, "facing " + facing[0] + "," + facing[1]);
            assertEquals(9L * 9L * 12L, MineBoxes.volume(box));
        }
    }

    @Test
    void spanSortsEitherCornerOrder() {
        assertArrayEquals(new int[] {1, 2, 3, 4, 5, 6}, MineBoxes.span(4, 2, 6, 1, 5, 3));
    }

    @Test
    void fitsChecksEachSideAndTheVolume() {
        int[] cube = MineBoxes.span(0, 0, 0, 31, 31, 31);
        assertTrue(MineBoxes.fits(cube, 64, 32_768));
        assertFalse(MineBoxes.fits(cube, 64, 32_767));
        int[] longTunnel = MineBoxes.span(0, 0, 0, 64, 0, 0);
        assertFalse(MineBoxes.fits(longTunnel, 64, 32_768));
        assertTrue(MineBoxes.fits(MineBoxes.span(0, 0, 0, 63, 0, 0), 64, 32_768));
    }

    @Test
    void volumeDoesNotOverflowOnHugeBoxes() {
        int[] huge = MineBoxes.span(-30_000_000, -64, -30_000_000, 30_000_000, 320, 30_000_000);
        assertTrue(MineBoxes.volume(huge) > Integer.MAX_VALUE);
        assertFalse(MineBoxes.fits(huge, 64, 32_768));
    }

    @Test
    void distanceIsZeroInsideAndMeasuredToTheNearestBlockCentreOutside() {
        int[] box = MineBoxes.span(0, 0, 0, 3, 3, 3);
        assertEquals(0.0D, MineBoxes.distanceSqr(box, 2.0D, 2.0D, 2.0D), 1.0e-9D);
        // 4 blocks past the centre of the last block on X.
        assertEquals(16.0D, MineBoxes.distanceSqr(box, 7.5D, 1.0D, 1.0D), 1.0e-9D);
        assertEquals(9.0D + 16.0D, MineBoxes.distanceSqr(box, -2.5D, 7.5D, 2.0D), 1.0e-9D);
    }
}
