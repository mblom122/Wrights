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

    /** With all research: all it reaches for Apex, and every step up is bigger than the last. The help says the same numbers. */
    @Test
    void everyTierDoesClearlyMoreEachTick() {
        int[] each = new int[6];
        for (int tier = WrightTier.BASIC; tier <= WrightTier.APEX; tier++) {
            each[tier] = WrightTier.actionsPerTick(tier);
        }
        assertArrayEquals(new int[] {1, 2, 4, 8, 13, 27}, each);
        assertEquals(WrightTier.operationReachCells(WrightTier.APEX) + 8, each[WrightTier.APEX]);
        String help = com.wrights.TestLang.text(net.minecraft.network.chat.Component.translatable("help.wrights.parts.p_fab"));
        assertTrue(help.contains("A Scout starts with 1, Ranger 2, Vector 4, Tempest 7 and Apex 13. Head Boost research raises that to 2, 4, 8, 13 and 27,"), help);
    }

    /** The default costs for a wright with the same tier in every slot. Change these on purpose, not by accident. */
    @Test
    void costTableForFullyMatchedWrights() {
        int[] place = new int[6];
        int[] mine = new int[6];
        int[] voided = new int[6];
        for (int tier = WrightTier.BASIC; tier <= WrightTier.APEX; tier++) {
            place[tier] = WrightTier.energyCost(75, tier, tier, tier);
            mine[tier] = WrightTier.energyCost(200, tier, tier, tier);
            voided[tier] = WrightTier.energyCost(100, tier, tier, tier);
        }
        assertArrayEquals(new int[] {75, 83, 94, 105, 120, 135}, place);
        assertArrayEquals(new int[] {200, 220, 250, 280, 320, 360}, mine);
        assertArrayEquals(new int[] {100, 110, 125, 140, 160, 180}, voided);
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
