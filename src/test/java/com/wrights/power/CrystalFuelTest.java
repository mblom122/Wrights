package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.power.CrystalFuel.Kind;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/** The Crystal Generator's table, with the default settings: no config is loaded here. */
class CrystalFuelTest {
    @Test
    void theTableOfRatesIsTheOneAgreed() {
        int[] amethyst = {2_000, 5_000, 20_000, 100_000};
        int[] crystal = {10_000, 25_000, 100_000, 500_000};
        for (int level = 0; level <= CrystalLevels.TOP; level++) {
            assertEquals(amethyst[level], CrystalLevels.rate(Kind.SHARD, level), "shard at " + level);
            assertEquals(amethyst[level], CrystalLevels.rate(Kind.BLOCK, level), "block at " + level);
            assertEquals(crystal[level], CrystalLevels.rate(Kind.CRYSTAL, level), "crystal at " + level);
            // It holds ten seconds of what a Resonance Crystal gives at its level.
            assertEquals(200 * crystal[level], CrystalLevels.capacity(level), "buffer at " + level);
        }
        assertEquals(CrystalLevels.rate(Kind.CRYSTAL, 3), CrystalLevels.rate(Kind.CRYSTAL, 9));
        assertEquals(CrystalLevels.rate(Kind.CRYSTAL, 0), CrystalLevels.rate(Kind.CRYSTAL, -1));
    }

    @Test
    void everyFuelBurnsAsLongAtEveryLevel() {
        assertEquals(600, CrystalLevels.ticks(Kind.SHARD));
        assertEquals(2_400, CrystalLevels.ticks(Kind.BLOCK));
        assertEquals(2_400, CrystalLevels.ticks(Kind.CRYSTAL));
        for (int level = 0; level <= CrystalLevels.TOP; level++) {
            for (Kind kind : Kind.values()) {
                long worth = CrystalLevels.energy(kind, level);
                assertEquals((long) CrystalLevels.rate(kind, level) * CrystalLevels.ticks(kind), worth);
                assertEquals(CrystalLevels.ticks(kind) / 20, CrystalLevels.secondsLeft(worth, CrystalLevels.rate(kind, level)), kind + " at " + level);
            }
        }
        assertEquals(1_200_000L, CrystalLevels.energy(Kind.SHARD, 0));
        assertEquals(4_800_000L, CrystalLevels.energy(Kind.BLOCK, 0));
        assertEquals(1_200_000_000L, CrystalLevels.energy(Kind.CRYSTAL, 3));
    }

    @Test
    void whatAFuelGivesIsCountedInALong() {
        assertEquals(36_000_000_000L, CrystalLevels.energy(10_000_000, 3_600));
        assertEquals(0L, CrystalLevels.energy(-5, 600));
        assertEquals(0L, CrystalLevels.energy(2_000, -1));
        assertEquals(1_800, CrystalLevels.secondsLeft(36_000_000_000L, 1_000_000));
        assertEquals(1, CrystalLevels.secondsLeft(1, 2_000));
        assertEquals(2, CrystalLevels.secondsLeft(40_001, 2_000));
        assertEquals(0, CrystalLevels.secondsLeft(0, 2_000));
        assertEquals(0, CrystalLevels.secondsLeft(500, 0));
    }

    @Test
    void theLevelComesFromTheResearchAndThePart() {
        assertEquals(0, CrystalLevels.level(false, false, false, false));
        assertEquals(0, CrystalLevels.level(false, false, false, true));
        assertEquals(1, CrystalLevels.level(true, false, false, false));
        assertEquals(2, CrystalLevels.level(true, true, false, false));
        // The second project counts without the first: it was the only one once.
        assertEquals(2, CrystalLevels.level(false, true, false, false));
        // The third needs the part, and the part needs the third.
        assertEquals(2, CrystalLevels.level(true, true, true, false));
        assertEquals(2, CrystalLevels.level(true, true, false, true));
        assertEquals(3, CrystalLevels.level(true, true, true, true));
        assertEquals(3, CrystalLevels.level(false, true, true, true));
        // Never the third without the second, and the first alone is no more than the first.
        assertEquals(1, CrystalLevels.level(true, false, true, true));
        assertEquals(0, CrystalLevels.level(false, false, true, true));
    }

    @Test
    void aShardBurnsToItsFullWorthAndNotOneTickLonger() {
        long left = 0;
        Kind burning = null;
        long made = 0;
        int shards = 1;
        int ticks = 0;
        for (int tick = 0; tick < 700; tick++) {
            CrystalLevels.Step step = CrystalLevels.tick(left, burning, shards > 0 ? Kind.SHARD : null, 0, 1_000_000);
            if (step.lit()) {
                shards--;
            }
            left = step.left();
            burning = step.burning();
            made += step.made();
            ticks += step.made() > 0 ? 1 : 0;
        }
        assertEquals(1_200_000, made);
        assertEquals(600, ticks);
        assertEquals(0, shards);
        assertNull(burning);
    }

    @Test
    void nothingIsLitWhileThereIsNoRoom() {
        CrystalLevels.Step step = CrystalLevels.tick(0, null, Kind.CRYSTAL, 2, 0);
        assertFalse(step.lit());
        assertEquals(0, step.made());
        CrystalLevels.Step one = CrystalLevels.tick(0, null, Kind.CRYSTAL, 2, 1);
        assertTrue(one.lit());
        assertEquals(1, one.made());
        assertEquals(240_000_000L - 1, one.left());
        assertEquals(Kind.CRYSTAL, one.burning());
    }

    @Test
    void whatBurnsKeepsItsOwnRateWhateverWaitsInTheSlot() {
        // A shard that burns with a crystal waiting: amethyst's rate, and the crystal is not lit.
        CrystalLevels.Step step = CrystalLevels.tick(50_000, Kind.SHARD, Kind.CRYSTAL, 1, 10_000_000);
        assertFalse(step.lit());
        assertEquals(5_000, step.made());
        assertEquals(Kind.SHARD, step.burning());
        // Its last bit: it burns out, and the crystal is lit in the tick after.
        CrystalLevels.Step last = CrystalLevels.tick(3_000, Kind.SHARD, Kind.CRYSTAL, 1, 10_000_000);
        assertEquals(3_000, last.made());
        assertNull(last.burning());
        assertFalse(last.lit());
        CrystalLevels.Step next = CrystalLevels.tick(last.left(), last.burning(), Kind.CRYSTAL, 1, 10_000_000);
        assertTrue(next.lit());
        assertEquals(25_000, next.made());
        assertEquals(Kind.CRYSTAL, next.burning());
    }

    @Test
    void aFuelTravelsAsANumberAndIsSavedByName() {
        assertEquals(0, Kind.number(null));
        assertNull(Kind.byNumber(0));
        assertNull(Kind.byNumber(4));
        assertNull(Kind.byId("coal"));
        for (Kind kind : Kind.values()) {
            assertEquals(kind, Kind.byNumber(Kind.number(kind)));
            assertEquals(kind, Kind.byId(kind.id()));
        }
        assertTrue(Kind.SHARD.amethyst() && Kind.BLOCK.amethyst() && !Kind.CRYSTAL.amethyst());
    }

    @Test
    void largeNumbersAreWrittenShort() {
        assertEquals("400,000", CrystalText.compact(400_000));
        assertEquals("999,999", CrystalText.compact(999_999));
        assertEquals("1M", CrystalText.compact(1_000_000));
        assertEquals("2M", CrystalText.compact(2_000_000));
        assertEquals("1.2M", CrystalText.compact(1_200_000));
        assertEquals("19.99M", CrystalText.compact(19_999_999));
        assertEquals("100M", CrystalText.compact(100_000_000));
        assertEquals("1.2G", CrystalText.compact(1_200_000_000L));
        assertEquals("0", CrystalText.compact(-3));
        assertEquals("2:00", CrystalText.time(120));
        assertEquals("0:07", CrystalText.time(7));
        assertEquals("10:00", CrystalText.time(600));
    }

    @Test
    void whatStandsOnThePedestalFitsUnderTheClaws() {
        for (Kind kind : Kind.values()) {
            CrystalLook look = CrystalLook.of(kind);
            assertEquals(CrystalLook.PEDESTAL, look.foot());
            // The lasers leave the claws at 24.25 and the plasma ring is 3.75 from the middle.
            assertTrue(look.top() < 23.0F && look.half() < 3.75F, kind + " is too large");
            assertTrue(look.laserY() > look.foot() && look.laserY() < look.top() && look.laserOut() <= look.half(), kind + ": the lasers miss it");
        }
        // The small block stands on one corner: as tall as its long diagonal.
        assertEquals(CrystalLook.BLOCK_SIZE * Math.sqrt(3.0), CrystalLook.of(Kind.BLOCK).tall(), 1.0E-4);
    }

    @Test
    void theProjectsAreInThePowerSliceInTheirAges() {
        assertEquals("crystal_generator", ResearchNode.CRYSTAL_GENERATOR.id());
        assertEquals("resonance_overdrive_1", ResearchNode.RESONANCE_OVERDRIVE_1.id());
        // The second keeps the name it had when it was the only one, so those who have it keep it.
        assertEquals("resonance_overdrive", ResearchNode.RESONANCE_OVERDRIVE.id());
        assertEquals("resonance_overdrive_3", ResearchNode.RESONANCE_OVERDRIVE_3.id());
        for (ResearchNode node : List.of(ResearchNode.CRYSTAL_GENERATOR, ResearchNode.RESONANCE_OVERDRIVE_1, ResearchNode.RESONANCE_OVERDRIVE, ResearchNode.RESONANCE_OVERDRIVE_3)) {
            assertEquals(Branch.POWER, node.branch(), node.id());
        }
        assertEquals(4, ResearchNode.CRYSTAL_GENERATOR.age());
        assertEquals(4, ResearchNode.RESONANCE_OVERDRIVE_1.age());
        assertEquals(5, ResearchNode.RESONANCE_OVERDRIVE.age());
        assertEquals(5, ResearchNode.RESONANCE_OVERDRIVE_3.age());
        assertEquals(24, ResearchNode.RESONANCE_OVERDRIVE_1.samples());
        assertEquals(40, ResearchNode.RESONANCE_OVERDRIVE.samples());
        assertEquals(64, ResearchNode.RESONANCE_OVERDRIVE_3.samples());
        // Its recipe takes a Tempest Power Core, so the project that opens that core comes first.
        assertEquals(List.of(ResearchNode.ADVANCED_ASSEMBLER, ResearchNode.CORE_TEMPEST), ResearchNode.CRYSTAL_GENERATOR.needs());
        assertEquals(List.of(ResearchNode.CRYSTAL_GENERATOR), ResearchNode.RESONANCE_OVERDRIVE_1.needs());
        assertEquals(List.of(ResearchNode.RESONANCE_OVERDRIVE_1), ResearchNode.RESONANCE_OVERDRIVE.needs());
        assertEquals(List.of(ResearchNode.RESONANCE_OVERDRIVE, ResearchNode.CORE_APEX), ResearchNode.RESONANCE_OVERDRIVE_3.needs());
    }
}
