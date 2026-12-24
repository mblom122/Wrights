package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.wrights.power.SolarMath.Sun;
import com.wrights.research.ResearchNode;

class SolarMathTest {
    @Test
    void daylightUnderOpenSkyIsFullSun() {
        assertEquals(Sun.FULL, SolarMath.sun(true, true, true, false));
    }

    @Test
    void rainAndThunderHalveIt() {
        assertEquals(Sun.HALF, SolarMath.sun(true, true, true, true));
    }

    @Test
    void nightARoofOrADimensionWithoutSkyGiveNothing() {
        assertEquals(Sun.NONE, SolarMath.sun(true, false, true, false));
        assertEquals(Sun.NONE, SolarMath.sun(true, true, false, false));
        assertEquals(Sun.NONE, SolarMath.sun(false, true, true, false));
        assertEquals(Sun.NONE, SolarMath.sun(true, false, true, true));
    }

    @Test
    void thePanelsMakeTheirStandardRatesInFullSun() {
        int[] rates = {10, 25, 60, 150, 400};
        for (SolarTier tier : SolarTier.values()) {
            assertEquals(rates[tier.ordinal()], tier.standard);
            assertEquals(tier.standard, SolarMath.made(tier.standard, Sun.FULL, 7, 1_000_000));
            assertEquals(0, SolarMath.made(tier.standard, Sun.NONE, 7, 1_000_000));
        }
    }

    @Test
    void twoTicksOfRainMakeOneTickOfSunAlsoForAnOddRate() {
        for (int rate : new int[] {1, 10, 25, 60, 151, 400}) {
            for (long tick = 0; tick < 4; tick++) {
                int two = SolarMath.made(rate, Sun.HALF, tick, 1_000_000) + SolarMath.made(rate, Sun.HALF, tick + 1, 1_000_000);
                assertEquals(rate, two, "rate " + rate + " from tick " + tick);
            }
        }
    }

    @Test
    void itMakesNoMoreThanThereIsRoomFor() {
        assertEquals(3, SolarMath.made(400, Sun.FULL, 0, 3));
        assertEquals(0, SolarMath.made(400, Sun.FULL, 0, 0));
        assertEquals(0, SolarMath.made(0, Sun.FULL, 0, 100));
    }

    @Test
    void theBufferIsSoManySecondsOfFullSun() {
        assertEquals(2_000, SolarMath.capacity(10, 10));
        assertEquals(80_000, SolarMath.capacity(400, 10));
        assertEquals(400, SolarMath.capacity(400, 0), "without a buffer it still holds the tick it makes");
        assertEquals(1, SolarMath.capacity(0, 10));
        assertEquals(Integer.MAX_VALUE, SolarMath.capacity(1_000_000, 3_600));
    }

    @Test
    void eachPanelHasTheAgeOfItsProject() {
        assertEquals("scout_solar_panel", SolarTier.SCOUT.id());
        assertEquals(1, ResearchNode.SOLAR.age());
        ResearchNode[] projects = {ResearchNode.RANGER_SOLAR_PANEL, ResearchNode.VECTOR_SOLAR_PANEL, ResearchNode.TEMPEST_SOLAR_PANEL, ResearchNode.APEX_SOLAR_PANEL};
        for (int i = 0; i < projects.length; i++) {
            SolarTier tier = SolarTier.values()[i + 1];
            assertEquals(tier.id(), projects[i].id());
            assertEquals(tier.age(), projects[i].age());
            assertEquals(i == 0 ? ResearchNode.SOLAR : projects[i - 1], projects[i].needs().getFirst());
        }
    }
}
