package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

class BeamFlowTest {
    private static final long WIDE = 1_000_000_000L;

    /** A tree where link i is a Send link when {@code kind[i]} is 'S', a Receive link when it is 'R', and neither when it is '-'. */
    private static BeamFlow tree(int[] parent, long[] cap, String kind) {
        boolean[] source = new boolean[parent.length];
        boolean[] sink = new boolean[parent.length];
        for (int i = 0; i < parent.length; i++) {
            source[i] = kind.charAt(i) == 'S';
            sink[i] = kind.charAt(i) == 'R';
        }
        return new BeamFlow(parent, cap, source, sink);
    }

    private static long[] caps(int size, long cap) {
        long[] caps = new long[size];
        Arrays.fill(caps, cap);
        return caps;
    }

    /** Nothing is made or lost at any link, no link gives or takes more than it can, and no beam carries more than its limit. */
    private static void sound(BeamFlow flow, long total) {
        long taken = 0;
        long given = 0;
        long[] net = new long[flow.size()];
        for (int i = 0; i < flow.size(); i++) {
            assertTrue(flow.taken[i] >= 0 && flow.taken[i] <= flow.supply[i], "link " + i + " gives " + flow.taken[i] + " of " + flow.supply[i]);
            assertTrue(flow.given[i] >= 0 && flow.given[i] <= flow.demand[i], "link " + i + " gets " + flow.given[i] + " of " + flow.demand[i]);
            taken += flow.taken[i];
            given += flow.given[i];
            net[i] += flow.taken[i] - flow.given[i] + flow.flow[i];
            if (i > 0) {
                assertTrue(Math.abs(flow.flow[i]) <= flow.cap(i), "the beam of link " + i + " carries " + flow.flow[i] + " over " + flow.cap(i));
                net[flow.parent(i)] -= flow.flow[i];
            } else {
                assertEquals(0, flow.flow[0]);
            }
        }
        for (int i = 0; i < net.length; i++) {
            assertEquals(0, net[i], "power is made or lost at link " + i);
        }
        assertEquals(total, taken);
        assertEquals(total, given);
    }

    @Test
    void oneSendLinkSharesEvenlyAndAFullOneLeavesItsShareToTheOthers() {
        BeamFlow flow = tree(new int[] {-1, 0, 0, 0}, caps(4, 10_000), "SRRR");
        flow.supply[0] = 9_000;
        flow.demand[1] = 50_000;
        flow.demand[2] = 50_000;
        flow.demand[3] = 50_000;
        assertEquals(9_000, flow.solve());
        assertArrayEquals(new long[] {0, 3_000, 3_000, 3_000}, flow.given);
        sound(flow, 9_000);
        flow.demand[2] = 500;
        assertEquals(9_000, flow.solve());
        assertArrayEquals(new long[] {0, 4_250, 500, 4_250}, flow.given);
        sound(flow, 9_000);
        // An amount that does not divide: the odd ones are handed out, and none is lost.
        flow.supply[0] = 10_000;
        flow.demand[2] = 50_000;
        assertEquals(10_000, flow.solve());
        assertEquals(10_000, flow.given[1] + flow.given[2] + flow.given[3]);
        assertTrue(Arrays.stream(flow.given).skip(1).allMatch(share -> share == 3_333 || share == 3_334), Arrays.toString(flow.given));
        sound(flow, 10_000);
    }

    @Test
    void noBeamCarriesMoreThanItsLimit() {
        // Two generators on a chain of Send links, and one machine at its end.
        BeamFlow flow = tree(new int[] {-1, 0, 1}, caps(3, 10_000), "SSR");
        flow.supply[0] = 80_000;
        flow.supply[1] = 80_000;
        flow.demand[2] = 1_000_000;
        assertEquals(10_000, flow.solve());
        assertEquals(10_000, flow.given[2]);
        sound(flow, 10_000);
        // Two beams into the machine's side carry twice as much.
        flow = tree(new int[] {-1, 0, 0}, caps(3, 10_000), "RSS");
        flow.supply[1] = 80_000;
        flow.supply[2] = 80_000;
        flow.demand[0] = 1_000_000;
        assertEquals(20_000, flow.solve());
        assertArrayEquals(new long[] {0, 10_000, 10_000}, flow.taken);
        sound(flow, 20_000);
    }

    @Test
    void aNarrowBeamDoesNotHoldBackWhatNeverGoesThroughIt() {
        // Root, then over a narrow beam a generator with its own machine on a wide one.
        BeamFlow flow = tree(new int[] {-1, 0, 1}, new long[] {0, 10_000, 500_000}, "SSR");
        flow.supply[0] = 1_000_000;
        flow.supply[1] = 1_000_000;
        flow.demand[2] = 400_000;
        assertEquals(400_000, flow.solve());
        assertEquals(400_000, flow.given[2]);
        assertTrue(Math.abs(flow.flow[1]) <= 10_000);
        sound(flow, 400_000);
    }

    @Test
    void severalGeneratorsHelpEachOtherAndAreAskedForEvenShares() {
        BeamFlow flow = tree(new int[] {-1, 0, 0, 0}, caps(4, 100_000), "RSSS");
        flow.supply[1] = 50_000;
        flow.supply[2] = 50_000;
        flow.supply[3] = 2_000;
        flow.demand[0] = 32_000;
        assertEquals(32_000, flow.solve());
        assertArrayEquals(new long[] {0, 15_000, 15_000, 2_000}, flow.taken);
        sound(flow, 32_000);
    }

    @Test
    void theSharesAreEvenAcrossBranchesWhileNoBeamIsTooNarrow() {
        // A hub with two machines, one nearly full, and a machine of its own on the root: as even as one Send link with three.
        BeamFlow flow = tree(new int[] {-1, 0, 1, 1, 0}, caps(5, WIDE), "SSRRR");
        flow.supply[0] = 1_000;
        flow.demand[2] = 10;
        flow.demand[3] = 1_000;
        flow.demand[4] = 1_000;
        assertEquals(1_000, flow.solve());
        assertArrayEquals(new long[] {0, 0, 10, 495, 495}, flow.given);
        sound(flow, 1_000);
    }

    @Test
    void nothingMovesWithNothingToGiveOrNowhereToPutIt() {
        BeamFlow flow = tree(new int[] {-1, 0}, caps(2, 10_000), "SR");
        flow.demand[1] = 5_000;
        assertEquals(0, flow.solve());
        flow.supply[0] = 5_000;
        flow.demand[1] = 0;
        assertEquals(0, flow.solve());
        sound(flow, 0);
        // A beam with no limit left carries nothing.
        flow = tree(new int[] {-1, 0}, new long[] {0, 0}, "SR");
        flow.supply[0] = 5_000;
        flow.demand[1] = 5_000;
        assertEquals(0, flow.solve());
        sound(flow, 0);
    }

    @Test
    void sharingByWeightGivesEachItsPartAndLosesNothing() {
        long[] out = new long[4];
        BeamFlow.fill(100, new long[] {1_000, 1_000, 1_000, 0}, new long[] {1, 2, 1, 5}, out, 4, 0);
        assertArrayEquals(new long[] {25, 50, 25, 0}, out);
        BeamFlow.fill(100, new long[] {10, 1_000, 1_000, 0}, new long[] {1, 2, 1, 5}, out, 4, 0);
        assertArrayEquals(new long[] {10, 60, 30, 0}, out);
        BeamFlow.fill(100, new long[] {10, 20, 30, 0}, new long[] {1, 1, 1, 1}, out, 4, 0);
        assertArrayEquals(new long[] {10, 20, 30, 0}, out);
        BeamFlow.fill(7, new long[] {9, 9, 9, 9}, new long[] {1, 1, 1, 1}, out, 4, 0);
        assertEquals(7, Arrays.stream(out).sum());
        assertTrue(Arrays.stream(out).allMatch(share -> share == 1 || share == 2), Arrays.toString(out));
    }

    /** What does not divide does not always go to the same ones: over three ticks all three have got as much. */
    @Test
    void theOddOnesGoRound() {
        BeamFlow flow = tree(new int[] {-1, 0, 0, 0}, caps(4, 10_000), "SRRR");
        long[] sum = new long[4];
        for (int tick = 1; tick <= 6; tick++) {
            flow.supply[0] = tick % 2 == 0 ? 5 : 1;
            Arrays.fill(flow.demand, 1, 4, 1_000);
            flow.solve();
            for (int i = 1; i < 4; i++) {
                sum[i] += flow.given[i];
            }
            if (tick % 2 == 0) {
                assertArrayEquals(new long[] {0, tick, tick, tick}, sum, "after " + tick + " ticks");
            }
        }
        // Behind a beam that is too narrow, where the links share anew.
        flow = tree(new int[] {-1, 0, 1, 1, 1}, new long[] {0, 100, WIDE, WIDE, WIDE}, "SSRRR");
        sum = new long[5];
        for (int tick = 0; tick < 3; tick++) {
            flow.supply[0] = 5_000;
            Arrays.fill(flow.demand, 2, 5, 1_000);
            assertEquals(100, flow.solve());
            sound(flow, 100);
            for (int i = 2; i < 5; i++) {
                sum[i] += flow.given[i];
            }
        }
        assertArrayEquals(new long[] {0, 0, 100, 100, 100}, sum);
    }

    /** On many small trees: it is sound, and it moves as much as the most that can be moved at all. */
    @Test
    void itMovesAsMuchAsCanBeMoved() {
        Random random = new Random(20261225L);
        for (int round = 0; round < 4_000; round++) {
            int size = 1 + random.nextInt(9);
            int[] parent = new int[size];
            long[] cap = new long[size];
            StringBuilder kind = new StringBuilder();
            parent[0] = -1;
            for (int i = 0; i < size; i++) {
                if (i > 0) {
                    parent[i] = random.nextInt(i);
                    cap[i] = random.nextInt(4) == 0 ? 0 : 1 + random.nextInt(40);
                }
                kind.append("SRS-".charAt(random.nextInt(4)));
            }
            BeamFlow flow = tree(parent, cap, kind.toString());
            for (int i = 0; i < size; i++) {
                if (kind.charAt(i) == 'S') {
                    flow.supply[i] = random.nextInt(3) == 0 ? 0 : random.nextInt(60);
                } else if (kind.charAt(i) == 'R') {
                    flow.demand[i] = random.nextInt(3) == 0 ? 0 : random.nextInt(60);
                }
            }
            long total = flow.solve();
            sound(flow, total);
            assertEquals(most(parent, cap, flow.supply, flow.demand), total, "round " + round + ": " + Arrays.toString(parent) + " " + Arrays.toString(cap) + " " + kind
                    + " " + Arrays.toString(flow.supply) + " " + Arrays.toString(flow.demand));
        }
    }

    /** The most that can be moved, found the slow way: one more path at a time. */
    private static long most(int[] parent, long[] cap, long[] supply, long[] demand) {
        int size = parent.length;
        int from = size;
        int to = size + 1;
        long[][] left = new long[size + 2][size + 2];
        for (int i = 0; i < size; i++) {
            left[from][i] = supply[i];
            left[i][to] = demand[i];
            if (i > 0) {
                left[i][parent[i]] = cap[i];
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

    /** Two thousand links with power flowing: well under half a millisecond for the sums of a tick. The bound here is generous. */
    @Test
    void twoThousandLinksAreWorkedOutFast() {
        int size = 2_000;
        int[] parent = new int[size];
        StringBuilder kind = new StringBuilder("S");
        parent[0] = -1;
        Random random = new Random(7L);
        for (int i = 1; i < size; i++) {
            // A long chain with branches of Receive links on it.
            parent[i] = i % 4 == 0 ? Math.max(0, i - 4) : i - i % 4;
            kind.append(i % 4 == 0 ? 'S' : 'R');
        }
        BeamFlow flow = tree(parent, caps(size, 500_000), kind.toString());
        long worst = 0;
        long sum = 0;
        int rounds = 600;
        for (int round = 0; round < rounds; round++) {
            for (int i = 0; i < size; i++) {
                flow.supply[i] = kind.charAt(i) == 'S' ? 20_000 + random.nextInt(5_000) : 0;
                flow.demand[i] = kind.charAt(i) == 'R' ? random.nextInt(30_000) : 0;
            }
            long start = System.nanoTime();
            long total = flow.solve();
            long took = System.nanoTime() - start;
            assertTrue(total > 0);
            if (round >= 200) {
                sum += took;
                worst = Math.max(worst, took);
            }
            if (round % 100 == 0) {
                sound(flow, total);
            }
        }
        long average = sum / (rounds - 200) / 1_000;
        System.out.println("BeamFlow, 2,000 links: " + average + " us on average, " + worst / 1_000 + " us at worst");
        assertTrue(average < 2_000, "2,000 links took " + average + " microseconds on average");
    }
}
