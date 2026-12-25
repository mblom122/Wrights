package com.wrights.job;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.wrights.blueprint.MineLaunch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobTitlesTest {
    /** Jobs keep the names worlds have saved, and the player reads the names of the menu. */
    @Test
    void jobsAreShownWithTheNamesOfTheMenu() {
        Map.of(MineLaunch.TITLE_QUARRY, "Dig - Quarry", MineLaunch.TITLE_DIG, "Dig - Tunnel", MineLaunch.TITLE_ORES, "Dig - Mine ores", MineLaunch.TITLE_STAIRS, "Dig - Stairs",
                MineLaunch.TITLE_HARVEST, "Harvest", "Exchange - Floor", "Swap - Floor", "Mirror - Mine", "Mirror - Dig", "Shape - Ring", "Shape - Ring", "Blueprint - Mine - House", "Blueprint - Mine - House")
                .forEach((saved, shown) -> assertEquals(shown, JobTitles.shown(saved)));
        assertTrue(MineLaunch.mineTitle(MineLaunch.TITLE_QUARRY), "The saved name was changed");
    }
}
