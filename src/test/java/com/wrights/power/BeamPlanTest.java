package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** Which beams a network uses, and that none of them is part of a ring. */
class BeamPlanTest {
    /** Beams as pairs: from, to. */
    private static BeamPlan plan(String kind, int... beams) {
        boolean[] send = new boolean[kind.length()];
        for (int i = 0; i < send.length; i++) {
            send[i] = kind.charAt(i) == 'S';
        }
        int[] from = new int[beams.length / 2];
        int[] to = new int[beams.length / 2];
        for (int b = 0; b < from.length; b++) {
            from[b] = beams[2 * b];
            to[b] = beams[2 * b + 1];
        }
        BeamPlan plan = new BeamPlan(send, from, to);
        sound(plan, send, from, to);
        return plan;
    }

    private static void sound(BeamPlan plan, boolean[] send, int[] from, int[] to) {
        int size = send.length;
        boolean[] seen = new boolean[size];
        for (int place = 0; place < size; place++) {
            int link = plan.order[place];
            assertFalse(seen[link], "link " + link + " is there twice");
            seen[link] = true;
            assertEquals(plan.parent[place] < 0, plan.beam[place] < 0);
            if (plan.parent[place] < 0) {
                assertFalse(plan.onward[place]);
                continue;
            }
            // Each hangs on one before it, so there is no ring.
            assertTrue(plan.parent[place] < place);
            int under = plan.order[plan.parent[place]];
            int beam = plan.beam[place];
            assertTrue(from[beam] == under && to[beam] == link || from[beam] == link && to[beam] == under, "beam " + beam + " does not join " + under + " and " + link);
            assertEquals(!send[from[beam]], plan.onward[place]);
            assertTrue(!plan.onward[place] || from[beam] == under, "a beam of a Receive link goes the wrong way");
        }
    }

    /** What the machine on each link gets in a tick, from generators that give 1,000 each. */
    private static long[] shares(String kind, long[] room, int... beams) {
        BeamPlan plan = plan(kind, beams);
        int size = kind.length();
        boolean[] source = new boolean[size];
        boolean[] sink = new boolean[size];
        long[] cap = new long[size];
        Arrays.fill(cap, 10_000);
        for (int place = 0; place < size; place++) {
            source[place] = kind.charAt(plan.order[place]) == 'S';
            sink[place] = !source[place];
        }
        BeamTree tree = new BeamTree(plan.parent, cap, plan.onward, source, sink);
        for (int place = 0; place < size; place++) {
            tree.supply[place] = source[place] ? 1_000 : 0;
            tree.demand[place] = room[plan.order[place]];
        }
        long total = tree.solve();
        long[] got = new long[size];
        for (int place = 0; place < size; place++) {
            got[plan.order[place]] = tree.given[place];
        }
        assertEquals(total, Arrays.stream(got).sum());
        assertTrue(total <= 1_000L * kind.chars().filter(c -> c == 'S').count(), "power was made");
        return got;
    }

    @Test
    void aLineAndASplit() {
        long[] room = {0, 600, 600, 600};
        assertArrayEquals(new long[] {0, 600, 400, 0}, shares("SRRR", room, 0, 1, 1, 2, 2, 3));
        assertArrayEquals(new long[] {0, 600, 200, 200}, shares("SRRR", room, 0, 1, 1, 2, 1, 3));
        // The number a link has does not matter, only how they are joined.
        assertArrayEquals(new long[] {600, 400, 0, 0}, shares("RRSR", new long[] {600, 600, 0, 600}, 2, 0, 0, 1, 1, 3));
    }

    /** Receive links joined in a ring: the way in from the Send link is found, and the beam that closes the ring rests. */
    @Test
    void aRingOfReceiveLinksIsALine() {
        long[] room = {0, 600, 600, 600};
        assertArrayEquals(new long[] {0, 600, 400, 0}, shares("SRRR", room, 0, 1, 1, 2, 2, 3, 3, 1));
        // The same when the beam that closes it was joined first.
        assertArrayEquals(new long[] {0, 600, 400, 0}, shares("SRRR", room, 3, 1, 0, 1, 1, 2, 2, 3));
        // Two that send to each other, and nobody that gives anything.
        assertArrayEquals(new long[] {0, 0}, shares("RR", new long[] {600, 600}, 0, 1, 1, 0));
    }

    @Test
    void aSecondWayToTheSameLinkRests() {
        // Split in two that come together again: the last one hangs on the first of them.
        long[] room = {0, 100, 100, 5_000};
        assertArrayEquals(new long[] {0, 100, 100, 800}, shares("SRRR", room, 0, 1, 0, 2, 1, 3, 2, 3));
        // Straight from the Send link and over another: the Send link's own beam is the one that counts.
        assertArrayEquals(new long[] {0, 500, 500}, shares("SRR", new long[] {0, 5_000, 5_000}, 0, 1, 1, 2, 0, 2));
    }

    @Test
    void twoSendLinksIntoOneReceiveLinkBothCount() {
        assertArrayEquals(new long[] {0, 0, 1_500, 500}, shares("SSRR", new long[] {0, 0, 1_500, 5_000}, 0, 2, 1, 2, 2, 3));
    }

    /** One without power that was joined first does not take the place of one that has it. */
    @Test
    void theOneWithPowerFeeds() {
        assertArrayEquals(new long[] {0, 100, 900, 0}, shares("RRRS", new long[] {5_000, 100, 5_000, 0}, 0, 2, 1, 2, 3, 1));
    }

    @Test
    void ringsOverSendLinksThatAReceiveLinkFeeds() {
        // Two groups that feed each other: one of the two ways rests, and both get power.
        long[] got = shares("SRSR", new long[] {0, 5_000, 0, 5_000}, 0, 1, 2, 3, 1, 2, 3, 0);
        assertArrayEquals(new long[] {0, 1_000, 0, 1_000}, got);
    }

    @Test
    void onAnyLinksItIsSoundAndPowerReachesAllItCan() {
        Random random = new Random(20261227L);
        for (int round = 0; round < 5_000; round++) {
            int size = 1 + random.nextInt(9);
            StringBuilder kind = new StringBuilder();
            for (int i = 0; i < size; i++) {
                kind.append("SRR".charAt(random.nextInt(3)));
            }
            int[] beams = new int[2 * random.nextInt(2 * size)];
            int made = 0;
            for (int b = 0; b < beams.length / 2; b++) {
                int from = random.nextInt(size);
                int to = random.nextInt(size);
                if (from != to) {
                    beams[made++] = from;
                    beams[made++] = to;
                }
            }
            beams = Arrays.copyOf(beams, made);
            BeamPlan plan = plan(kind.toString(), beams);
            // Every link that power can come to at all is in a tree that has a Send link.
            boolean[] reached = new boolean[size];
            for (int i = 0; i < size; i++) {
                reached[i] = kind.charAt(i) == 'S';
            }
            for (int again = 0; again < size; again++) {
                for (int b = 0; b < made; b += 2) {
                    reached[beams[b + 1]] |= reached[beams[b]];
                    reached[beams[b]] |= kind.charAt(beams[b]) == 'S' && reached[beams[b + 1]];
                }
            }
            boolean[] gives = new boolean[size];
            int[] root = new int[size];
            for (int place = 0; place < size; place++) {
                root[place] = plan.parent[place] < 0 ? place : root[plan.parent[place]];
                gives[root[place]] |= kind.charAt(plan.order[place]) == 'S';
            }
            for (int place = 0; place < size; place++) {
                assertTrue(!reached[plan.order[place]] || gives[root[place]], "round " + round + ": " + kind + " " + Arrays.toString(beams) + " leaves link " + plan.order[place] + " without");
            }
        }
    }
}
