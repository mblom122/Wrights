package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** The order links are put in, and which beams are left out so that no power can go round. */
class BeamPlanTest {
    /** Link i is a Send link when {@code kind[i]} is 'S'. The beams are given as from, to, from, to... */
    private static BeamPlan plan(String kind, int... beams) {
        boolean[] gives = new boolean[kind.length()];
        for (int i = 0; i < gives.length; i++) {
            gives[i] = kind.charAt(i) == 'S';
        }
        int[] from = new int[beams.length / 2];
        int[] to = new int[beams.length / 2];
        for (int b = 0; b < from.length; b++) {
            from[b] = beams[2 * b];
            to[b] = beams[2 * b + 1];
        }
        BeamPlan plan = new BeamPlan(gives, from, to);
        int[] place = new int[gives.length];
        Arrays.fill(place, -1);
        for (int i = 0; i < gives.length; i++) {
            assertEquals(-1, place[plan.order[i]], "link " + plan.order[i] + " is there twice");
            place[plan.order[i]] = i;
        }
        for (int b = 0; b < from.length; b++) {
            assertTrue(!plan.used[b] || place[from[b]] < place[to[b]], "beam " + b + " goes back in the order");
        }
        return plan;
    }

    @Test
    void linesThatMeetAndPartKeepAllTheirBeams() {
        assertArrayEquals(new boolean[] {true, true, true, true, true}, plan("RSRSR", 1, 0, 3, 0, 0, 2, 0, 4, 2, 4).used);
    }

    @Test
    void theBeamThatLeadsBackToWhereThePowerCameInIsLeftOut() {
        // 0 to 1 to 2 to 0, with the Send link 4 into 0, and 3, which gets nothing, into 0 as well.
        BeamPlan plan = plan("RRRRS", 0, 1, 1, 2, 2, 0, 3, 0, 4, 0);
        assertArrayEquals(new boolean[] {true, true, false, true, true}, plan.used);
        // Entered at another place, another beam is the one that leads back.
        plan = plan("RRRRS", 0, 1, 1, 2, 2, 0, 3, 0, 4, 1);
        assertArrayEquals(new boolean[] {false, true, true, true, true}, plan.used);
    }

    @Test
    void aRingOfSendLinksLosesOneBeam() {
        assertArrayEquals(new boolean[] {true, true, false, true}, plan("SSSR", 0, 1, 1, 2, 2, 0, 2, 3).used);
        // Two that beam to each other.
        assertArrayEquals(new boolean[] {true, false}, plan("SS", 0, 1, 1, 0).used);
    }

    /** Whatever is joined, each beam left out closes a ring with those that are used, so none is left out for nothing. */
    @Test
    void onlyBeamsThatCloseARingAreLeftOut() {
        Random random = new Random(11L);
        for (int round = 0; round < 5_000; round++) {
            int size = 1 + random.nextInt(8);
            StringBuilder kind = new StringBuilder();
            for (int i = 0; i < size; i++) {
                kind.append(random.nextBoolean() ? 'S' : 'R');
            }
            int count = size < 2 ? 0 : random.nextInt(14);
            int[] beams = new int[2 * count];
            for (int b = 0; b < count; b++) {
                beams[2 * b] = random.nextInt(size);
                beams[2 * b + 1] = (beams[2 * b] + 1 + random.nextInt(size - 1)) % size;
            }
            BeamPlan plan = plan(kind.toString(), beams);
            boolean[][] leads = new boolean[size][size];
            for (int b = 0; b < count; b++) {
                leads[beams[2 * b]][beams[2 * b + 1]] |= plan.used[b];
            }
            for (int k = 0; k < size; k++) {
                for (int i = 0; i < size; i++) {
                    for (int j = 0; j < size; j++) {
                        leads[i][j] |= leads[i][k] && leads[k][j];
                    }
                }
            }
            for (int b = 0; b < count; b++) {
                assertTrue(plan.used[b] || leads[beams[2 * b + 1]][beams[2 * b]], "round " + round + ": beam " + b + " was left out for nothing");
            }
        }
    }

    /** A line as long as they come does not run the game out of room. */
    @Test
    void aVeryLongLine() {
        int size = 100_000;
        int[] beams = new int[2 * size - 2];
        for (int i = 0; i < size - 1; i++) {
            beams[2 * i] = i;
            beams[2 * i + 1] = i + 1;
        }
        assertEquals(size - 1, plan("S" + "R".repeat(size - 1), beams).order[size - 1]);
    }
}
