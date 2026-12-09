package com.wrights.blueprint;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Vein grouping and tunnel order are plain arithmetic, so they run without Minecraft on the classpath. */
class OreVeinsTest {
    @Test
    void blocksThatTouchAreOneVein() {
        int[][] cells = { { 0, 0, 0 }, { 1, 0, 0 }, { 1, 1, 0 } };
        List<int[][]> veins = OreVeins.group(cells);
        assertEquals(1, veins.size());
        assertEquals(3, veins.get(0).length);
    }

    @Test
    void blocksThatOnlyShareACornerAreStillOneVein() {
        List<int[][]> veins = OreVeins.group(new int[][] { { 0, 0, 0 }, { 1, 1, 1 } });
        assertEquals(1, veins.size());
    }

    @Test
    void aGapOfOneBlockMakesTwoVeins() {
        List<int[][]> veins = OreVeins.group(new int[][] { { 0, 0, 0 }, { 2, 0, 0 } });
        assertEquals(2, veins.size());
    }

    @Test
    void veinsKeepTheOrderTheirFirstBlockCameIn() {
        // The far vein is listed first, with one of the near vein's blocks between its own.
        int[][] cells = { { 20, 0, 0 }, { 0, 0, 0 }, { 21, 0, 0 }, { 0, 1, 0 } };
        List<int[][]> veins = OreVeins.group(cells);
        assertEquals(2, veins.size());
        assertArrayEquals(new int[] { 20, 0, 0 }, veins.get(0)[0]);
        assertEquals(2, veins.get(0).length);
        assertArrayEquals(new int[] { 0, 0, 0 }, veins.get(1)[0]);
        assertEquals(2, veins.get(1).length);
    }

    @Test
    void aBlockListedTwiceCountsOnce() {
        List<int[][]> veins = OreVeins.group(new int[][] { { 5, 5, 5 }, { 5, 5, 5 }, { 5, 6, 5 } });
        assertEquals(1, veins.size());
        assertEquals(2, veins.get(0).length);
    }

    @Test
    void negativeCoordinatesDoNotCollide() {
        List<int[][]> veins = OreVeins.group(new int[][] { { -1, -60, -1 }, { 1, -60, 1 }, { -300, 12, 4000 } });
        assertEquals(3, veins.size());
    }

    @Test
    void noBlocksGiveNoVeins() {
        assertTrue(OreVeins.group(new int[0][]).isEmpty());
        assertTrue(OreVeins.group(null).isEmpty());
        assertTrue(OreVeins.links(0, 0, 0, List.of()).isEmpty());
    }

    @Test
    void theNearestVeinIsTunnelledFirst() {
        List<int[][]> veins = List.of(
                new int[][] { { 10, 0, 0 } },
                new int[][] { { -3, 0, 0 } });
        List<OreVeins.Link> links = OreVeins.links(0, 0, 0, veins);
        assertEquals(2, links.size());
        assertEquals(1, links.get(0).vein());
        assertEquals(0, links.get(1).vein());
    }

    @Test
    void aVeinBehindAnotherIsReachedFromIt() {
        List<int[][]> veins = List.of(
                new int[][] { { 10, 0, 0 } },
                new int[][] { { 13, 0, 0 } });
        List<OreVeins.Link> links = OreVeins.links(0, 0, 0, veins);
        OreVeins.Link second = links.get(1);
        assertEquals(1, second.vein());
        // The second tunnel starts where the first one ended, not back at the player.
        assertArrayEquals(new int[] { 10, 0, 0 }, new int[] { second.fromX(), second.fromY(), second.fromZ() });
        assertArrayEquals(new int[] { 13, 0, 0 }, new int[] { second.toX(), second.toY(), second.toZ() });
    }

    @Test
    void aTunnelEndsAtTheClosestBlockOfTheVein() {
        // Spelled out: with one argument, List.of would take the array as its list of elements.
        List<int[][]> veins = List.<int[][]>of(new int[][] { { 9, 0, 0 }, { 8, 0, 0 }, { 7, 0, 0 } });
        OreVeins.Link link = OreVeins.links(0, 0, 0, veins).get(0);
        assertEquals(7, link.toX());
    }

    @Test
    void everyVeinGetsExactlyOneTunnel() {
        List<int[][]> veins = List.of(
                new int[][] { { 4, 0, 0 } },
                new int[][] { { 0, 9, 0 } },
                new int[][] { { -6, -2, 3 } },
                new int[][] { { 20, 5, -20 } });
        List<OreVeins.Link> links = OreVeins.links(0, 0, 0, veins);
        boolean[] seen = new boolean[veins.size()];
        for (OreVeins.Link link : links) {
            assertTrue(!seen[link.vein()]);
            seen[link.vein()] = true;
        }
        assertEquals(veins.size(), links.size());
    }

    @Test
    void walkingCountsSidewaysStepsOrTheClimbWhicheverIsMore() {
        assertEquals(7, OreVeins.walk(0, 0, 0, 3, 2, -4));
        assertEquals(10, OreVeins.walk(0, 0, 0, 1, -10, 0));
        assertEquals(0, OreVeins.walk(5, 5, 5, 5, 5, 5));
    }
}
