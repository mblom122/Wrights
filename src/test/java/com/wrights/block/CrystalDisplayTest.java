package com.wrights.block;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CrystalDisplayTest {
    @Test
    void itGrowsFromAQuarterToFullSizeBetweenTwoMessages() {
        var display = new CrystalDisplay(true, false, 0, 6000);
        assertEquals(0.25F, display.size(0), 1e-4F);
        assertEquals(0.625F, display.size(3000), 1e-4F);
        assertEquals(1.0F, display.size(6000), 1e-4F);
        assertEquals(1.0F, display.size(9000), 1e-4F, "It never gets bigger than that");
        for (int tick = 1; tick <= 6000; tick++) {
            float step = display.size(tick) - display.size(tick - 1);
            assertTrue(step >= 0 && step < 0.001F, "It jumps at " + tick);
        }
        assertEquals(0.625F, new CrystalDisplay(true, false, 1000, 6000).size(2000), 1e-4F);
    }

    @Test
    void aPausedOneStandsStillAndAFinishedOneIsFullSize() {
        assertEquals(0.625F, new CrystalDisplay(false, false, 3000, 6000).size(2000), 1e-4F);
        assertEquals(1.0F, new CrystalDisplay(true, true, 0, 6000).size(0));
        assertEquals(0.0F, new CrystalDisplay(false, false, 0, 6000).size(500));
        assertEquals(0.0F, CrystalDisplay.NONE.size(500));
    }

    @Test
    void itFitsBetweenTheTrayAndTheCeilingOfTheBay() {
        var at = LabLook.HOLO_FORGE.crystal();
        assertTrue(at.y() >= 2.85F && at.y() + 14.05F * LabLook.CRYSTAL_SCALE < 7.2F);
        assertEquals(null, LabLook.BASIC.crystal());
    }
}
