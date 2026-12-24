package com.wrights.block;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GrowerClickTest {
    @Test
    void onlyWhatOneCrystalMissesGoesIn() {
        assertEquals(4, GrowerClick.insert(64, 0, 4));
        assertEquals(1, GrowerClick.insert(64, 3, 4));
        assertEquals(2, GrowerClick.insert(2, 0, 4));
        assertEquals(0, GrowerClick.insert(64, 4, 4));
        assertEquals(0, GrowerClick.insert(64, 9, 4));
        assertEquals(0, GrowerClick.insert(0, 0, 4));
    }

    @Test
    void theHandDecidesWhatAClickDoes() {
        assertEquals(GrowerClick.INSERT, GrowerClick.of(2, false, true));
        assertEquals(GrowerClick.TAKE, GrowerClick.of(0, true, true));
        assertEquals(GrowerClick.OPEN, GrowerClick.of(0, true, false));
        assertEquals(GrowerClick.OPEN, GrowerClick.of(0, false, true));
    }

    @Test
    void theStagesAreAQuarterEach() {
        int[][] expected = {{0, 0}, {1499, 0}, {1500, 1}, {2999, 1}, {3000, 2}, {4500, 3}, {5999, 3}, {6000, 4}};
        for (int[] each : expected) {
            assertEquals(each[1], CrystalDisplay.stageAt(each[0], 6000), "At " + each[0]);
        }
        var almost = new CrystalDisplay(CrystalGrowth.State.GROWING, false, 5999, 6000, 0);
        assertEquals(3, almost.stage(500), "Finished only when the server says so");
        assertEquals(1, new CrystalDisplay(CrystalGrowth.State.NO_POWER, false, 1500, 6000, 0).stage(9000), "It does not grow without power");
        assertEquals(CrystalDisplay.EMPTY, CrystalDisplay.NONE.stage(100));
    }

    @Test
    void missingIngredientsArePacked() {
        var display = new CrystalDisplay(CrystalGrowth.State.MISSING, false, 0, 6000, CrystalDisplay.packMissing(new int[] {4, 1, 2}));
        assertEquals("4 1 2", display.missing(0) + " " + display.missing(1) + " " + display.missing(2));
    }

    @Test
    void theComparatorFollowsTheStages() {
        int[] expected = {0, 1, 5, 9, 13, 15};
        for (int stage = -1; stage <= CrystalDisplay.FINISHED; stage++) {
            assertEquals(expected[stage + 1], CrystalDisplay.signal(stage));
        }
    }

    @Test
    void everyStageOfACrystalIsHeardOnce() {
        // What a client sees: it counts ahead, is set back over a border, finishes, and the crystal is taken.
        int[][] seen = {{-1, 0}, {0, 0}, {0, 900}, {1, 1500}, {0, 1490}, {1, 1500}, {2, 3000}, {3, 4500}, {4, 0}, {4, 700}, {0, 800}, {1, 1500}};
        var heard = new StringBuilder();
        int highest = -1;
        for (int[] look : seen) {
            if (CrystalDisplay.newStage(highest, look[0])) {
                heard.append(look[0]);
            }
            highest = CrystalDisplay.highest(highest, look[0], look[1]);
        }
        assertEquals("12341", heard.toString());
    }
}
