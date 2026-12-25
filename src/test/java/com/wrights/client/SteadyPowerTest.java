package com.wrights.client;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SteadyPowerTest {
    private static int changes(java.util.function.LongPredicate lacks, long until) {
        UUID wright = UUID.randomUUID();
        int changes = 0;
        boolean before = SteadyPower.lacks(wright, lacks.test(0), 0);
        for (long at = 50; at <= until; at += 50) {
            boolean now = SteadyPower.lacks(wright, lacks.test(at), at);
            changes += now != before ? 1 : 0;
            before = now;
        }
        return changes;
    }

    /** A port that only charges up goes from without power to ready once. */
    @Test
    void chargingUpChangesItOnce() {
        assertEquals(1, changes(at -> at < 1000, 10_000));
    }

    /** A weak source with a wright at work: enough for a block, and at once not again. */
    @Test
    void goingUpAndDownDoesNotFlicker() {
        assertEquals(0, changes(at -> at / 400 % 2 == 0, 20_000));
    }

    /** One that has power is ready at once, and one that loses it is told at once. */
    @Test
    void onlyComingBackTakesAWhile() {
        UUID wright = UUID.randomUUID();
        assertFalse(SteadyPower.lacks(wright, false, 0));
        assertTrue(SteadyPower.lacks(wright, true, 100));
        assertTrue(SteadyPower.lacks(wright, false, 100 + SteadyPower.WAIT - 1));
        assertFalse(SteadyPower.lacks(wright, false, 100 + SteadyPower.WAIT));
    }
}
