package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.WrightsConfig;

class CoalBurnTest {
    private static final int[] PER_TICK = {40, 80, 160, 320};
    private static final int[] PER_COAL = {64_000, 80_000, 100_000, 125_000};

    @BeforeAll
    static void settings() {
        TestConfigs.fresh();
    }

    /** Burns {@code items} fuel items into a buffer that is emptied every tick. Returns {made, ticks it burned}. */
    private static long[] burnAll(int items, int fuelEnergy, int perTick) {
        int left = 0;
        long made = 0;
        long ticks = 0;
        for (int tick = 0; tick < 1_000_000; tick++) {
            CoalBurn.Step step = CoalBurn.tick(left, items, fuelEnergy, perTick, Integer.MAX_VALUE);
            items -= step.lit() ? 1 : 0;
            left = step.left();
            made += step.made();
            ticks += step.made() > 0 ? 1 : 0;
            if (step.made() == 0) {
                break;
            }
        }
        return new long[] {made, ticks};
    }

    @Test
    void theStandardNumbersAreTheOnesInTheGuide() {
        for (int level = 0; level <= CoalBurn.TOP_LEVEL; level++) {
            assertEquals(PER_TICK[level], WrightsConfig.coalGeneratorPerTick(level), "per tick at level " + level);
            assertEquals(PER_COAL[level], WrightsConfig.coalGeneratorPerCoal(level), "per coal at level " + level);
        }
        assertEquals(100_000, WrightsConfig.coalGeneratorCapacity());
        assertEquals(10_000, WrightsConfig.energyCableTransfer());
        assertTrue(WrightsConfig.hotterBurnFuelModule());
        assertEquals(PER_TICK[0], WrightsConfig.coalGeneratorPerTick(-4));
        assertEquals(PER_TICK[3], WrightsConfig.coalGeneratorPerTick(9));
    }

    @Test
    void oneCoalGivesWhatItsLevelSaysAtEveryLevel() {
        for (int level = 0; level <= CoalBurn.TOP_LEVEL; level++) {
            int fuel = CoalBurn.fuelEnergy(CoalBurn.COAL_TICKS, PER_COAL[level]);
            assertEquals(PER_COAL[level], fuel);
            long[] burned = burnAll(1, fuel, PER_TICK[level]);
            assertEquals(PER_COAL[level], burned[0], "made at level " + level);
            assertEquals((PER_COAL[level] + PER_TICK[level] - 1) / PER_TICK[level], burned[1], "ticks at level " + level);
        }
    }

    @Test
    void otherFuelsGiveByHowLongTheyBurn() {
        assertEquals(640_000, CoalBurn.fuelEnergy(16_000, 64_000), "a block of coal is ten coals");
        assertEquals(800_000, CoalBurn.fuelEnergy(20_000, 64_000), "a lava bucket");
        assertEquals(12_000, CoalBurn.fuelEnergy(300, 64_000), "a plank");
        assertEquals(4_000, CoalBurn.fuelEnergy(100, 64_000), "a stick");
        assertEquals(0, CoalBurn.fuelEnergy(0, 64_000));
        assertEquals(0, CoalBurn.fuelEnergy(-5, 64_000));
        assertEquals(Integer.MAX_VALUE, CoalBurn.fuelEnergy(Integer.MAX_VALUE, 100_000_000));
    }

    @Test
    void nothingBurnsAndNoFuelIsLitWhileThereIsNoRoom() {
        CoalBurn.Step full = CoalBurn.tick(0, 5, 64_000, 40, 0);
        assertFalse(full.lit());
        assertEquals(0, full.made());
        assertEquals(0, full.left());
        CoalBurn.Step paused = CoalBurn.tick(1_000, 5, 64_000, 40, 0);
        assertFalse(paused.lit());
        assertEquals(0, paused.made());
        assertEquals(1_000, paused.left(), "the fuel that burns keeps what it holds");
    }

    @Test
    void aTickMakesNoMoreThanFitsOrIsLeft() {
        assertEquals(new CoalBurn.Step(63_960, true, 40), CoalBurn.tick(0, 1, 64_000, 40, 1_000));
        assertEquals(new CoalBurn.Step(993, false, 7), CoalBurn.tick(1_000, 0, 0, 40, 7));
        assertEquals(new CoalBurn.Step(0, false, 25), CoalBurn.tick(25, 0, 0, 40, 1_000));
        assertEquals(new CoalBurn.Step(0, false, 0), CoalBurn.tick(0, 0, 64_000, 40, 1_000), "no fuel");
        assertEquals(new CoalBurn.Step(0, false, 0), CoalBurn.tick(0, 3, 0, 40, 1_000), "fuel that gives nothing is not lit");
        assertEquals(new CoalBurn.Step(500, false, 0), CoalBurn.tick(500, 3, 64_000, 0, 1_000), "switched off");
        assertEquals(new CoalBurn.Step(0, false, 0), CoalBurn.tick(-9, 0, 0, 40, 1_000));
    }

    /** A level that changes while fuel burns changes the speed only: the lit fuel gives what it held. */
    @Test
    void noPowerAppearsOrIsLostWhenTheLevelChangesWhileItBurns() {
        int left = 0;
        int fuel = 3;
        long made = 0;
        long lit = 0;
        for (int tick = 0; tick < 100_000; tick++) {
            int level = Math.min(CoalBurn.TOP_LEVEL, tick / 500);
            int room = tick % 7 == 0 ? 0 : tick % 5 == 0 ? 13 : 1_000_000;
            CoalBurn.Step step = CoalBurn.tick(left, fuel, PER_COAL[level], PER_TICK[level], room);
            if (step.lit()) {
                fuel--;
                lit += PER_COAL[level];
            }
            left = step.left();
            made += step.made();
            assertEquals(lit, made + left, "tick " + tick);
        }
        assertEquals(0, fuel);
        assertEquals(0, left);
        assertEquals(lit, made);
    }

    @Test
    void theLevelIsTheLastProjectOfAnUnbrokenRow() {
        assertEquals(0, CoalBurn.level(false, false, false));
        assertEquals(1, CoalBurn.level(true, false, false));
        assertEquals(2, CoalBurn.level(true, true, false));
        assertEquals(3, CoalBurn.level(true, true, true));
        assertEquals(0, CoalBurn.level(false, true, true), "a later project without the first counts for nothing");
        assertEquals(1, CoalBurn.level(true, false, true));
    }

    @Test
    void theFuelModuleGainsAsMuchAsTheGenerator() {
        for (int level = 0; level <= CoalBurn.TOP_LEVEL; level++) {
            assertEquals(PER_TICK[level], HotterBurn.moduleRate(level), "module rate at level " + level);
            int ticks = HotterBurn.moduleBurnTime(CoalBurn.COAL_TICKS, level);
            assertEquals(PER_COAL[level], (long) ticks * HotterBurn.moduleRate(level), 2L * PER_TICK[level], "one coal in the module at level " + level);
        }
        assertEquals(1_600, HotterBurn.moduleBurnTime(1_600, 0));
        assertEquals(1_000, HotterBurn.moduleBurnTime(1_600, 1));
        assertEquals(1, CoalBurn.scaledBurnTime(1, 40, 320, 64_000, 64_000), "never less than a tick");
        assertEquals(25, CoalBurn.scaledRate(25, 0, 80), "a base of nothing leaves the rate alone");
    }

    @Test
    void theSwitchKeepsTheFuelModuleAsItWas() {
        WrightsConfig.HOTTER_BURN_FUEL_MODULE.set(false);
        try {
            assertEquals(40, HotterBurn.moduleRate(3));
            assertEquals(1_600, HotterBurn.moduleBurnTime(1_600, 3));
        } finally {
            WrightsConfig.HOTTER_BURN_FUEL_MODULE.set(true);
        }
    }
}
