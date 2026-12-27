package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.menu.CoalGeneratorMenu;
import com.wrights.menu.CrystalGeneratorMenu;
import com.wrights.menu.GeneratorMenu;
import com.wrights.menu.SolarPanelMenu;

/** Where things are in the windows of the machines that make power, and what a piece is worth when its rate changes. */
class GeneratorWindowTest {
    private record Box(String name, int x, int y, int w, int h) {
        boolean meets(Box other) {
            return x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h;
        }
    }

    private static Box slot(String name, int x, int y) {
        return new Box(name, x - 1, y - 1, 18, 18);
    }

    private static Box inventory(int y) {
        return new Box("inventory", GeneratorMenu.INV_X - 1, y - 1, 9 * 18, GeneratorMenu.HOTBAR_DOWN + 18);
    }

    private static void apart(int height, List<Box> all) {
        for (Box box : all) {
            assertTrue(box.x >= 4 && box.y >= 4 && box.x + box.w <= GeneratorMenu.WIDTH - 4 && box.y + box.h <= height - 4, box + " is over the edge");
            for (Box other : all) {
                assertTrue(box == other || !box.meets(other), box + " lies over " + other);
            }
        }
    }

    @Test
    void nothingOverlapsWhereSomethingBurns() {
        for (boolean core : new boolean[] {false, true}) {
            int right = core ? GeneratorMenu.RIGHT_X - 6 : GeneratorMenu.WIDTH - 9;
            List<Box> all = new java.util.ArrayList<>(List.of(new Box("title", 9, 8, 160, 9), slot("fuel", CoalGeneratorMenu.FUEL_X, CoalGeneratorMenu.FUEL_Y),
                    new Box("rate and bar", CoalGeneratorMenu.FUEL_X + 24, CoalGeneratorMenu.FUEL_Y, right - CoalGeneratorMenu.FUEL_X - 24, 16),
                    new Box("status", 9, CoalGeneratorMenu.FUEL_Y + StatusRoom.FIRST_LINE, 160, StatusRoom.LINES * StatusRoom.LINE_HEIGHT),
                    new Box("stored", 9, CoalGeneratorMenu.POWER_Y, StatusRoom.BESIDE_SLOT, 14),
                    new Box("level", 9, CoalGeneratorMenu.POWER_Y + StatusRoom.UNDER_BAR, StatusRoom.BESIDE_SLOT, 8),
                    slot("charging", GeneratorMenu.RIGHT_X, CoalGeneratorMenu.CHARGE_Y), inventory(CoalGeneratorMenu.INV_Y)));
            if (core) {
                all.add(slot("core", GeneratorMenu.RIGHT_X, CrystalGeneratorMenu.CORE_Y));
            }
            apart(CoalGeneratorMenu.HEIGHT, all);
        }
    }

    @Test
    void nothingOverlapsInASolarPanel() {
        apart(SolarPanelMenu.HEIGHT, List.of(new Box("title", 9, 8, 160, 9), new Box("status", 9, SolarPanelMenu.STATUS_Y, 160, StatusRoom.LINES * StatusRoom.LINE_HEIGHT),
                new Box("stored", 9, SolarPanelMenu.POWER_Y, StatusRoom.BESIDE_SLOT, 14), slot("charging", GeneratorMenu.RIGHT_X, SolarPanelMenu.CHARGE_Y),
                inventory(SolarPanelMenu.INV_Y)));
    }

    @Test
    void aPieceKeepsItsTimeWhenItsRateChanges() {
        assertEquals(5_000, CrystalLevels.atRate(1_000, 100, 500));
        assertEquals(1_000, CrystalLevels.atRate(5_000, 500, 100));
        assertEquals(1_234, CrystalLevels.atRate(1_234, 500, 500));
        // A rate that is switched off changes nothing.
        assertEquals(1_234, CrystalLevels.atRate(1_234, 0, 500));
        assertEquals(1_234, CrystalLevels.atRate(1_234, 500, 0));
        assertEquals(0, CrystalLevels.atRate(0, 500, 100));
        // In and out again never makes more, also with the largest numbers the settings allow.
        long most = 1_000_000_000L * 72_000L;
        for (long left : new long[] {1, 499, 1_200_000_001L, most}) {
            long back = CrystalLevels.atRate(CrystalLevels.atRate(left, 1_000_000_000, 7), 7, 1_000_000_000);
            assertTrue(back >= 0 && back <= left, left + " became " + back);
        }
    }
}
