package com.wrights.logistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;

class ChestSpaceTest {
    @Test
    void eachLevelOpensOneRowMore() {
        assertEquals(27, ChestSpace.slots(0));
        assertEquals(36, ChestSpace.slots(1));
        assertEquals(45, ChestSpace.slots(2));
        assertEquals(54, ChestSpace.slots(3));
        assertEquals(54, ChestSpace.SLOTS);
        assertEquals(27, ChestSpace.slots(-1), "below the first level is the first level");
        assertEquals(54, ChestSpace.slots(9), "there is no row after the sixth");
    }

    @Test
    void theLevelIsTheProjectsDoneWithoutAGap() {
        assertEquals(0, ChestSpace.level(node -> false));
        assertEquals(1, ChestSpace.level(Set.of(ResearchNode.CHEST_SPACE_1)::contains));
        assertEquals(2, ChestSpace.level(Set.of(ResearchNode.CHEST_SPACE_1, ResearchNode.CHEST_SPACE_2)::contains));
        assertEquals(3, ChestSpace.level(node -> true));
        // A later project without the one before it, as a command can give, opens nothing by itself.
        assertEquals(0, ChestSpace.level(Set.of(ResearchNode.CHEST_SPACE_2, ResearchNode.CHEST_SPACE_3)::contains));
        assertEquals(1, ChestSpace.level(Set.of(ResearchNode.CHEST_SPACE_1, ResearchNode.CHEST_SPACE_3)::contains));
    }

    @Test
    void everySlotKnowsWhatItNeeds() {
        for (int slot = 0; slot < 27; slot++) {
            assertEquals(0, ChestSpace.levelOf(slot), "slot " + slot);
            assertNull(ChestSpace.needs(slot));
        }
        for (int slot = 27; slot < 54; slot++) {
            int level = (slot - 27) / 9 + 1;
            assertEquals(level, ChestSpace.levelOf(slot), "slot " + slot);
            assertSame(ChestSpace.node(level), ChestSpace.needs(slot));
            // A slot is open exactly when the level reaches it.
            for (int have = 0; have <= ChestSpace.LEVELS; have++) {
                assertEquals(have >= level, slot < ChestSpace.slots(have), "slot " + slot + " at level " + have);
            }
        }
    }

    @Test
    void theProjectsFollowTheAgesAndEachOther() {
        assertSame(ResearchNode.WRIGHTS_CHESTS, ResearchNode.CHEST_SPACE_1.needs().getFirst());
        assertSame(ResearchNode.CHEST_SPACE_1, ResearchNode.CHEST_SPACE_2.needs().getFirst());
        assertSame(ResearchNode.CHEST_SPACE_2, ResearchNode.CHEST_SPACE_3.needs().getFirst());
        for (int level = 1; level <= ChestSpace.LEVELS; level++) {
            ResearchNode node = ChestSpace.node(level);
            assertEquals(ResearchNode.Branch.STORAGE, node.branch());
            assertEquals(2 + level, node.age(), "Vector, Tempest and Apex");
            assertEquals(level, node.tier());
            assertEquals(1, node.needs().size());
        }
        assertEquals(Ages.LAST, ResearchNode.CHEST_SPACE_3.age());
        assertNull(ChestSpace.node(0));
        assertNull(ChestSpace.node(4));
    }

    @Test
    void theyCostWhatTheirNeighboursCost() {
        assertEquals(ResearchNode.BAY_UPGRADE_2.samples(1), ResearchNode.CHEST_SPACE_1.samples(1));
        assertEquals(ResearchNode.BAY_UPGRADE_3.samples(1), ResearchNode.CHEST_SPACE_2.samples(1));
        assertEquals(ResearchNode.APEX_SOLAR_PANEL.samples(1), ResearchNode.CHEST_SPACE_3.samples(1));
    }

    @Test
    void aComparatorReadsOnlyTheSlotsThatCanBeUsed() {
        assertEquals(0, ChestSpace.signal(0F, false, 27));
        assertEquals(1, ChestSpace.signal(1F / 64F, true, 27));
        assertEquals(15, ChestSpace.signal(27F, true, 27), "27 full slots of 27 is full");
        assertEquals(8, ChestSpace.signal(27F, true, 54), "the same items in a chest of 54 is half");
        assertEquals(15, ChestSpace.signal(54F, true, 54));
        assertEquals(0, ChestSpace.signal(3F, true, 0));
    }
}
