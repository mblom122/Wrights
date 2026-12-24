package com.wrights.client;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.wrights.blueprint.ShapeMaterials.FillMode;

import static org.junit.jupiter.api.Assertions.*;

class BlockNeedTest {
    private static BlockNeed<String> need(FillMode mode, long blocks, Object... itemsAndWeights) {
        List<BlockNeed.Part<String>> parts = new java.util.ArrayList<>();
        for (int i = 0; i < itemsAndWeights.length; i += 2) {
            parts.add(new BlockNeed.Part<>((String) itemsAndWeights[i], (Integer) itemsAndWeights[i + 1]));
        }
        return BlockNeed.of(parts, mode, blocks);
    }

    private static long missing(BlockNeed<String> need, Map<String, Long> have) {
        return need.missing(item -> have.getOrDefault(item, 0L)).blocks();
    }

    @Test
    void aMixIsSplitByItsWeightsAndAddsUp() {
        var need = need(FillMode.RANDOM, 10, "stone", 2, "dirt", 1);
        assertEquals(10, need.counts().values().stream().mapToLong(Long::longValue).sum());
        assertEquals(7, need.counts().get("stone"));
        assertEquals(3, need.counts().get("dirt"));
    }

    @Test
    void inOrderEveryBlockIsUsedAsMuch() {
        var need = need(FillMode.ORDER, 9, "stone", 5, "dirt", 1, "sand", 1);
        assertEquals(Map.of("stone", 3L, "dirt", 3L, "sand", 3L), need.counts());
    }

    @Test
    void whatIsMissingIsCountedForEachBlock() {
        var need = need(FillMode.RANDOM, 10, "stone", 1, "dirt", 1);
        assertEquals(4, missing(need, Map.of("stone", 100L, "dirt", 1L)));
        assertEquals("dirt", need.missing(item -> item.equals("stone") ? 100L : 1L).only());
        assertNull(need.missing(item -> 1L).only(), "two kinds are missing");
        assertEquals(0, missing(need, Map.of("stone", 5L, "dirt", 5L)));
    }

    @Test
    void firstBlockFirstTakesTheNextWhenItRunsOut() {
        var need = need(FillMode.PRIORITY, 10, "stone", 1, "dirt", 1);
        assertEquals(0, missing(need, Map.of("stone", 4L, "dirt", 6L)));
        assertEquals(3, missing(need, Map.of("stone", 4L, "dirt", 3L)));
        assertEquals("stone", need.missing(item -> 0L).only());
    }

    @Test
    void noBlocksChosenNeedsNothing() {
        assertEquals(0, missing(need(FillMode.RANDOM, 10), Map.of()));
    }

    @Test
    void theTimeGrowsWithTheBlocksAndShrinksWithTheCrew() {
        assertEquals(-1, BlockNeed.seconds(100, 0, 1));
        assertEquals(-1, BlockNeed.seconds(-1, 3, 1));
        assertTrue(BlockNeed.seconds(4000, 1, 1) > BlockNeed.seconds(4000, 4, 1));
        assertTrue(BlockNeed.seconds(4000, 1, 1) > BlockNeed.seconds(400, 1, 1));
        assertTrue(BlockNeed.seconds(1, 5, 19) >= 1);
    }
}
