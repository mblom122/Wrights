package com.wrights.ore;

import com.wrights.platform.Nbt;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What is kept of each player's ore map. */
class OreLedgerTest {
    private static final UUID ANN = new UUID(1, 1);
    private static final UUID BO = new UUID(2, 2);
    private static final String OVER = "minecraft:overworld";
    private static final int MOST = 1024;

    private static OreChunk ores(long time, String kind, int count) {
        return OreChunk.of(time, Map.of(kind, java.util.stream.IntStream.range(0, count).map(i -> Veins.cell(1, i, 1)).toArray()));
    }

    private static OrePlace at(long chunk) {
        return new OrePlace(OVER, chunk);
    }

    private static OreLedger again(OreLedger ledger) {
        return OreLedger.load(ledger.save(new CompoundTag(), null), kind -> !kind.startsWith("gone"));
    }

    @Test
    void theMapIsSaved() {
        var ledger = new OreLedger();
        ledger.surveyed(ANN, at(5), ores(100, "iron", 4), MOST);
        ledger.surveyed(ANN, new OrePlace("minecraft:the_nether", 5), ores(101, "quartz", 9), MOST);
        ledger.surveyed(BO, at(5), ores(102, "iron", 3), MOST);
        ledger.surveyed(BO, at(6), OreChunk.of(103, Map.of()), MOST);
        ledger.setPicks(BO, List.of("iron"));
        ledger.stale(at(5));
        var loaded = again(ledger);
        assertEquals(ledger.map(ANN), loaded.map(ANN));
        assertEquals(ledger.map(BO), loaded.map(BO));
        assertEquals(List.of("iron"), loaded.picks(BO));
        assertEquals(java.util.Set.of(at(5)), loaded.stale());
        assertEquals(103, loaded.map(BO).get(at(6)).time(), "A chunk without ore is known to have none");
        assertTrue(loaded.map(new UUID(3, 3)).isEmpty());
    }

    @Test
    void theOldestGoesWhenItIsFull() {
        var ledger = new OreLedger();
        for (int i = 0; i < 4; i++) {
            ledger.surveyed(ANN, at(i), ores(i, "iron", 1), 4);
        }
        // Surveyed again, so it is the newest now.
        ledger.surveyed(ANN, at(0), ores(10, "iron", 1), 4);
        ledger.stale(at(1));
        ledger.surveyed(ANN, at(9), ores(11, "iron", 1), 4);
        assertEquals(List.of(at(2), at(3), at(0), at(9)), List.copyOf(ledger.map(ANN).keySet()));
        assertFalse(ledger.known(at(1)));
        assertTrue(ledger.stale().isEmpty(), "Nobody has it, so nobody waits for it");
        assertEquals(List.of(at(2), at(3), at(0), at(9)), List.copyOf(again(ledger).map(ANN).keySet()));
    }

    @Test
    void oneCorrectionIsForAllWhoHaveTheChunk() {
        var ledger = new OreLedger();
        ledger.surveyed(ANN, at(5), ores(100, "iron", 4), MOST);
        ledger.surveyed(ANN, at(6), ores(150, "iron", 4), MOST);
        ledger.surveyed(BO, at(5), ores(200, "iron", 4), MOST);
        ledger.stale(at(5));
        ledger.correct(at(5), ores(999, "iron", 1), false);
        assertEquals(1, ledger.map(ANN).get(at(5)).counts().get("iron"));
        assertEquals(1, ledger.map(BO).get(at(5)).counts().get("iron"));
        assertEquals(100, ledger.map(ANN).get(at(5)).time(), "It is still from when it was surveyed");
        assertEquals(List.of(at(5), at(6)), List.copyOf(ledger.map(ANN).keySet()));
        assertTrue(ledger.stale().isEmpty());
        ledger.correct(at(5), ores(999, "iron", 0), true);
        assertEquals(java.util.Set.of(at(5)), ledger.stale(), "It changed while it was read");
        ledger.correct(at(77), ores(999, "iron", 1), false);
        assertFalse(ledger.known(at(77)), "Nobody asked for that one");
    }

    @Test
    void onlyAChunkSomeoneHasCanBeStale() {
        var ledger = new OreLedger();
        ledger.stale(at(5));
        assertTrue(ledger.stale().isEmpty());
    }

    @Test
    void anOreWhoseModIsGoneIsDropped() {
        var ledger = new OreLedger();
        ledger.surveyed(ANN, at(5), OreChunk.of(1, Map.of("iron", new int[] {0, 1}, "gone_mod:ore", new int[] {3, 4, 5})), MOST);
        ledger.surveyed(ANN, at(6), ores(1, "gone_mod:ore", 3), MOST);
        ledger.setPicks(ANN, List.of("gone_mod:ore", "iron"));
        var loaded = again(ledger);
        assertEquals(Map.of("iron", 2), loaded.map(ANN).get(at(5)).counts());
        assertEquals(2, loaded.map(ANN).get(at(5)).dots().size());
        assertEquals(Map.of("iron", 1), loaded.map(ANN).get(at(5)).veins());
        assertTrue(loaded.map(ANN).get(at(6)).counts().isEmpty());
        assertEquals(List.of("iron"), loaded.picks(ANN));
    }

    @Test
    void aBrokenFileDoesNoHarm() {
        var ledger = new OreLedger();
        ledger.surveyed(ANN, at(5), ores(100, "iron", 4), MOST);
        var tag = ledger.save(new CompoundTag(), null);
        var chunk = Nbt.getCompound(Nbt.getList(Nbt.getCompound(Nbt.getList(tag, "players", Tag.TAG_COMPOUND), 0), "chunks", Tag.TAG_COMPOUND), 0);
        for (String key : List.copyOf(Nbt.keys(chunk))) {
            var broken = tag.copy();
            var one = Nbt.getCompound(Nbt.getList(Nbt.getCompound(Nbt.getList(broken, "players", Tag.TAG_COMPOUND), 0), "chunks", Tag.TAG_COMPOUND), 0);
            one.remove(key);
            OreLedger.load(broken, kind -> true);
            one.putIntArray(key, new int[] {99, -5, 1_000_000});
            OreLedger.load(broken, kind -> true);
        }
        tag.put("kinds", new ListTag());
        tag.put("dimensions", new ListTag());
        assertNull(OreLedger.load(tag, kind -> true).map(ANN).get(at(5)));
        assertTrue(OreLedger.load(new CompoundTag(), kind -> true).map(ANN).isEmpty());
    }

    @Test
    void aRichFindIsToldOnce() {
        var ledger = new OreLedger();
        assertTrue(ledger.tell(ANN, at(5)));
        assertFalse(ledger.tell(ANN, at(5)));
        var loaded = again(ledger);
        assertFalse(loaded.tell(ANN, at(5)), "Not again after a restart");
        assertTrue(loaded.tell(BO, at(5)), "Everyone hears of their own");
        assertTrue(loaded.tell(ANN, at(6)));
    }

    @Test
    void aRichFindIsABigVeinWithAName() {
        var iron = java.util.Set.of("iron");
        assertTrue(RichFind.in(ores(1, "iron", 11), iron).isEmpty());
        assertEquals(12, RichFind.in(ores(1, "iron", 12), iron).orElseThrow().getValue());
        assertTrue(RichFind.in(ores(1, "iron", 20).seen(kind -> false), iron).isEmpty(), "It has no name");
        assertTrue(RichFind.in(ores(1, "iron", 20), java.util.Set.of()).isEmpty(), "Nobody looks for it");
    }
}
