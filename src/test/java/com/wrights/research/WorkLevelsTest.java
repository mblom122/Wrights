package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.TestLang;
import com.wrights.drone.WrightTier;

import net.minecraft.network.chat.Component;

class WorkLevelsTest {
    private static int[] steps(int tier) {
        return java.util.stream.IntStream.rangeClosed(0, WrightTier.actionLevels(tier)).map(level -> WrightTier.actions(tier, level)).toArray();
    }

    @Test
    void everyTierHasItsSteps() {
        assertArrayEquals(new int[] {1}, steps(WrightTier.BASIC));
        assertArrayEquals(new int[] {1, 2}, steps(WrightTier.SCOUT));
        assertArrayEquals(new int[] {2, 3, 4}, steps(WrightTier.RANGER));
        assertArrayEquals(new int[] {4, 6, 8}, steps(WrightTier.VECTOR));
        assertArrayEquals(new int[] {7, 10, 13}, steps(WrightTier.TEMPEST));
        assertArrayEquals(new int[] {13, 15, 17, 19, 20, 21, 22, 23, 24, 25, 26, 27}, steps(WrightTier.APEX));
        // Three levels take it to all it reaches, and each after that adds one of the eight corners.
        for (int level = 0; level <= WrightTier.actionLevels(WrightTier.APEX); level++) {
            assertEquals(Math.max(0, level - 3), WrightTier.corners(WrightTier.APEX, WrightTier.actions(WrightTier.APEX, level)));
        }
        assertEquals(WrightTier.operationReachCells(WrightTier.APEX) + 8, WrightTier.actionsPerTick(WrightTier.APEX));
    }

    @Test
    void aBetterTierIsBetterAfterAsManyProjects() {
        for (int tier = WrightTier.RANGER; tier <= WrightTier.APEX; tier++) {
            for (int level = 0; level <= WrightTier.actionLevels(tier); level++) {
                assertTrue(WrightTier.actions(tier, level) > WrightTier.actions(tier - 1, level), tier + " after " + level);
            }
        }
        for (int tier = WrightTier.BASIC; tier < WrightTier.APEX; tier++) {
            assertTrue(WrightTier.actionLevels(tier) < WrightTier.actionLevels(WrightTier.APEX));
        }
    }

    /** Each tier has one project, in its age, with a level for each step. Its texts say the real numbers. */
    @Test
    void everyStepHasItsLevel() {
        assertEquals(null, WorkLevels.of(WrightTier.BASIC));
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            ResearchNode project = WorkLevels.of(tier);
            assertEquals(WrightTier.actionLevels(tier), project.levels());
            assertTrue(project.leveled());
            assertEquals(tier, project.age());
            assertEquals(tier, project.tier());
            assertEquals(tier == WrightTier.SCOUT ? List.of() : List.of(ResearchNode.partTier(ResearchNode.Group.FABRICATOR, tier)), project.needs());
            for (int level = 0; level < project.levels(); level++) {
                ResearchSet done = ResearchSet.EMPTY.with(project, level);
                assertEquals(WrightTier.actions(tier, level), WorkLevels.atOnce(tier, done::level));
                String text = TestLang.text(Research.about(project, done));
                assertTrue(text.contains(" " + WrightTier.actions(tier, level + 1) + " blocks at a time instead of " + WrightTier.actions(tier, level) + "."), text);
                assertEquals(tier == WrightTier.APEX && level >= 3, text.contains("reach " + (level - 2) + " of the 8 corners"), text);
                assertTrue(level == 0 || project.samples(level + 1) > project.samples(level));
            }
            ResearchSet done = ResearchSet.of(project);
            assertEquals(WrightTier.actionsPerTick(tier), WorkLevels.atOnce(tier, done::level));
            assertTrue(TestLang.text(Research.about(project, done)).contains(" " + WrightTier.actionsPerTick(tier) + " blocks at a time"));
        }
    }

    @Test
    void onlyAScoutRests() {
        assertEquals(4, WrightTier.restTicks(WrightTier.BASIC));
        assertEquals(4, WrightTier.restTicks(WrightTier.SCOUT));
        for (int tier = WrightTier.RANGER; tier <= WrightTier.APEX; tier++) {
            assertEquals(1, WrightTier.restTicks(tier));
        }
    }
}
