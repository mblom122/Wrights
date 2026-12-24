package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GrowerTimingTest {
    private static final float NEAR = 0.0001F;

    @Test
    void thePulseLeavesWhenTheLightIsAtTheTop() {
        assertEquals(1.0F, GrowerTiming.strip(GrowerTiming.CHARGE - 0.0001F), 0.001F);
        assertEquals(-1.0F, GrowerTiming.pulse(GrowerTiming.CHARGE - 0.0001F), NEAR);
        assertEquals(-1.0F, GrowerTiming.strip(GrowerTiming.CHARGE), NEAR);
        assertEquals(0.0F, GrowerTiming.pulse(GrowerTiming.CHARGE), NEAR);
        assertEquals(1.0F, GrowerTiming.emitter(GrowerTiming.CHARGE), NEAR);
        assertEquals(0.0F, GrowerTiming.emitter(GrowerTiming.CHARGE / 2), NEAR);
    }

    @Test
    void theCrystalGlowsWhenThePulseArrives() {
        float arrives = GrowerTiming.CHARGE + GrowerTiming.SHOT;
        assertEquals(1.0F, GrowerTiming.pulse(arrives - 0.0001F), 0.001F);
        assertEquals(0.0F, GrowerTiming.hit(arrives - 0.0001F), NEAR);
        assertEquals(1.0F, GrowerTiming.hit(arrives), NEAR);
        assertEquals(0.0F, GrowerTiming.hit(GrowerTiming.ROUND), NEAR);
    }

    @Test
    void sparksFlyFromWhenThePulseArrivesUntilTheNextRound() {
        float arrives = GrowerTiming.CHARGE + GrowerTiming.SHOT;
        assertEquals(-1.0F, GrowerTiming.spark(arrives - 0.0001F), NEAR);
        assertEquals(0.0F, GrowerTiming.spark(arrives), NEAR);
        assertEquals(0.5F, GrowerTiming.spark(arrives + 5), NEAR);
        assertEquals(-1.0F, GrowerTiming.spark(GrowerTiming.ROUND - 1), NEAR);
        // One shot keeps its number until the arm starts over.
        assertEquals(GrowerTiming.round(1_000_010, 1), GrowerTiming.round(1_000_049.5, 1));
        assertEquals(GrowerTiming.round(1_000_010, 1) + 1, GrowerTiming.round(1_000_050, 1));
    }

    @Test
    void theArmsAreAQuarterRoundApart() {
        for (double now : new double[] {0, 7.25, 1_000_003.5}) {
            for (int arm = 1; arm < GrowerTiming.ARMS; arm++) {
                float apart = (GrowerTiming.phase(now, arm - 1) - GrowerTiming.phase(now, arm) + GrowerTiming.ROUND) % GrowerTiming.ROUND;
                assertEquals(GrowerTiming.ROUND / 4, apart, 0.001F);
            }
        }
    }

    @Test
    void theRingAnswersEveryShot() {
        for (int arm = 0; arm < GrowerTiming.ARMS; arm++) {
            double fires = GrowerTiming.CHARGE + arm * GrowerTiming.ROUND / GrowerTiming.ARMS;
            assertEquals(1.0F, GrowerTiming.ring(fires), NEAR);
            assertTrue(GrowerTiming.ring(fires + 9) < 0.01F);
        }
    }

    @Test
    void theStripsBreatheEvenly() {
        assertEquals(0.0F, GrowerTiming.breath(0, 60), NEAR);
        assertEquals(1.0F, GrowerTiming.breath(30, 60), NEAR);
        assertEquals(0.0F, GrowerTiming.breath(6000, 60), NEAR);
    }
}
