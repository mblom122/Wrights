package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FuelWaveTest {
    private static final float FOOT = 11.6F;
    private static final float TOP = 22.5F;

    @Test
    void itRisesFromTheFootToTheTop() {
        float before = FuelWave.middle(0.0F, FOOT, TOP);
        for (float phase = 0.05F; phase <= FuelWave.TRAVEL; phase += 0.05F) {
            float now = FuelWave.middle(phase, FOOT, TOP);
            assertTrue(now > before, "it must rise at " + phase);
            before = now;
        }
    }

    @Test
    void nothingOfItShowsAsItBeginsAndWhileItRests() {
        for (float phase : new float[] {0.0F, FuelWave.TRAVEL, 0.9F, 0.999F}) {
            float middle = FuelWave.middle(phase, FOOT, TOP);
            for (float height = FOOT; height <= TOP; height += 0.1F) {
                assertEquals(0.0F, FuelWave.light(height, middle), 1.0E-4F, "at " + phase + ", height " + height);
            }
        }
    }

    @Test
    void halfwayItIsBrightInTheMiddleOfTheFuelAndDarkAtItsEnds() {
        float middle = FuelWave.middle(FuelWave.TRAVEL / 2.0F, FOOT, TOP);
        assertEquals((FOOT + TOP) / 2.0F, middle, 1.0E-3F);
        assertEquals(1.0F, FuelWave.light(middle, middle), 1.0E-6F);
        assertEquals(0.0F, FuelWave.light(FOOT, middle));
        assertEquals(0.0F, FuelWave.light(TOP, middle));
        assertTrue(FuelWave.light(middle + 0.8F, middle) < 1.0F && FuelWave.light(middle + 0.8F, middle) > 0.3F);
    }

    @Test
    void itFollowsTheClockAndComesFasterUnderOverdrive() {
        assertEquals(0.0F, FuelWave.phase(0.0, false));
        assertEquals(0.5F, FuelWave.phase(FuelWave.EVERY * 3.5, false), 1.0E-5F);
        assertEquals(0.5F, FuelWave.phase(FuelWave.EVERY_OVERDRIVE * 7.5, true), 1.0E-5F);
        assertTrue(FuelWave.EVERY_OVERDRIVE < FuelWave.EVERY);
    }
}
