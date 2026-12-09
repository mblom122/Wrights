package com.wrights.energy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GeneratorMathTest {
    private static final int WINDOW = 20;

    @Test
    void solarNeedsDaylightAndOpenSky() {
        assertEquals(200, GeneratorMath.solar(10, WINDOW, true, true, false, 1_000));
        assertEquals(0, GeneratorMath.solar(10, WINDOW, false, true, false, 1_000));
        assertEquals(0, GeneratorMath.solar(10, WINDOW, true, false, false, 1_000));
    }

    @Test
    void rainHalvesSolar() {
        assertEquals(100, GeneratorMath.solar(10, WINDOW, true, true, true, 1_000));
    }

    @Test
    void solarStopsAtAFullBuffer() {
        assertEquals(30, GeneratorMath.solar(10, WINDOW, true, true, false, 30));
        assertEquals(0, GeneratorMath.solar(10, WINDOW, true, true, false, 0));
        assertEquals(0, GeneratorMath.solar(0, WINDOW, true, true, false, 1_000));
    }

    @Test
    void kineticPaysPerWholeBlock() {
        assertEquals(100, GeneratorMath.kinetic(4.9D, 25, 1_000));
        assertEquals(0, GeneratorMath.kinetic(0.9D, 25, 1_000));
        assertEquals(60, GeneratorMath.kinetic(4.0D, 25, 60));
        assertEquals(0, GeneratorMath.kinetic(4.0D, 0, 1_000));
        assertEquals(0, GeneratorMath.kinetic(Double.NaN, 25, 1_000));
    }

    @Test
    void aTeleportIsNotAStride() {
        assertEquals(5.0D, GeneratorMath.stride(3.0D, 0.0D, 4.0D), 1.0E-9D);
        assertEquals(0.0D, GeneratorMath.stride(300.0D, 0.0D, 0.0D), 1.0E-9D);
        assertEquals(GeneratorMath.MAX_STRIDE, GeneratorMath.stride(0.0D, GeneratorMath.MAX_STRIDE, 0.0D), 1.0E-9D);
    }

    @Test
    void aBurningItemRunsForTheWindow() {
        GeneratorMath.Burned burned = GeneratorMath.burn(1_600, 5, 1_600, 40, WINDOW, 100_000);
        assertEquals(1_580, burned.left());
        assertEquals(0, burned.lit());
        assertEquals(800, burned.gain());
    }

    @Test
    void theNextFuelItemIsLitWhenTheFireGoesOut() {
        GeneratorMath.Burned burned = GeneratorMath.burn(5, 3, 1_600, 40, WINDOW, 100_000);
        assertEquals(1, burned.lit());
        assertEquals(1_585, burned.left());
        assertEquals(800, burned.gain());
    }

    @Test
    void shortFuelLightsSeveralItemsInOneWindow() {
        // 8-tick fuel: 8 + 8 + 4 ticks fill a 20-tick window.
        GeneratorMath.Burned burned = GeneratorMath.burn(0, 10, 8, 40, WINDOW, 100_000);
        assertEquals(3, burned.lit());
        assertEquals(4, burned.left());
        assertEquals(800, burned.gain());
    }

    @Test
    void noFuelIsLitIntoAFullBuffer() {
        GeneratorMath.Burned burned = GeneratorMath.burn(0, 10, 1_600, 40, WINDOW, 0);
        assertEquals(0, burned.lit());
        assertEquals(0, burned.left());
        assertEquals(0, burned.gain());
    }

    @Test
    void theFirePausesWhenTheBufferFills() {
        // Room for 100 FE: three ticks at 40 FE top it up, and the rest of the item is kept.
        GeneratorMath.Burned burned = GeneratorMath.burn(1_000, 4, 1_600, 40, WINDOW, 100);
        assertEquals(997, burned.left());
        assertEquals(0, burned.lit());
        assertEquals(100, burned.gain());
    }

    @Test
    void theFireGoesOutWhenTheSlotIsEmpty() {
        GeneratorMath.Burned burned = GeneratorMath.burn(5, 0, 0, 40, WINDOW, 100_000);
        assertEquals(0, burned.left());
        assertEquals(0, burned.lit());
        assertEquals(200, burned.gain());
    }

    @Test
    void neverMoreFuelThanTheSlotHolds() {
        GeneratorMath.Burned burned = GeneratorMath.burn(0, 2, 5, 40, WINDOW, 100_000);
        assertEquals(2, burned.lit());
        assertEquals(0, burned.left());
        assertEquals(400, burned.gain());
    }

    @Test
    void aSwitchedOffGeneratorBurnsNothing() {
        GeneratorMath.Burned burned = GeneratorMath.burn(50, 4, 1_600, 0, WINDOW, 100_000);
        assertEquals(50, burned.left());
        assertEquals(0, burned.lit());
        assertEquals(0, burned.gain());
    }
}
