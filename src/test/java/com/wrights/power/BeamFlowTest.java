package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** Beams that go one way: who gets what along lines, where a line parts, and where lines meet. */
class BeamFlowTest {
    private static final long CAP = 10_000;

    /** Links 0 to {@code size - 1}, and beams given as from, to, from, to... */
    private static BeamFlow net(int size, long cap, int... beams) {
        int[] from = new int[beams.length / 2];
        int[] to = new int[beams.length / 2];
        long[] caps = new long[beams.length / 2];
        for (int b = 0; b < from.length; b++) {
            from[b] = beams[2 * b];
            to[b] = beams[2 * b + 1];
            caps[b] = cap;
        }
        return new BeamFlow(size, from, to, caps);
    }

    /** What comes to each link is what goes from it, no block gives or takes more than it can, and no beam carries more than its limit or backwards. */
    private static void sound(BeamFlow flow, long total) {
        long taken = 0;
        long given = 0;
        long[] net = new long[flow.size()];
        for (int i = 0; i < flow.size(); i++) {
            assertTrue(flow.taken[i] >= 0 && flow.taken[i] <= flow.supply[i], "link " + i + " gives " + flow.taken[i] + " of " + flow.supply[i]);
            assertTrue(flow.given[i] >= 0 && flow.given[i] <= flow.demand[i], "link " + i + " gets " + flow.given[i] + " of " + flow.demand[i]);
            taken += flow.taken[i];
            given += flow.given[i];
            net[i] += flow.taken[i] - flow.given[i];
        }
        for (int b = 0; b < flow.beams(); b++) {
            assertTrue(flow.flow[b] >= 0 && flow.flow[b] <= flow.cap(b), "beam " + b + " carries " + flow.flow[b] + " of " + flow.cap(b));
            net[flow.from(b)] -= flow.flow[b];
            net[flow.to(b)] += flow.flow[b];
        }
        assertArrayEquals(new long[flow.size()], net, "power is made or lost at a link");
        assertEquals(total, taken);
        assertEquals(total, given);
    }

    private static void gets(BeamFlow flow, long total, long... given) {
        assertEquals(total, flow.solve());
        assertArrayEquals(given, flow.given);
        sound(flow, total);
    }

    @Test
    void oneSendLinkSharesEvenlyAndAFullOneLeavesItsShareToTheOthers() {
        BeamFlow flow = net(4, CAP, 0, 1, 0, 2, 0, 3);
        flow.supply[0] = 9_000;
        Arrays.fill(flow.demand, 1, 4, 50_000);
        gets(flow, 9_000, 0, 3_000, 3_000, 3_000);
        flow.demand[2] = 500;
        gets(flow, 9_000, 0, 4_250, 500, 4_250);
        // An amount that does not divide: the odd ones are handed out, and none is lost.
        flow.supply[0] = 10_000;
        flow.demand[2] = 50_000;
        assertEquals(10_000, flow.solve());
        assertTrue(Arrays.stream(flow.given).skip(1).allMatch(share -> share == 3_333 || share == 3_334), Arrays.toString(flow.given));
        sound(flow, 10_000);
    }

    @Test
    void inALineTheFirstMachineIsFilledBeforeTheSecond() {
        BeamFlow line = net(4, CAP, 0, 1, 1, 2, 2, 3);
        line.supply[0] = 9_000;
        Arrays.fill(line.demand, 1, 4, 50_000);
        gets(line, 9_000, 0, 9_000, 0, 0);
        line.demand[1] = 4_000;
        gets(line, 9_000, 0, 4_000, 5_000, 0);
        assertArrayEquals(new long[] {9_000, 5_000, 0}, line.flow);
        // Full ones on the way let all of it through, and with all full nothing leaves the generator.
        line.demand[1] = 0;
        line.demand[2] = 1_000;
        gets(line, 9_000, 0, 0, 1_000, 8_000);
        Arrays.fill(line.demand, 0);
        gets(line, 0, 0, 0, 0, 0);
        assertArrayEquals(new long[3], line.flow);
    }

    @Test
    void whereALinePartsItSplitsEvenlyAndAFullBranchLeavesItsShareToTheOther() {
        // A Send link, the first machine, and behind it two branches. The second of them goes on to one more.
        BeamFlow flow = net(5, CAP, 0, 1, 1, 2, 1, 3, 3, 4);
        flow.supply[0] = 9_000;
        Arrays.fill(flow.demand, 1, 5, 50_000);
        flow.demand[1] = 1_000;
        gets(flow, 9_000, 0, 1_000, 4_000, 4_000, 0);
        // A branch counts as one, however many hang on it.
        flow.demand[3] = 1_500;
        gets(flow, 9_000, 0, 1_000, 4_000, 1_500, 2_500);
        // What a branch cannot use all the way down goes to the other.
        flow.demand[4] = 500;
        gets(flow, 9_000, 0, 1_000, 6_000, 1_500, 500);
    }

    /** What the player asked for: A beams to B, and B on to C, which sends from a machine of its own. */
    @Test
    void aReceiveLinkThatBeamsToASendLinkHelpsIt() {
        // 0: A, sends. 1: B, receives. 2: C, sends. 3 and 4: the links C beams to.
        BeamFlow flow = net(5, CAP, 0, 1, 1, 2, 2, 3, 2, 4);
        flow.supply[0] = 9_000;
        flow.supply[2] = 2_000;
        flow.demand[1] = 1_000;
        flow.demand[3] = 50_000;
        flow.demand[4] = 50_000;
        gets(flow, 11_000, 0, 1_000, 0, 5_000, 5_000);
        assertArrayEquals(new long[] {9_000, 8_000, 5_000, 5_000}, flow.flow);
        // Without A, the links of C get what C has. The machine at B gets nothing: no beam goes that way.
        flow.supply[0] = 0;
        gets(flow, 2_000, 0, 0, 0, 1_000, 1_000);
        // Its own power and what comes over the beam share the limit of each beam from C.
        flow.supply[0] = 50_000;
        flow.supply[2] = 50_000;
        flow.demand[1] = 0;
        gets(flow, 20_000, 0, 0, 0, 10_000, 10_000);
        assertArrayEquals(new long[] {10_000, 0, 10_000, 0, 0}, flow.taken);
    }

    @Test
    void twoLinesThatMeetInOneLinkAddUp() {
        // Two generators with a machine each on the way, both into 4, which sends on to 5.
        BeamFlow flow = net(6, CAP, 0, 2, 1, 3, 2, 4, 3, 4, 4, 5);
        flow.supply[0] = 6_000;
        flow.supply[1] = 7_000;
        flow.demand[2] = 1_000;
        flow.demand[3] = 1_000;
        flow.demand[4] = 3_000;
        flow.demand[5] = 50_000;
        gets(flow, 13_000, 0, 0, 1_000, 1_000, 3_000, 8_000);
        // The one beam on to 5 is the limit now, and both generators are asked for as much.
        flow.supply[0] = 50_000;
        flow.supply[1] = 50_000;
        Arrays.fill(flow.demand, 2, 5, 0);
        gets(flow, 10_000, 0, 0, 0, 0, 0, 10_000);
        assertArrayEquals(new long[] {5_000, 5_000, 0, 0, 0, 0}, flow.taken);
        // The same machine over two ways from one generator.
        flow = net(4, CAP, 0, 1, 0, 2, 1, 3, 2, 3);
        flow.supply[0] = 50_000;
        flow.demand[3] = 50_000;
        gets(flow, 20_000, 0, 0, 0, 20_000);
    }

    /** The second generator reaches only one of the machines. The first then gives to the other what the second can do for that one. */
    @Test
    void theOneWithAnotherWayLeavesThePowerToTheOneWithout() {
        BeamFlow flow = net(4, CAP, 0, 2, 0, 3, 1, 3);
        flow.supply[0] = 8_000;
        flow.supply[1] = 8_000;
        flow.demand[2] = 8_000;
        flow.demand[3] = 8_000;
        gets(flow, 16_000, 0, 0, 8_000, 8_000);
    }

    @Test
    void noBeamCarriesMoreThanItsLimit() {
        BeamFlow flow = net(3, CAP, 0, 1, 1, 2);
        flow.supply[0] = 80_000;
        flow.supply[1] = 80_000;
        flow.demand[2] = 1_000_000;
        gets(flow, 10_000, 0, 0, 10_000);
        assertArrayEquals(new long[] {5_000, 5_000, 0}, flow.taken);
        // A narrow beam holds back only what goes through it.
        flow = new BeamFlow(4, new int[] {0, 1, 1}, new int[] {1, 2, 3}, new long[] {100_000, 10_000, 100_000});
        flow.supply[0] = 90_000;
        Arrays.fill(flow.demand, 1, 4, 500_000);
        flow.demand[1] = 20_000;
        gets(flow, 90_000, 0, 20_000, 10_000, 60_000);
        // One with no limit left carries nothing.
        flow = net(2, 0, 0, 1);
        flow.supply[0] = 5_000;
        flow.demand[1] = 5_000;
        gets(flow, 0, 0, 0);
        flow.look();
        assertTrue(!flow.wanted(0));
    }

    @Test
    void severalGeneratorsAreAskedForEvenShares() {
        BeamFlow flow = net(4, 100_000, 0, 3, 1, 3, 2, 3);
        flow.supply[0] = 50_000;
        flow.supply[1] = 50_000;
        flow.supply[2] = 2_000;
        flow.demand[3] = 32_000;
        gets(flow, 32_000, 0, 0, 0, 32_000);
        assertArrayEquals(new long[] {15_000, 15_000, 2_000, 0}, flow.taken);
    }

    /** Power goes only the way of the beams, and a link knows whether somebody it reaches has room. */
    @Test
    void powerNeverGoesBack() {
        // 0 to machine 1 to machine 2, which 3 beams to as well. (3 is link 2 here, and the last machine link 3.)
        BeamFlow flow = net(4, CAP, 0, 1, 1, 3, 2, 3);
        flow.supply[0] = 9_000;
        flow.supply[2] = 3_000;
        flow.demand[1] = 5_000;
        flow.demand[3] = 6_000;
        gets(flow, 11_000, 0, 5_000, 0, 6_000);
        assertArrayEquals(new long[] {8_000, 0, 3_000, 0}, flow.taken);
        flow.supply[0] = 0;
        flow.supply[2] = 9_000;
        gets(flow, 6_000, 0, 0, 0, 6_000);
        flow.look();
        assertTrue(flow.wanted(0) && flow.wanted(2));
        flow.demand[3] = 0;
        flow.look();
        assertTrue(flow.wanted(0) && !flow.wanted(2), "The Send link at the end takes in power it cannot send anywhere");
        // Two that are not joined do not mix.
        flow = net(4, CAP, 0, 1, 2, 3);
        flow.supply[0] = 700;
        flow.demand[1] = 500;
        flow.demand[3] = 500;
        gets(flow, 500, 0, 500, 0, 0);
    }

    @Test
    void theOddOnesGoRoundAlsoFurtherDown() {
        BeamFlow flow = net(4, CAP, 0, 1, 0, 2, 0, 3);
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
        // Two branches, and each parts again. One Forge Energy a tick: after eight ticks each of the four has had two.
        flow = net(8, CAP, 0, 1, 1, 2, 1, 3, 2, 4, 2, 5, 3, 6, 3, 7);
        sum = new long[8];
        for (int tick = 0; tick < 8; tick++) {
            flow.supply[0] = 1;
            Arrays.fill(flow.demand, 4, 8, 1_000);
            assertEquals(1, flow.solve());
            for (int i = 0; i < 8; i++) {
                sum[i] += flow.given[i];
            }
        }
        assertArrayEquals(new long[] {0, 0, 0, 0, 2, 2, 2, 2}, sum);
    }

    @Test
    void sharingGivesEachItsPartAndLosesNothing() {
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

    /** On many small networks: nothing made or lost, as much moved as can be at all, and nothing sent on past a block that has room. */
    @Test
    void onAnyNetworkItMovesAllThatCanBeMovedAndKeepsTheOrder() {
        Random random = new Random(20261227L);
        for (int round = 0; round < 20_000; round++) {
            int size = 1 + random.nextInt(9);
            boolean tree = round % 2 == 0;
            int[] from = new int[size * size];
            int[] to = new int[size * size];
            long[] cap = new long[size * size];
            int beams = 0;
            for (int i = 1; i < size; i++) {
                int parent = tree ? random.nextInt(i) : -1;
                for (int k = 0; k < i; k++) {
                    if (tree ? k == parent : random.nextInt(3) == 0) {
                        from[beams] = k;
                        to[beams] = i;
                        cap[beams++] = random.nextInt(8) == 0 ? 0 : 1 + random.nextInt(40);
                    }
                }
            }
            BeamFlow flow = new BeamFlow(size, Arrays.copyOf(from, beams), Arrays.copyOf(to, beams), Arrays.copyOf(cap, beams));
            for (int i = 0; i < size; i++) {
                boolean gives = tree ? i == 0 : random.nextBoolean();
                flow.supply[i] = gives && random.nextInt(5) > 0 ? random.nextInt(60) : 0;
                flow.demand[i] = !gives && random.nextInt(4) > 0 ? random.nextInt(50) : 0;
            }
            long total = flow.solve();
            String what = "round " + round + ": " + Arrays.toString(Arrays.copyOf(from, beams)) + " to " + Arrays.toString(Arrays.copyOf(to, beams)) + " " + Arrays.toString(Arrays.copyOf(cap, beams))
                    + " supply " + Arrays.toString(flow.supply) + " demand " + Arrays.toString(flow.demand) + " given " + Arrays.toString(flow.given) + " flow " + Arrays.toString(flow.flow);
            sound(flow, total);
            assertEquals(most(flow), total, what);
            for (int b = 0; b < beams; b++) {
                assertTrue(flow.flow[b] == 0 || flow.given[from[b]] == flow.demand[from[b]], "power went on before the block was full, " + what);
                for (int c = 0; c < beams && tree; c++) {
                    if (from[c] == from[b] && flow.flow[b] < flow.flow[c] - 1) {
                        assertTrue(flow.flow[b] == cap[b] || !canTake(flow, to[b]), "beam " + b + " got less than beam " + c + " and had room, " + what);
                    }
                }
            }
        }
    }

    /** Whether more power that came to {@code entry} would find a place there or further on. */
    private static boolean canTake(BeamFlow flow, int entry) {
        if (flow.given[entry] < flow.demand[entry]) {
            return true;
        }
        for (int b = 0; b < flow.beams(); b++) {
            if (flow.from(b) == entry && flow.flow[b] < flow.cap(b) && canTake(flow, flow.to(b))) {
                return true;
            }
        }
        return false;
    }

    /** The most that can be moved, found the slow way: one more path at a time. */
    private static long most(BeamFlow flow) {
        int size = flow.size();
        int from = size;
        int to = size + 1;
        long[][] left = new long[size + 2][size + 2];
        for (int i = 0; i < size; i++) {
            left[from][i] = flow.supply[i];
            left[i][to] = flow.demand[i];
        }
        for (int b = 0; b < flow.beams(); b++) {
            left[flow.from(b)][flow.to(b)] += flow.cap(b);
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

    /** Two thousand links, with generators all along a chain and lines that meet: the sums of a tick stay cheap. The bound is generous. */
    @Test
    void twoThousandLinksAreWorkedOutFast() {
        for (int meet = 0; meet < 2; meet++) {
            int size = 2_000;
            int[] beams = new int[2 * (size - 1) + (meet == 0 ? 0 : 2 * (size / 4 - 1))];
            int at = 0;
            for (int i = 1; i < size; i++) {
                // A long chain, with three machines on each link of it. Where lines meet, each group's last machine beams on to the next link too.
                beams[at++] = i % 4 == 0 ? i - 4 : i - i % 4;
                beams[at++] = i;
            }
            for (int i = 4; meet > 0 && i < size; i += 4) {
                beams[at++] = i - 1;
                beams[at++] = i;
            }
            BeamFlow flow = net(size, 500_000, beams);
            Random random = new Random(7L);
            long worst = 0;
            long sum = 0;
            int rounds = 600;
            for (int round = 0; round < rounds; round++) {
                for (int i = 0; i < size; i++) {
                    flow.supply[i] = i % 4 == 0 ? 20_000 + random.nextInt(5_000) : 0;
                    flow.demand[i] = i % 4 == 0 ? 0 : random.nextInt(30_000);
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
            System.out.println("BeamFlow, 2,000 links" + (meet == 0 ? "" : " with lines that meet") + ": " + average + " us on average, " + worst / 1_000 + " us at worst");
            assertTrue(average < 4_000, "2,000 links took " + average + " microseconds on average");
        }
    }
}
