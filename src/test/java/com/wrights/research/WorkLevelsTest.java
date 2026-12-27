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
        assertArrayEquals(new int[] {13, 15, 17, 19}, steps(WrightTier.APEX));
        assertEquals(WrightTier.operationReachCells(WrightTier.APEX), WrightTier.actionsPerTick(WrightTier.APEX));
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

    /** Each step has a project, in the age of its tier and after the one before it. Its text says the real numbers. */
    @Test
    void everyStepHasItsProject() {
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            List<ResearchNode> projects = WorkLevels.of(tier);
            assertEquals(WrightTier.actionLevels(tier), projects.size());
            ResearchSet done = ResearchSet.EMPTY;
            for (int level = 0; level < projects.size(); level++) {
                ResearchNode project = projects.get(level);
                assertEquals(tier, project.age());
                assertEquals(tier, project.tier());
                assertEquals(level > 0 ? List.of(projects.get(level - 1))
                        : tier == WrightTier.SCOUT ? List.of() : List.of(ResearchNode.partTier(ResearchNode.Group.FABRICATOR, tier)), project.needs());
                assertEquals(WrightTier.actions(tier, level), WorkLevels.atOnce(tier, done::has));
                String text = TestLang.text(Component.translatable(project.textKey()));
                assertTrue(text.contains(" " + WrightTier.actions(tier, level + 1) + " blocks at a time instead of " + WrightTier.actions(tier, level) + "."), text);
                done = done.with(project);
            }
            assertEquals(WrightTier.actionsPerTick(tier), WorkLevels.atOnce(tier, done::has));
        }
        // A later one alone, as a command can give it, adds nothing.
        assertEquals(13, WorkLevels.atOnce(WrightTier.APEX, ResearchSet.of(ResearchNode.WORK_APEX_3)::has));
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
