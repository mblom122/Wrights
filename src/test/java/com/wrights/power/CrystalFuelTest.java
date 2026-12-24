package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

class CrystalFuelTest {
    @Test
    void aBlockGivesFourTimesAShard() {
        assertEquals(1_200_000, CrystalFuel.energy(1, 1_200_000));
        assertEquals(4_800_000, CrystalFuel.energy(4, 1_200_000));
        assertEquals(0, CrystalFuel.energy(0, 60_000));
        assertEquals(Integer.MAX_VALUE, CrystalFuel.energy(64, 1_000_000_000));
    }

    @Test
    void aShardLastsThirtySecondsWithAndWithoutOverdrive() {
        assertEquals(30.0F, CrystalFuel.seconds(1_200_000, 2_000));
        assertEquals(30.0F, CrystalFuel.seconds(2_400_000, 4_000));
        assertEquals(0.0F, CrystalFuel.seconds(60_000, 0));
    }

    @Test
    void aShardBurnsToItsFullWorthAndNotOneTickLonger() {
        int left = 0;
        int made = 0;
        int shards = 1;
        int ticks = 0;
        for (int tick = 0; tick < 700; tick++) {
            CoalBurn.Step step = CoalBurn.tick(left, shards, 1_200_000, 2_000, 1_000_000);
            if (step.lit()) {
                shards--;
            }
            left = step.left();
            made += step.made();
            ticks += step.made() > 0 ? 1 : 0;
        }
        assertEquals(1_200_000, made);
        assertEquals(600, ticks);
        assertEquals(0, shards);
    }

    @Test
    void nothingIsLitWhileThereIsNoRoom() {
        CoalBurn.Step step = CoalBurn.tick(0, 5, 60_000, 2_000, 0);
        assertFalse(step.lit());
        assertEquals(0, step.made());
        assertTrue(CoalBurn.tick(0, 5, 60_000, 2_000, 1).lit());
    }

    @Test
    void itsBufferIsTenSecondsOfWhatItMakes() {
        assertEquals(400_000, SolarMath.capacity(2_000, 10));
        assertEquals(800_000, SolarMath.capacity(4_000, 10));
    }

    @Test
    void theTwoProjectsAreInThePowerSliceInTheirAges() {
        assertEquals("crystal_generator", ResearchNode.CRYSTAL_GENERATOR.id());
        assertEquals("resonance_overdrive", ResearchNode.RESONANCE_OVERDRIVE.id());
        assertEquals(Branch.POWER, ResearchNode.CRYSTAL_GENERATOR.branch());
        assertEquals(Branch.POWER, ResearchNode.RESONANCE_OVERDRIVE.branch());
        assertEquals(4, ResearchNode.CRYSTAL_GENERATOR.age());
        assertEquals(5, ResearchNode.RESONANCE_OVERDRIVE.age());
        // Its recipe takes a Tempest Power Core, so the project that opens that core comes first.
        assertEquals(java.util.List.of(ResearchNode.ADVANCED_ASSEMBLER, ResearchNode.CORE_TEMPEST), ResearchNode.CRYSTAL_GENERATOR.needs());
        assertEquals(java.util.List.of(ResearchNode.CRYSTAL_GENERATOR), ResearchNode.RESONANCE_OVERDRIVE.needs());
    }
}
