package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BulkStorageTest {
    @Test
    void indexNeverWrapsToNegativeOrEmpty() {
        assertEquals(42, StorageIndex.addCounts(17, 25));
        assertEquals(Integer.MAX_VALUE, StorageIndex.addCounts(Integer.MAX_VALUE, 1));
        assertEquals(Integer.MAX_VALUE, StorageIndex.addCounts(1_500_000_000, 1_500_000_000));
    }

    @Test
    void bulkSlotsMustFitBeforeSorting() {
        var bulk = List.of(new ChestSort.Pile<>("stone", Integer.MAX_VALUE), new ChestSort.Pile<>("stone", 1));
        for (var sort : ChestSort.values()) {
            assertTrue(sort.plan(bulk, s -> s, s -> 0, s -> 1, 54).isEmpty());
            assertEquals(bulk, sort.plan(bulk, s -> s, s -> 0, s -> Integer.MAX_VALUE, 2).orElseThrow());
        }
    }

    @Test
    void boundedSortConservesEveryKindOrRefusesThePlan() {
        var random = new Random(282026);
        for (int round = 0; round < 1000; round++) {
            int slots = random.nextInt(1, 109);
            var items = new ArrayList<ChestSort.Pile<Integer>>();
            int[] totals = new int[16];
            for (int i = 0; i < slots; i++) {
                int kind = random.nextInt(totals.length);
                int count = random.nextInt(1, round % 2 == 0 ? 33 : 160);
                totals[kind] += count;
                items.add(new ChestSort.Pile<>(kind, count));
            }
            int needed = 0;
            for (int total : totals) {
                needed += (total + 63) / 64;
            }
            for (var sort : ChestSort.values()) {
                var plan = sort.plan(items, Object::toString, i -> i, i -> 64, slots);
                assertEquals(needed <= slots, plan.isPresent());
                if (plan.isPresent()) {
                    int[] after = new int[totals.length];
                    for (var pile : plan.get()) {
                        assertTrue(pile.count() > 0 && pile.count() <= 64);
                        after[pile.kind()] += pile.count();
                    }
                    org.junit.jupiter.api.Assertions.assertArrayEquals(totals, after);
                }
            }
        }
    }
}
