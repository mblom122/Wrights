package com.wrights.drone;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WrightEnergyTest {
    private static final int B = WrightTier.BASIC;

    @Test
    void matchedRotorAndCorePayTheBaseCostOnABasicFabricator() {
        for (int tier = WrightTier.BASIC; tier <= WrightTier.APEX; tier++) {
            assertEquals(100, WrightTier.energyPercent(tier, B, tier));
            assertEquals(75, WrightTier.energyCost(75, tier, B, tier));
        }
    }

    @Test
    void fasterRotorsDrawMore() {
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            assertTrue(WrightTier.rotorDraw(tier) > WrightTier.rotorDraw(tier - 1));
            assertTrue(WrightTier.energyCost(75, tier, B, B) > WrightTier.energyCost(75, tier - 1, B, B));
        }
        assertEquals(150, WrightTier.energyCost(75, WrightTier.APEX, B, B));
    }

    @Test
    void strongerCoresSave() {
        for (int core = WrightTier.SCOUT; core <= WrightTier.APEX; core++) {
            assertTrue(WrightTier.energyCost(250, WrightTier.VECTOR, B, core)
                    < WrightTier.energyCost(250, WrightTier.VECTOR, B, core - 1));
        }
        assertEquals(38, WrightTier.energyCost(75, B, B, WrightTier.APEX));
    }

    @Test
    void strongerFabricatorsDrawMoreAndNoCoreCoversIt() {
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            assertTrue(WrightTier.fabricatorDraw(tier) > WrightTier.fabricatorDraw(tier - 1));
            assertTrue(WrightTier.energyCost(75, B, tier, B) > WrightTier.energyCost(75, B, tier - 1, B));
            // A matched rotor and core still leave the fabricator's draw on the bill.
            assertEquals(WrightTier.fabricatorDraw(tier), WrightTier.energyPercent(tier, tier, tier));
        }
    }

    /** The default costs for a wright with the same tier in every slot. Change these on purpose, not by accident. */
    @Test
    void costTableForFullyMatchedWrights() {
        int[] place = new int[6];
        int[] mine = new int[6];
        int[] voided = new int[6];
        for (int tier = WrightTier.BASIC; tier <= WrightTier.APEX; tier++) {
            place[tier] = WrightTier.energyCost(75, tier, tier, tier);
            mine[tier] = WrightTier.energyCost(125, tier, tier, tier);
            voided[tier] = WrightTier.energyCost(250, tier, tier, tier);
        }
        assertArrayEquals(new int[] {75, 83, 94, 105, 120, 135}, place);
        assertArrayEquals(new int[] {125, 138, 157, 175, 200, 225}, mine);
        assertArrayEquals(new int[] {250, 275, 313, 350, 400, 450}, voided);
    }

    @Test
    void theCheapestAndDearestLoadouts() {
        // Basic rotor and fabricator on an Apex core: half price.
        assertEquals(50, WrightTier.energyPercent(B, B, WrightTier.APEX));
        // Apex rotor and fabricator on a Basic core: 200% x 180%.
        assertEquals(360, WrightTier.energyPercent(WrightTier.APEX, WrightTier.APEX, B));
        assertEquals(270, WrightTier.energyCost(75, WrightTier.APEX, WrightTier.APEX, B));
    }

    @Test
    void costRoundsUpAndNeverReachesZero() {
        assertEquals(1, WrightTier.energyCost(1, B, B, WrightTier.APEX));
        assertEquals(0, WrightTier.energyCost(0, WrightTier.APEX, WrightTier.APEX, B));
        assertEquals(83, WrightTier.energyCost(75, B, WrightTier.SCOUT, B));
    }
}
