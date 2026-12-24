package com.wrights.client;

import org.junit.jupiter.api.Test;

import com.wrights.entity.DroneEntity;
import com.wrights.job.BuildJob;
import com.wrights.network.BlueprintPayloads.CrewHand;

import net.minecraft.core.BlockPos;

import static org.junit.jupiter.api.Assertions.*;

class WrightStatusTest {
    private static CrewHand hand(boolean out, int wait) {
        return new CrewHand(java.util.UUID.randomUUID(), wait, false, out, 0, 1, BlockPos.ZERO, BlockPos.ZERO, null, false);
    }

    @Test
    void aDockedWrightIsReadyAndSoIsOneThatStandsBy() {
        assertEquals(WrightStatus.READY, WrightStatus.of(null, 0, false, false));
        assertEquals(WrightStatus.READY, WrightStatus.of(hand(false, DroneEntity.WAIT_IDLE), 0, false, true));
    }

    @Test
    void oneThatIsOutSaysWhatItDoes() {
        assertEquals(WrightStatus.BUILDING, WrightStatus.of(hand(true, DroneEntity.WAIT_NONE), 0, false, false));
        assertEquals(WrightStatus.DIGGING, WrightStatus.of(hand(true, DroneEntity.WAIT_NONE), 0, false, true));
        assertEquals(WrightStatus.WAITING, WrightStatus.of(hand(true, DroneEntity.WAIT_ITEMS), 0, false, true));
        assertEquals(WrightStatus.WAITING, WrightStatus.of(hand(true, DroneEntity.WAIT_NONE), BuildJob.HOLD_PORT_RANGE, false, true));
    }

    @Test
    void theWayHomeCountsAsOut() {
        assertEquals(WrightStatus.HOMEWARD, WrightStatus.of(hand(true, DroneEntity.WAIT_HOME), 0, false, false));
        assertEquals(WrightStatus.HOMEWARD, WrightStatus.of(null, 0, true, false));
        assertTrue(WrightStatus.HOMEWARD.out());
        assertFalse(WrightStatus.READY.out());
    }
}
