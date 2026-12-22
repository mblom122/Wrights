package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ResearchQueueTest {
    @Test
    void aProjectMayWaitForOneAheadOfIt() {
        assertTrue(ResearchQueue.canQueue(ResearchNode.CHASSIS_VECTOR, 0L, ResearchNode.CHASSIS_RANGER, List.of()));
        assertTrue(ResearchQueue.canQueue(ResearchNode.CHASSIS_TEMPEST, 0L, null,
                List.of(ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR)));
        assertFalse(ResearchQueue.canQueue(ResearchNode.CHASSIS_TEMPEST, 0L, null, List.of(ResearchNode.CHASSIS_RANGER)));
    }

    @Test
    void doneQueuedFullOrBusyIsRefused() {
        long ranger = ResearchNode.CHASSIS_RANGER.bit();
        assertFalse(ResearchQueue.canQueue(ResearchNode.CHASSIS_RANGER, ranger, null, List.of()));
        assertFalse(ResearchQueue.canQueue(ResearchNode.MINING, 0L, ResearchNode.MINING, List.of()));
        assertFalse(ResearchQueue.canQueue(ResearchNode.MINING, 0L, null, List.of(ResearchNode.MINING)));
        List<ResearchNode> full = List.of(ResearchNode.ROTOR_RANGER, ResearchNode.CORE_RANGER, ResearchNode.SOLAR, ResearchNode.KINETIC);
        assertFalse(ResearchQueue.canQueue(ResearchNode.MINING, 0L, null, full));
    }

    @Test
    void takingOutAStepDropsWhatWaitedOnIt() {
        List<ResearchNode> kept = ResearchQueue.kept(List.of(ResearchNode.CHASSIS_VECTOR, ResearchNode.MINING), 0L, null);
        assertEquals(List.of(ResearchNode.MINING), kept);
        kept = ResearchQueue.kept(List.of(ResearchNode.CHASSIS_VECTOR), 0L, ResearchNode.CHASSIS_RANGER);
        assertEquals(List.of(ResearchNode.CHASSIS_VECTOR), kept);
    }

    @Test
    void aMoveMayNotPutAProjectBeforeWhatItNeeds() {
        List<ResearchNode> chain = List.of(ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR, ResearchNode.MINING);
        assertNull(ResearchQueue.moved(chain, ResearchNode.CHASSIS_VECTOR, true, 0L, null));
        assertEquals(List.of(ResearchNode.CHASSIS_RANGER, ResearchNode.MINING, ResearchNode.CHASSIS_VECTOR),
                ResearchQueue.moved(chain, ResearchNode.CHASSIS_VECTOR, false, 0L, null));
        assertNull(ResearchQueue.moved(chain, ResearchNode.MINING, false, 0L, null));
    }
}
