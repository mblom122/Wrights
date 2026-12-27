package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** Receive links that send on: a line fills one machine after the other, and links side by side get even shares. */
class BeamTreeTest {
    private static final long CAP = 10_000;

    /** Link i is a Send link when {@code kind[i]} is 'S'. The beam to a link belongs to its parent, so one from an 'R' goes only onward. */
    private static BeamTree tree(int[] parent, long cap, String kind) {
        boolean[] onward = new boolean[parent.length];
        long[] caps = new long[parent.length];
        for (int i = 0; i < parent.length; i++) {
            onward[i] = parent[i] >= 0 && kind.charAt(parent[i]) == 'R';
            caps[i] = cap;
        }
        return tree(parent, caps, onward, kind);
    }

    private static BeamTree tree(int[] parent, long[] cap, boolean[] onward, String kind) {
        boolean[] source = new boolean[parent.length];
        boolean[] sink = new boolean[parent.length];
        for (int i = 0; i < parent.length; i++) {
            source[i] = kind.charAt(i) == 'S';
            sink[i] = kind.charAt(i) == 'R';
        }
        return new BeamTree(parent, cap, onward, source, sink);
    }

    private static void sound(BeamTree tree, boolean[] onward, long total) {
        long taken = 0;
        long given = 0;
        long[] net = new long[tree.size()];
        for (int i = 0; i < tree.size(); i++) {
            assertTrue(tree.taken[i] >= 0 && tree.taken[i] <= tree.supply[i], "link " + i + " gives " + tree.taken[i] + " of " + tree.supply[i]);
            assertTrue(tree.given[i] >= 0 && tree.given[i] <= tree.demand[i], "link " + i + " gets " + tree.given[i] + " of " + tree.demand[i]);
            taken += tree.taken[i];
            given += tree.given[i];
            net[i] += tree.taken[i] - tree.given[i] + tree.flow[i];
            if (tree.parent(i) >= 0) {
                assertTrue(Math.abs(tree.flow[i]) <= tree.cap(i), "the beam of link " + i + " carries " + tree.flow[i] + " over " + tree.cap(i));
                assertTrue(!onward[i] || tree.flow[i] >= 0, "power goes back into the Receive link before link " + i);
                net[tree.parent(i)] -= tree.flow[i];
            } else {
                assertEquals(0, tree.flow[i]);
            }
        }
        assertArrayEquals(new long[tree.size()], net, "power is made or lost at a link");
        assertEquals(total, taken);
        assertEquals(total, given);
    }

    @Test
    void inALineTheFirstMachineIsFilledBeforeTheSecond() {
        BeamTree line = tree(new int[] {-1, 0, 1, 2}, CAP, "SRRR");
        line.supply[0] = 9_000;
        line.demand[1] = 50_000;
        line.demand[2] = 50_000;
        line.demand[3] = 50_000;
        assertEquals(9_000, line.solve());
        assertArrayEquals(new long[] {0, 9_000, 0, 0}, line.given);
        line.demand[1] = 4_000;
        assertEquals(9_000, line.solve());
        assertArrayEquals(new long[] {0, 4_000, 5_000, 0}, line.given);
        assertArrayEquals(new long[] {0, 9_000, 5_000, 0}, line.flow);
        // Full ones on the way let all of it through, and with all full nothing leaves the generator.
        line.demand[1] = 0;
        line.demand[2] = 1_000;
        assertEquals(9_000, line.solve());
        assertArrayEquals(new long[] {0, 0, 1_000, 8_000}, line.given);
        Arrays.fill(line.demand, 0);
        assertEquals(0, line.solve());
        assertArrayEquals(new long[4], line.taken);
        assertArrayEquals(new long[4], line.flow);
    }

    @Test
    void belowALineItSplitsEvenlyAndAFullBranchLeavesItsShareToTheOther() {
        // Send link, first machine, and behind it two branches. The second of them goes on to one more.
        int[] parent = {-1, 0, 1, 1, 3};
        BeamTree tree = tree(parent, CAP, "SRRRR");
        tree.supply[0] = 9_000;
        Arrays.fill(tree.demand, 1, 5, 50_000);
        tree.demand[1] = 1_000;
        assertEquals(9_000, tree.solve());
        assertArrayEquals(new long[] {0, 1_000, 4_000, 4_000, 0}, tree.given);
        // A branch counts as one, however many hang on it.
        tree.demand[3] = 1_500;
        assertEquals(9_000, tree.solve());
        assertArrayEquals(new long[] {0, 1_000, 4_000, 1_500, 2_500}, tree.given);
        // What a branch cannot use all the way down goes to the other.
        tree.demand[4] = 500;
        assertEquals(9_000, tree.solve());
        assertArrayEquals(new long[] {0, 1_000, 6_000, 1_500, 500}, tree.given);
    }

    @Test
    void aSendLinkSplitsEvenlyBetweenALineAndASingleOne() {
        // One line of three machines, and one machine alone, both from the same Send link.
        BeamTree tree = tree(new int[] {-1, 0, 0, 1, 3}, CAP, "SRRRR");
        tree.supply[0] = 8_000;
        Arrays.fill(tree.demand, 1, 5, 3_000);
        tree.demand[2] = 50_000;
        assertEquals(8_000, tree.solve());
        assertArrayEquals(new long[] {0, 3_000, 4_000, 1_000, 0}, tree.given);
        tree.demand[2] = 1_000;
        assertEquals(8_000, tree.solve());
        assertArrayEquals(new long[] {0, 3_000, 1_000, 3_000, 1_000}, tree.given);
    }

    @Test
    void aNarrowBeamHoldsOnlyWhatGoesThroughIt() {
        boolean[] onward = {false, false, true, true};
        BeamTree tree = tree(new int[] {-1, 0, 1, 1}, new long[] {0, 100_000, 10_000, 100_000}, onward, "SRRR");
        tree.supply[0] = 90_000;
        Arrays.fill(tree.demand, 1, 4, 500_000);
        tree.demand[1] = 20_000;
        assertEquals(90_000, tree.solve());
        assertArrayEquals(new long[] {0, 20_000, 10_000, 60_000}, tree.given);
        sound(tree, onward, 90_000);
    }

    /** A second generator at the far end of a line: it feeds its own part first, and the line brings only what is missing there. */
    @Test
    void aSendLinkFurtherDownTheLineHelps() {
        // Send link 0, machine 1, on to machine 2, which Send link 3 beams to as well.
        boolean[] onward = {false, false, true, false};
        BeamTree tree = tree(new int[] {-1, 0, 1, 2}, new long[] {0, CAP, CAP, CAP}, onward, "SRRS");
        tree.supply[0] = 9_000;
        tree.supply[3] = 3_000;
        tree.demand[1] = 5_000;
        tree.demand[2] = 6_000;
        assertEquals(11_000, tree.solve());
        assertArrayEquals(new long[] {0, 5_000, 6_000, 0}, tree.given);
        assertArrayEquals(new long[] {8_000, 0, 0, 3_000}, tree.taken);
        sound(tree, onward, 11_000);
        // What it has over does not go back up the line.
        tree.supply[0] = 0;
        tree.supply[3] = 9_000;
        assertEquals(6_000, tree.solve());
        assertArrayEquals(new long[] {0, 0, 6_000, 0}, tree.given);
        sound(tree, onward, 6_000);
        tree.look();
        assertTrue(tree.wanted(0) && tree.wanted(3));
        tree.demand[2] = 0;
        tree.look();
        assertTrue(tree.wanted(0) && !tree.wanted(3), "The Send link at the end takes in power it cannot send anywhere");
    }

    @Test
    void theOddOnesGoRoundAlsoFurtherDown() {
        // Two branches, and each parts again. One Forge Energy a tick: after four ticks each of the four has had one.
        BeamTree tree = tree(new int[] {-1, 0, 1, 1, 2, 2, 3, 3}, CAP, "SRRRRRRR");
        long[] sum = new long[8];
        for (int tick = 0; tick < 8; tick++) {
            tree.supply[0] = 1;
            Arrays.fill(tree.demand, 4, 8, 1_000);
            assertEquals(1, tree.solve());
            for (int i = 0; i < 8; i++) {
                sum[i] += tree.given[i];
            }
        }
        assertArrayEquals(new long[] {0, 0, 0, 0, 2, 2, 2, 2}, sum);
    }

    @Test
    void treesThatStandApartDoNotMix() {
        BeamTree two = tree(new int[] {-1, 0, -1, 2}, CAP, "SRSR");
        two.supply[0] = 700;
        two.demand[1] = 500;
        two.demand[3] = 500;
        assertEquals(500, two.solve());
        assertArrayEquals(new long[] {0, 500, 0, 0}, two.given);
        assertArrayEquals(new long[] {500, 0, 0, 0}, two.taken);
    }

    /** On many small trees: sound, as much as can be moved at all, each block before those behind it, and even between branches. */
    @Test
    void onAnyTreeItMovesAllThatCanBeMovedAndKeepsTheOrder() {
        Random random = new Random(20261227L);
        for (int round = 0; round < 6_000; round++) {
            int size = 1 + random.nextInt(10);
            int[] parent = new int[size];
            long[] cap = new long[size];
            boolean[] onward = new boolean[size];
            StringBuilder kind = new StringBuilder();
            for (int i = 0; i < size; i++) {
                parent[i] = i == 0 || random.nextInt(8) == 0 ? -1 : random.nextInt(i);
                cap[i] = random.nextInt(6) == 0 ? 0 : 1 + random.nextInt(40);
                kind.append("SRRR-".charAt(random.nextInt(5)));
                onward[i] = parent[i] >= 0 && kind.charAt(parent[i]) != 'S' && (kind.charAt(i) != 'S' || random.nextBoolean());
            }
            BeamTree tree = tree(parent, cap, onward, kind.toString());
            for (int i = 0; i < size; i++) {
                tree.supply[i] = kind.charAt(i) == 'S' ? random.nextInt(60) : 0;
                tree.demand[i] = kind.charAt(i) == 'R' && random.nextInt(3) > 0 ? random.nextInt(40) : 0;
            }
            long total = tree.solve();
            String what = "round " + round + ": " + Arrays.toString(parent) + " " + Arrays.toString(cap) + " " + Arrays.toString(onward) + " " + kind + " " + Arrays.toString(tree.supply)
                    + " " + Arrays.toString(tree.demand) + " given " + Arrays.toString(tree.given) + " flow " + Arrays.toString(tree.flow);
            sound(tree, onward, total);
            assertEquals(most(parent, cap, onward, tree.supply, tree.demand), total, what);
            for (int i = 0; i < size; i++) {
                if (!onward[i]) {
                    continue;
                }
                assertTrue(tree.flow[i] == 0 || tree.given[parent[i]] == tree.demand[parent[i]], "power went on before the block was full, " + what);
                for (int k = 0; k < size; k++) {
                    if (onward[k] && parent[k] == parent[i] && tree.flow[i] < tree.flow[k] - 1) {
                        assertTrue(tree.flow[i] == cap[i] || !canTake(tree, parent, cap, onward, i), "link " + i + " got less than link " + k + " and had room, " + what);
                    }
                }
            }
        }
    }

    /** Whether more power that came in at {@code entry} would find a place there or further on. */
    private static boolean canTake(BeamTree tree, int[] parent, long[] cap, boolean[] onward, int entry) {
        boolean[] seen = new boolean[parent.length];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        open.add(entry);
        seen[entry] = true;
        while (!open.isEmpty()) {
            int at = open.poll();
            if (tree.given[at] < tree.demand[at]) {
                return true;
            }
            for (int i = 0; i < parent.length; i++) {
                if (parent[i] == at && !seen[i] && tree.flow[i] < cap[i]) {
                    seen[i] = true;
                    open.add(i);
                }
            }
            if (at != entry && !onward[at] && !seen[parent[at]] && tree.flow[at] > -cap[at]) {
                seen[parent[at]] = true;
                open.add(parent[at]);
            }
        }
        return false;
    }

    /** The most that can be moved, found the slow way: one more path at a time. */
    private static long most(int[] parent, long[] cap, boolean[] onward, long[] supply, long[] demand) {
        int size = parent.length;
        int from = size;
        int to = size + 1;
        long[][] left = new long[size + 2][size + 2];
        for (int i = 0; i < size; i++) {
            left[from][i] = supply[i];
            left[i][to] = demand[i];
            if (parent[i] >= 0) {
                left[i][parent[i]] = onward[i] ? 0 : cap[i];
                left[parent[i]][i] = cap[i];
            }
        }
        long total = 0;
        while (true) {
            int[] before = new int[size + 2];
            Arrays.fill(before, -1);
            before[from] = from;
            ArrayDeque<Integer> open = new ArrayDeque<>();
            open.add(from);
            while (!open.isEmpty() && before[to] < 0) {
                int at = open.poll();
                for (int next = 0; next < size + 2; next++) {
                    if (before[next] < 0 && left[at][next] > 0) {
                        before[next] = at;
                        open.add(next);
                    }
                }
            }
            if (before[to] < 0) {
                return total;
            }
            long least = Long.MAX_VALUE;
            for (int at = to; at != from; at = before[at]) {
                least = Math.min(least, left[before[at]][at]);
            }
            for (int at = to; at != from; at = before[at]) {
                left[before[at]][at] -= least;
                left[at][before[at]] += least;
            }
            total += least;
        }
    }

    /** Two thousand Receive links in lines and branches: as cheap as a network of Send links. The bound is generous. */
    @Test
    void twoThousandLinksThatSendOnAreWorkedOutFast() {
        int size = 2_000;
        int[] parent = new int[size];
        StringBuilder kind = new StringBuilder("S");
        parent[0] = -1;
        for (int i = 1; i < size; i++) {
            parent[i] = i % 3 == 0 ? i - 3 + (i == 3 ? 1 : 0) : i - 1;
            kind.append('R');
        }
        BeamTree tree = tree(parent, 500_000, kind.toString());
        Random random = new Random(7L);
        long sum = 0;
        int rounds = 600;
        for (int round = 0; round < rounds; round++) {
            tree.supply[0] = 400_000;
            for (int i = 1; i < size; i++) {
                tree.demand[i] = random.nextInt(1_000);
            }
            long start = System.nanoTime();
            long total = tree.solve();
            sum += round >= 200 ? System.nanoTime() - start : 0;
            assertEquals(400_000, total);
        }
        long average = sum / (rounds - 200) / 1_000;
        System.out.println("BeamTree, 2,000 links that send on: " + average + " us on average");
        assertTrue(average < 2_000, "2,000 links took " + average + " microseconds on average");
    }
}
