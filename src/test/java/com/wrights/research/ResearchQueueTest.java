package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ResearchQueueTest {
    /** Every project there is can wait, each once. */
    @Test
    void theQueueTakesEveryProject() {
        List<ResearchNode> queue = new java.util.ArrayList<>();
        ResearchNode target = ResearchNode.SHAPE;
        for (int pass = 0; pass < 5; pass++) {
            for (ResearchNode node : ResearchNode.values()) {
                if (ResearchQueue.canQueue(node, ResearchSet.EMPTY, 5, target, queue)) {
                    queue.add(node);
                }
            }
        }
        assertEquals(java.util.Arrays.stream(ResearchNode.values()).filter(ResearchNode::researchable).count() - 1, queue.size());
        assertEquals(queue, ResearchQueue.kept(queue, ResearchSet.EMPTY, target));
        assertTrue(ResearchQueue.canPick(ResearchNode.SOLAR, ResearchSet.EMPTY, 5, target), "Switching always works, the project it was on waits instead");
    }

    @Test
    void takingOutTheFirstOfAChainTakesTheWholeChain() {
        var queue = new java.util.ArrayList<>(List.of(ResearchNode.CORE_RANGER, ResearchNode.MINING, ResearchNode.CORE_VECTOR, ResearchNode.CORE_TEMPEST));
        queue.remove(ResearchNode.CORE_RANGER);
        assertEquals(List.of(ResearchNode.MINING), ResearchQueue.kept(queue, ResearchSet.EMPTY, null));
    }

    @Test
    void aProjectMayWaitForOneAheadOfIt() {
        assertTrue(ResearchQueue.canQueue(ResearchNode.CHASSIS_VECTOR, ResearchSet.EMPTY, 5, ResearchNode.CHASSIS_RANGER, List.of()));
        assertTrue(ResearchQueue.canQueue(ResearchNode.CHASSIS_TEMPEST, ResearchSet.EMPTY, 5, null,
                List.of(ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR)));
        assertFalse(ResearchQueue.canQueue(ResearchNode.CHASSIS_TEMPEST, ResearchSet.EMPTY, 5, null, List.of(ResearchNode.CHASSIS_RANGER)));
    }

    @Test
    void doneQueuedOrBusyIsRefused() {
        ResearchSet ranger = ResearchSet.of(ResearchNode.CHASSIS_RANGER);
        assertFalse(ResearchQueue.canQueue(ResearchNode.CHASSIS_RANGER, ranger, 5, null, List.of()));
        assertFalse(ResearchQueue.canQueue(ResearchNode.MINING, ResearchSet.EMPTY, 5, ResearchNode.MINING, List.of()));
        assertFalse(ResearchQueue.canQueue(ResearchNode.MINING, ResearchSet.EMPTY, 5, null, List.of(ResearchNode.MINING)));
    }

    @Test
    void takingOutAStepDropsWhatWaitedOnIt() {
        List<ResearchNode> kept = ResearchQueue.kept(List.of(ResearchNode.CHASSIS_VECTOR, ResearchNode.MINING), ResearchSet.EMPTY, null);
        assertEquals(List.of(ResearchNode.MINING), kept);
        kept = ResearchQueue.kept(List.of(ResearchNode.CHASSIS_VECTOR), ResearchSet.EMPTY, ResearchNode.CHASSIS_RANGER);
        assertEquals(List.of(ResearchNode.CHASSIS_VECTOR), kept);
    }

    @Test
    void aMoveMayNotPutAProjectBeforeWhatItNeeds() {
        List<ResearchNode> chain = List.of(ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR, ResearchNode.MINING);
        assertNull(ResearchQueue.moved(chain, ResearchNode.CHASSIS_VECTOR, true, ResearchSet.EMPTY, null));
        assertEquals(List.of(ResearchNode.CHASSIS_RANGER, ResearchNode.MINING, ResearchNode.CHASSIS_VECTOR),
                ResearchQueue.moved(chain, ResearchNode.CHASSIS_VECTOR, false, ResearchSet.EMPTY, null));
        assertNull(ResearchQueue.moved(chain, ResearchNode.MINING, false, ResearchSet.EMPTY, null));
    }

    @Test
    void aProjectOfALaterAgeCanBeNeitherPickedNorQueued() {
        assertFalse(ResearchQueue.canPick(ResearchNode.CORE_RANGER, ResearchSet.EMPTY, 1, null));
        assertTrue(ResearchQueue.canPick(ResearchNode.CORE_RANGER, ResearchSet.EMPTY, 2, null));
        assertFalse(ResearchQueue.canQueue(ResearchNode.CORE_RANGER, ResearchSet.EMPTY, 1, ResearchNode.MINING, List.of()));
        assertTrue(ResearchQueue.canQueue(ResearchNode.CORE_RANGER, ResearchSet.EMPTY, 2, ResearchNode.MINING, List.of()));
    }

    @Test
    void theProjectALabIsOnCanAlwaysBeStopped() {
        assertTrue(ResearchQueue.canPick(ResearchNode.CORE_RANGER, ResearchSet.EMPTY, 1, ResearchNode.CORE_RANGER));
    }

    @Test
    void aSavedQueueKeepsProjectsThatWaitForTheirAge() {
        var saved = List.of(ResearchNode.CORE_RANGER, ResearchNode.MINING, ResearchNode.CORE_VECTOR);
        assertEquals(saved, ResearchQueue.kept(saved, ResearchSet.EMPTY, null));
        assertEquals(ResearchNode.MINING, ResearchQueue.next(saved, ResearchSet.EMPTY, 1), "The first one that can start goes first");
        assertEquals(ResearchNode.CORE_RANGER, ResearchQueue.next(saved, ResearchSet.EMPTY, 2));
        assertNull(ResearchQueue.next(List.of(ResearchNode.CORE_RANGER), ResearchSet.EMPTY, 1));
    }
}
