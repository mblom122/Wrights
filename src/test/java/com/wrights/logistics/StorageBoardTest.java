package com.wrights.logistics;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageBoardTest {
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld"));
    private static final ResourceLocation BARREL = ResourceLocation.parse("minecraft:barrel");

    private static ResourceLocation item(String name) {
        return ResourceLocation.parse("minecraft:" + name);
    }

    private static StorageBoard.Row row(int x, ChestRole role, int priority, int used, int slots) {
        return new StorageBoard.Row(GlobalPos.of(OVERWORLD, new BlockPos(x, 64, 0)), role, ChestFilter.any(), priority, "", BARREL, used, slots, true);
    }

    @Test
    void theFillBarLightsOnePartForAnythingAndAllOnlyWhenFull() {
        assertEquals(0, StorageBoard.segments(0, 27));
        assertEquals(1, StorageBoard.segments(1, 27));
        assertEquals(6, StorageBoard.segments(13, 27));
        assertEquals(12, StorageBoard.segments(26, 27));
        assertEquals(12, StorageBoard.segments(27, 27));
        assertEquals(12, StorageBoard.segments(40, 27), "more than full is still twelve");
        assertEquals(0, StorageBoard.segments(5, 0), "a chest that was never seen has no bar");
        assertEquals(1, StorageBoard.segments(1, 5000));
    }

    @Test
    void onlyAStorageChestOverNineTenthsIsCrowded() {
        assertFalse(row(0, ChestRole.STORAGE, 0, 24, 27).crowded(), "24 of 27 is under nine tenths");
        assertTrue(row(0, ChestRole.STORAGE, 0, 25, 27).crowded());
        assertFalse(row(0, ChestRole.STORAGE, 0, 9, 10).crowded(), "exactly nine tenths is not over");
        assertTrue(row(0, ChestRole.STORAGE, 0, 10, 10).crowded());
        assertFalse(row(0, ChestRole.DUMP, 0, 27, 27).crowded(), "a full dump chest is just waiting to be emptied");
        assertFalse(row(0, ChestRole.REQUEST, 0, 27, 27).crowded());
        assertFalse(row(0, ChestRole.STORAGE, 0, 0, 0).crowded());
    }

    @Test
    void aRowTakesItsNumbersFromWhatTheIndexSaw() {
        ChestTag tag = new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(3, 64, 0)), null, java.util.UUID.randomUUID(), null, ChestRole.STORAGE,
                ChestFilter.any(), 4, "Ores", false);
        StorageBoard.Row row = StorageBoard.row(tag, new StorageIndex.Entry(Map.of(), Map.of(), 7, 27, true), BARREL);
        assertEquals(new StorageBoard.Row(tag.pos(), ChestRole.STORAGE, ChestFilter.any(), 4, "Ores", BARREL, 20, 27, true), row);
        StorageBoard.Row unseen = StorageBoard.row(tag, StorageIndex.of(GlobalPos.of(OVERWORLD, new BlockPos(999, 1, 999))), BARREL);
        assertEquals(0, unseen.used());
        assertEquals(0, unseen.slots());
        assertFalse(unseen.reachable());
    }

    @Test
    void rowsAreInPriorityOrderThenByRoleAndKeepTheirOrderOtherwise() {
        List<StorageBoard.Row> rows = List.of(row(1, ChestRole.REQUEST, 0, 0, 27), row(2, ChestRole.STORAGE, 0, 0, 27), row(3, ChestRole.STORAGE, 5, 0, 27),
                row(4, ChestRole.DUMP, 0, 0, 27), row(5, ChestRole.STORAGE, 0, 0, 27), row(6, ChestRole.SUPPLY, -2, 0, 27));
        List<Integer> order = new ArrayList<>();
        StorageBoard.ordered(rows).forEach(row -> order.add(row.pos().pos().getX()));
        assertEquals(List.of(3, 4, 2, 5, 1, 6), order);
    }

    @Test
    void noMoreRowsThanTheCap() {
        List<StorageBoard.Row> rows = new ArrayList<>();
        for (int i = 0; i < StorageBoard.MAX_ROWS + 30; i++) {
            rows.add(row(i, ChestRole.STORAGE, 0, 0, 27));
        }
        assertEquals(StorageBoard.MAX_ROWS, StorageBoard.ordered(rows).size());
    }

    @Test
    void totalsHaveTheMostFirstAndNothingEmpty() {
        Map<ResourceLocation, Long> counts = new LinkedHashMap<>();
        counts.put(item("coal"), 40L);
        counts.put(item("stone"), 900L);
        counts.put(item("air"), 0L);
        counts.put(item("andesite"), 40L);
        assertEquals(List.of(new StorageBoard.Total(item("stone"), 900), new StorageBoard.Total(item("andesite"), 40), new StorageBoard.Total(item("coal"), 40)),
                StorageBoard.totals(counts));
    }

    @Test
    void totalsComeInPagesThatTogetherHoldEveryKindOnce() {
        Map<ResourceLocation, Long> counts = new LinkedHashMap<>();
        int kinds = StorageBoard.TOTALS_PER_PAGE * 2 + 17;
        for (int i = 0; i < kinds; i++) {
            counts.put(item("thing_" + i), (long) (i + 1));
        }
        List<StorageBoard.Total> totals = StorageBoard.totals(counts);
        assertEquals(3, StorageBoard.pages(totals.size()));
        List<StorageBoard.Total> joined = new ArrayList<>();
        for (int page = 0; page < StorageBoard.pages(totals.size()); page++) {
            List<StorageBoard.Total> part = StorageBoard.page(totals, page);
            assertTrue(part.size() <= StorageBoard.TOTALS_PER_PAGE);
            joined.addAll(part);
        }
        assertEquals(totals, joined);
        assertEquals(17, StorageBoard.page(totals, 2).size());
        assertEquals(List.of(), StorageBoard.page(totals, 3), "a page past the end");
        assertEquals(List.of(), StorageBoard.page(totals, -1));
    }

    @Test
    void anEmptyNetStillHasOnePageAndAHugeOneStopsAtTheCap() {
        assertEquals(1, StorageBoard.pages(0));
        assertEquals(List.of(), StorageBoard.page(List.of(), 0));
        assertEquals(1, StorageBoard.pages(StorageBoard.TOTALS_PER_PAGE));
        assertEquals(2, StorageBoard.pages(StorageBoard.TOTALS_PER_PAGE + 1));
        assertEquals(StorageBoard.MAX_PAGES, StorageBoard.pages(StorageBoard.TOTALS_PER_PAGE * (StorageBoard.MAX_PAGES + 5)));
    }

    @Test
    void whatHasNoRoomIsListedWithTheMostFirstAndCapped() {
        Map<ResourceLocation, Long> waiting = new LinkedHashMap<>();
        waiting.put(item("dirt"), 10L);
        waiting.put(item("cobblestone"), 128L);
        waiting.put(item("feather"), 0L);
        assertEquals(List.of(new StorageBoard.Stuck(item("cobblestone"), 128), new StorageBoard.Stuck(item("dirt"), 10)), StorageBoard.noRoom(waiting));
        assertEquals(List.of(), StorageBoard.noRoom(Map.of()));
        for (int i = 0; i < 30; i++) {
            waiting.put(item("junk_" + i), 1L);
        }
        List<StorageBoard.Stuck> capped = StorageBoard.noRoom(waiting);
        assertEquals(StorageBoard.MAX_NO_ROOM, capped.size());
        assertEquals(item("cobblestone"), capped.getFirst().item());
    }

    @Test
    void theModsOwnChestsAreKnownByTheirNameAndNothingElseIs() {
        for (ChestRole role : ChestRole.CHESTS) {
            assertEquals(role, StorageBoard.fixedRole(ResourceLocation.parse("wrights:" + role.id() + "_chest")));
        }
        assertEquals(null, StorageBoard.fixedRole(ResourceLocation.parse("wrights:machine_chest")), "No chest is a machine");
        assertEquals(null, StorageBoard.fixedRole(ResourceLocation.parse("minecraft:chest")));
        assertEquals(null, StorageBoard.fixedRole(ResourceLocation.parse("minecraft:trapped_chest")));
        assertEquals(null, StorageBoard.fixedRole(ResourceLocation.parse("othermod:storage_chest")));
        assertEquals(null, StorageBoard.fixedRole(ResourceLocation.parse("wrights:ender_chest")));
    }
}
