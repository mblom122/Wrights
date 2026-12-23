package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ResearchQueueTest {
    @Test
    void switchingAtCapacityMustLeaveRoomForTheActiveProject() {
        var full = List.of(ResearchNode.SHAPE, ResearchNode.EXCHANGE, ResearchNode.MODULES, ResearchNode.MINING);
        var target = ResearchNode.BLUEPRINTS;
        assertFalse(ResearchQueue.canPick(ResearchNode.SOLAR, 0, 5, target, full));
        assertTrue(ResearchQueue.canPick(ResearchNode.SHAPE, 0, 5, target, full));
        assertFalse(ResearchQueue.canPick(ResearchNode.EXCHANGE, 0, 5, target, full));
        assertTrue(ResearchQueue.canPick(target, 0, 5, target, full));
        assertTrue(ResearchQueue.canPick(ResearchNode.SOLAR, 0, 5, target, full.subList(0, 3)));
    }

    @Test
    void aProjectMayWaitForOneAheadOfIt() {
        assertTrue(ResearchQueue.canQueue(ResearchNode.CHASSIS_VECTOR, 0L, 5, ResearchNode.CHASSIS_RANGER, List.of()));
        assertTrue(ResearchQueue.canQueue(ResearchNode.CHASSIS_TEMPEST, 0L, 5, null,
                List.of(ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR)));
        assertFalse(ResearchQueue.canQueue(ResearchNode.CHASSIS_TEMPEST, 0L, 5, null, List.of(ResearchNode.CHASSIS_RANGER)));
    }

    @Test
    void doneQueuedFullOrBusyIsRefused() {
        long ranger = ResearchNode.CHASSIS_RANGER.bit();
        assertFalse(ResearchQueue.canQueue(ResearchNode.CHASSIS_RANGER, ranger, 5, null, List.of()));
        assertFalse(ResearchQueue.canQueue(ResearchNode.MINING, 0L, 5, ResearchNode.MINING, List.of()));
        assertFalse(ResearchQueue.canQueue(ResearchNode.MINING, 0L, 5, null, List.of(ResearchNode.MINING)));
        List<ResearchNode> full = List.of(ResearchNode.ROTOR_RANGER, ResearchNode.CORE_RANGER, ResearchNode.SOLAR, ResearchNode.KINETIC);
        assertFalse(ResearchQueue.canQueue(ResearchNode.MINING, 0L, 5, null, full));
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

    @Test
    void aProjectOfALaterAgeCanBeNeitherPickedNorQueued() {
        assertFalse(ResearchQueue.canPick(ResearchNode.CORE_RANGER, 0L, 1, null, List.of()));
        assertTrue(ResearchQueue.canPick(ResearchNode.CORE_RANGER, 0L, 2, null, List.of()));
        assertFalse(ResearchQueue.canQueue(ResearchNode.CORE_RANGER, 0L, 1, ResearchNode.MINING, List.of()));
        assertTrue(ResearchQueue.canQueue(ResearchNode.CORE_RANGER, 0L, 2, ResearchNode.MINING, List.of()));
    }

    @Test
    void theProjectALabIsOnCanAlwaysBeStopped() {
        assertTrue(ResearchQueue.canPick(ResearchNode.CORE_RANGER, 0L, 1, ResearchNode.CORE_RANGER, List.of()));
    }

    @Test
    void aSavedQueueKeepsProjectsThatWaitForTheirAge() {
        var saved = List.of(ResearchNode.CORE_RANGER, ResearchNode.MINING, ResearchNode.CORE_VECTOR);
        assertEquals(saved, ResearchQueue.kept(saved, 0L, null));
        assertEquals(ResearchNode.MINING, ResearchQueue.next(saved, 0L, 1), "The first one that can start goes first");
        assertEquals(ResearchNode.CORE_RANGER, ResearchQueue.next(saved, 0L, 2));
        assertNull(ResearchQueue.next(List.of(ResearchNode.CORE_RANGER), 0L, 1));
    }
}
