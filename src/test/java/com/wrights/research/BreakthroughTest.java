package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.wrights.WrightsConfig;
import com.wrights.research.Breakthrough.Missing;
import com.wrights.research.Breakthrough.Status;

class BreakthroughTest {
    private static final Ages.Goals MET = new Ages.Goals(500, 500, true, 6, 6, true);

    private static Missing missing(Ages.Goals goals, int cores, int metal, int levels, boolean free) {
        return new Status(1, goals, cores, metal, 16, levels, 5, free).missing();
    }

    @Test
    void theFirstThingMissingIsNamed() {
        assertEquals(Missing.BLOCKS, missing(new Ages.Goals(499, 500, false, 0, 6, true), 0, 0, 0, false));
        assertEquals(Missing.WRIGHT, missing(new Ages.Goals(500, 500, false, 0, 6, true), 0, 0, 0, false));
        assertEquals(Missing.PROJECTS, missing(new Ages.Goals(500, 500, true, 5, 6, true), 0, 0, 0, false));
        assertEquals(Missing.LAB, missing(new Ages.Goals(500, 500, true, 6, 6, false), 0, 0, 0, false));
        assertEquals(Missing.LAB, missing(new Ages.Goals(500, 500, true, 6, 6, false), 0, 0, 0, true));
        assertEquals(Missing.CORE, missing(MET, 0, 0, 0, false));
        assertEquals(Missing.METAL, missing(MET, 1, 15, 0, false));
        assertEquals(Missing.LEVELS, missing(MET, 1, 16, 4, false));
        assertEquals(Missing.NONE, missing(MET, 1, 16, 5, false));
    }

    @Test
    void creativePaysNothingButStillHasGoals() {
        assertEquals(Missing.NONE, missing(MET, 0, 0, 0, true));
        assertEquals(Missing.BLOCKS, missing(new Ages.Goals(0, 500, true, 6, 6, true), 0, 0, 0, true));
    }

    @Test
    void theLastAgeHasNothingAfterIt() {
        assertEquals(Missing.LAST_AGE, new Status(5, MET, 9, 99, 1, 99, 1, true).missing());
    }

    @Test
    void theDefaultGoalsAreTheAgreedOnes() {
        int[] blocks = {500, 1500, 4000, 8000};
        int[] levels = {5, 15, 25, 30};
        for (int age = 1; age <= 4; age++) {
            assertEquals(blocks[age - 1], WrightsConfig.ageBlocks(age));
            assertEquals(levels[age - 1], WrightsConfig.ageLevels(age));
        }
        assertEquals(75, WrightsConfig.ageResearchPercent());
    }

    @Test
    void grantingEverythingGivesTheLastAgeAndTakingItBackTheFirst() {
        var ledger = new ResearchLedger();
        var player = UUID.randomUUID();
        ResearchCommand.change(ledger, player, ResearchNode.MINING, true);
        assertEquals(1, ledger.age(player));
        ResearchCommand.change(ledger, player, null, true);
        assertEquals(5, ledger.age(player));
        assertEquals(ResearchSet.all(), ledger.mask(player));
        ResearchCommand.change(ledger, player, ResearchNode.MINING, false);
        assertEquals(5, ledger.age(player));
        assertFalse(ledger.has(player, ResearchNode.MINING));
        ResearchCommand.change(ledger, player, null, false);
        assertEquals(1, ledger.age(player));
        assertEquals(ResearchSet.EMPTY, ledger.mask(player));
    }

    @Test
    void aSampleWorksForItsOwnAndEveryEarlierAge() {
        assertTrue(Research.sampleWorks(1, ResearchNode.MINING));
        assertFalse(Research.sampleWorks(1, ResearchNode.CORE_RANGER));
        assertTrue(Research.sampleWorks(2, ResearchNode.MINING));
        assertTrue(Research.sampleWorks(5, ResearchNode.CORE_APEX));
        assertFalse(Research.sampleWorks(0, ResearchNode.MINING));
    }
}
