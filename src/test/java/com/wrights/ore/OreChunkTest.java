package com.wrights.ore;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What is kept of the ores in one chunk. */
class OreChunkTest {
    private static int[] columns(int... at) {
        int[] cells = new int[at.length];
        for (int i = 0; i < at.length; i++) {
            cells[i] = at[i] + i * 2 * 256;
        }
        return cells;
    }

    private static int[] everywhere(int each) {
        return java.util.stream.IntStream.range(0, 256 * each).toArray();
    }

    @Test
    void itCountsEachKind() {
        var chunk = OreChunk.of(77, Map.of("iron", columns(0, 0, 255), "coal", columns(3)));
        assertEquals(77, chunk.time());
        assertEquals(Map.of("iron", 3, "coal", 1), chunk.counts());
        assertEquals(Set.of(new OreChunk.Dot(0, 0, "iron"), new OreChunk.Dot(15, 15, "iron"), new OreChunk.Dot(3, 0, "coal")), new HashSet<>(chunk.dots()));
    }

    @Test
    void blocksThatTouchAreOneVein() {
        int[] corner = {Veins.cell(0, 5, 0), Veins.cell(1, 6, 1), Veins.cell(2, 7, 2)};
        // The last block of a row and the first of the next are far apart, also when their numbers are not.
        int[] apart = {Veins.cell(15, 5, 0), Veins.cell(0, 5, 1), Veins.cell(15, 5, 15), Veins.cell(15, 6, 0)};
        var chunk = OreChunk.of(1, Map.of("iron", corner, "gold", apart));
        assertEquals(Map.of("iron", 1, "gold", 3), chunk.veins());
        assertEquals(Map.of("iron", 3, "gold", 2), chunk.rich());
        var seen = chunk.seen(kind -> false);
        assertEquals(Map.of("", 4), seen.veins());
        assertEquals(Map.of("", 3), seen.rich());
        assertEquals(Map.of("gold", 3), chunk.without("iron"::equals).veins());
    }

    @Test
    void aChunkWithoutOreIsAChunkToo() {
        var chunk = OreChunk.of(5, Map.of());
        assertTrue(chunk.counts().isEmpty() && chunk.dots().isEmpty());
    }

    @Test
    void aRareOreHasItsDotAmongALotOfCoal() {
        var chunk = OreChunk.of(1, Map.of("coal", everywhere(3), "copper", everywhere(1), "diamond", columns(100)));
        assertEquals(OreChunk.MOST_DOTS, chunk.dots().size());
        assertEquals(1, chunk.dots().stream().filter(dot -> dot.kind().equals("diamond")).count());
        assertTrue(chunk.dots().stream().filter(dot -> dot.kind().equals("copper")).count() > 10);
        assertEquals(chunk.dots().size(), chunk.dots().stream().map(dot -> dot.x() + dot.z() * 16).distinct().count(), "Two dots on one place");
        // Not all of them in one corner.
        assertTrue(chunk.dots().stream().anyMatch(dot -> dot.x() < 8 && dot.z() < 8) && chunk.dots().stream().anyMatch(dot -> dot.x() >= 8 && dot.z() >= 8));
    }

    @Test
    void theSameOresGiveTheSameDots() {
        Map<String, int[]> ores = new HashMap<>(Map.of("a", everywhere(1), "b", everywhere(1), "c", columns(1, 2, 3)));
        assertEquals(OreChunk.of(1, ores), OreChunk.of(1, new java.util.TreeMap<>(ores)));
    }

    /** What a player is shown: the ores without a name are one lump, and nothing tells how many kinds it is. */
    @Test
    void whatHasNoNameIsPutTogether() {
        var chunk = OreChunk.of(9, Map.of("iron", columns(1, 2), "diamond", columns(3), "debris", columns(4, 4)));
        var seen = chunk.seen("iron"::equals);
        assertEquals(Map.of("iron", 2, "", 3), seen.counts());
        assertEquals(chunk.dots().size(), seen.dots().size());
        assertEquals(Set.of("iron", ""), new HashSet<>(seen.dots().stream().map(OreChunk.Dot::kind).toList()));
        assertEquals(9, seen.time());
        assertTrue(!seen.toString().contains("diamond") && !seen.toString().contains("debris"));
    }

    @Test
    void aKindThatIsGoneIsDropped() {
        var chunk = OreChunk.of(9, Map.of("iron", columns(1), "gone", columns(3, 4))).without("gone"::equals);
        assertEquals(Map.of("iron", 1), chunk.counts());
        assertEquals(List.of(new OreChunk.Dot(1, 0, "iron")), chunk.dots());
    }
}
