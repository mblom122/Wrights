package com.wrights.job;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class QueueReasonTest {
    private static final BlockPos BARE = new BlockPos(4, -60, 3);
    private static final BlockPos STOCKED = new BlockPos(20, -60, 3);

    /** A null home is the player, who always has supply. */
    private static String reason(BlockPos... homes) {
        return CrewRoster.supplyBlocker(Arrays.asList(homes), home -> home == null || Set.of(STOCKED).contains(home));
    }

    @Test
    void portWithoutStorageSaysSo() {
        assertEquals("message.wrights.queued_no_storage", reason(BARE, BARE));
    }

    @Test
    void oneReadyPortKeepsTheWaitingText() {
        assertNull(reason(STOCKED));
        assertNull(reason(BARE, STOCKED));
    }

    @Test
    void personalWrightKeepsTheWaitingText() {
        assertNull(reason(BARE, null));
    }

    @Test
    void noWrightInReachIsAnotherReason() {
        assertNull(CrewRoster.supplyBlocker(List.of(), home -> false));
    }
}
