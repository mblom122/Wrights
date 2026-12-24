package com.wrights.logistics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.wrights.research.ResearchNode;

class StackUpgradesTest {
    @Test
    void everyTierDoublesWhatASlotHolds() {
        assertEquals(1, StackUpgrades.stacks(0));
        assertEquals(2, StackUpgrades.stacks(1));
        assertEquals(4, StackUpgrades.stacks(2));
        assertEquals(8, StackUpgrades.stacks(3));
        assertEquals(16, StackUpgrades.stacks(4));
        // A tier that does not exist is held to the ones that do.
        assertEquals(1, StackUpgrades.stacks(-3));
        assertEquals(16, StackUpgrades.stacks(9));
    }

    @Test
    void aSlotHoldsThatManyOfTheItemsOwnStacks() {
        assertEquals(64, StackUpgrades.limit(64, 1));
        assertEquals(1024, StackUpgrades.limit(64, 16));
        assertEquals(256, StackUpgrades.limit(16, 16));
        // Things that do not stack lie that many to a slot.
        assertEquals(8, StackUpgrades.limit(1, 8));
    }

    @Test
    void everyTierHasItsOwnProject() {
        assertEquals(ResearchNode.STACK_UPGRADE_1, StackUpgrades.node(1));
        assertEquals(ResearchNode.STACK_UPGRADE_4, StackUpgrades.node(4));
    }

    @Test
    void aLargeCountIsWrittenShortAndNeverAsMoreThanThereIs() {
        assertEquals("1", StackUpgrades.text(1));
        assertEquals("999", StackUpgrades.text(999));
        assertEquals("1.0k", StackUpgrades.text(1000));
        assertEquals("1.0k", StackUpgrades.text(1024));
        assertEquals("1.9k", StackUpgrades.text(1999));
        assertEquals("9.9k", StackUpgrades.text(9999));
        assertEquals("10k", StackUpgrades.text(10_000));
        assertEquals("16k", StackUpgrades.text(16_384));
    }
}
