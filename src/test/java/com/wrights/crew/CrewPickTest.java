package com.wrights.crew;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.crew.CrewPick.Hand;
import com.wrights.crew.CrewPick.Work;

class CrewPickTest {
    private static final double AWAY = 20;

    private static Hand hand(int tier) {
        return new Hand(false, tier, tier, AWAY);
    }

    private static List<Hand> best(int... tiers) {
        List<Hand> hands = new ArrayList<>();
        for (int tier : tiers) {
            hands.add(hand(tier));
        }
        return hands;
    }

    private static List<Integer> goes(List<Hand> hands, Work work) {
        return CrewPick.pick(hands, work, 10).stream().map(at -> hands.get(at).fabricator()).toList();
    }

    private static Work stone(int x, int y, int z) {
        return Work.box(x * y * z, x, y, z, 1.5F);
    }

    private static Work build(int x, int y, int z) {
        return Work.box(x * y * z, x, y, z, 0F);
    }

    @Test
    void oneThatTakesItAllAtOnceGoesAlone() {
        for (Work work : List.of(stone(1, 1, 1), stone(3, 3, 1), stone(3, 1, 3), build(3, 3, 1), build(1, 3, 3), build(1, 3, 1))) {
            assertEquals(List.of(5), goes(best(5, 4, 3, 2, 1), work));
            assertEquals(List.of(4), goes(best(4, 3, 2, 1), work));
        }
    }

    @Test
    void moreGoOnBigJobsFromTheTopDown() {
        for (Work work : List.of(stone(30, 10, 30), build(30, 10, 30))) {
            assertEquals(List.of(5, 4, 3, 2, 1), goes(best(5, 4, 3, 2, 1), work));
        }
        assertEquals(List.of(1, 1, 1, 1), goes(best(1, 1, 1, 1), stone(12, 3, 3)));
    }

    /** Whoever is left out would not have made it any faster, and whoever goes does. */
    @Test
    void moreNeverTakeLongerAndNobodyFliesOutForNothing() {
        List<Hand> all = best(5, 4, 3, 2, 1, 1);
        for (int x = 1; x <= 24; x++) {
            for (int y = 1; y <= 7; y += 2) {
                for (Work work : List.of(stone(x, y, 5), build(x, y, 5), stone(x, y, x))) {
                    List<Integer> picked = CrewPick.pick(all, work, 10);
                    List<Hand> crew = picked.stream().map(all::get).toList();
                    assertEquals(0, picked.get(0));
                    long time = CrewPick.ticks(crew, work);
                    assertTrue(time <= CrewPick.ticks(all.subList(0, 1), work));
                    for (int out = 1; out < crew.size(); out++) {
                        List<Hand> fewer = new ArrayList<>(crew);
                        fewer.remove(out);
                        assertTrue(CrewPick.ticks(fewer, work) > time, x + " " + y + ": " + picked);
                    }
                }
            }
        }
    }

    @Test
    void theChosenGoBeforeBetterOnes() {
        List<Hand> hands = List.of(new Hand(true, 2, 2, AWAY), new Hand(true, 1, 1, AWAY), hand(5), hand(4));
        assertEquals(List.of(2), goes(hands, stone(1, 1, 1)));
        assertEquals(List.of(2, 1, 5, 4), goes(hands, stone(20, 6, 20)));
    }

    /** Blocks that need a better tier are no work for the lower ones. */
    @Test
    void onlyThoseThatCanTakeTheBlocksCount() {
        Work obsidian = new Work(400, new int[] {0, 0, 0, 400, 0, 0}, 45, 20, 50F, 19);
        assertEquals(List.of(4, 3), goes(best(4, 3, 2, 1), obsidian));
        Work mixed = new Work(4000, new int[] {0, 0, 0, 100, 0, 0}, 250, 30, 1.5F, 19);
        assertEquals(List.of(4, 3, 2, 1), goes(best(4, 3, 2, 1), mixed));
        assertEquals(List.of(), goes(best(2, 1), obsidian));
        assertEquals(List.of(2, 1), goes(best(2, 1), mixed), "They take what they can");
    }

    @Test
    void neverMoreThanMayGo() {
        assertEquals(2, CrewPick.pick(best(5, 4, 3, 2, 1), stone(30, 10, 30), 2).size());
        assertEquals(1, goes(best(5, 4, 3), new Work(20, new int[6], 7, 1, 1.5F, 3)).size(), "A column is for one");
        assertEquals(List.of(), CrewPick.pick(List.of(), stone(3, 3, 3), 5));
    }
}
