package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ResearchLineTest {
    @Test
    void theFirstProjectInTheQueueStartsAtOnce() {
        ResearchLine line = new ResearchLine();
        line.toggle(ResearchNode.MINING, ResearchSet.EMPTY, 5, 5);
        line.toggle(ResearchNode.SOLAR, ResearchSet.EMPTY, 5, 5);
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(ResearchNode.SOLAR), line.waiting());
        line.pick(ResearchNode.SOLAR, ResearchSet.EMPTY, 5, 5);
        assertSame(ResearchNode.SOLAR, line.target());
        assertEquals(List.of(ResearchNode.MINING), line.waiting());
        line.pick(ResearchNode.SOLAR, ResearchSet.EMPTY, 5, 5);
        assertSame(ResearchNode.MINING, line.target());
        assertTrue(line.waiting().isEmpty());
    }

    /** Queues of labs from before there was one for all: each project once, none that is done, at the end. */
    @Test
    void oldQueuesAreAddedAtTheEnd() {
        ResearchLine line = new ResearchLine();
        line.merge(List.of(ResearchNode.MINING, ResearchNode.SOLAR), ResearchSet.of(ResearchNode.KINETIC), 5);
        line.merge(List.of(ResearchNode.SOLAR, ResearchNode.KINETIC, ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR), ResearchSet.of(ResearchNode.KINETIC), 5);
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(ResearchNode.SOLAR, ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR), line.waiting());
    }

    @Test
    void aProjectOfALaterAgeWaitsAndLetsAnotherGoFirst() {
        ResearchLine line = new ResearchLine();
        line.merge(List.of(ResearchNode.CORE_RANGER, ResearchNode.MINING), ResearchSet.EMPTY, 1);
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(ResearchNode.CORE_RANGER), line.waiting());
        line.settle(ResearchSet.of(ResearchNode.MINING), 1);
        assertNull(line.target());
        assertEquals(List.of(ResearchNode.CORE_RANGER), line.waiting());
        line.settle(ResearchSet.of(ResearchNode.MINING), 2);
        assertSame(ResearchNode.CORE_RANGER, line.target());
    }

    @Test
    void aFinishedProjectLeavesTheQueueWhereverItIs() {
        ResearchLine line = new ResearchLine();
        line.merge(List.of(ResearchNode.MINING, ResearchNode.SOLAR, ResearchNode.KINETIC), ResearchSet.EMPTY, 5);
        assertTrue(line.settle(ResearchSet.of(ResearchNode.SOLAR), 5));
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(ResearchNode.KINETIC), line.waiting());
        assertFalse(line.settle(ResearchSet.of(ResearchNode.SOLAR), 5), "Nothing more to change");
    }

    @Test
    void aProjectBeyondTheLabCannotBeAddedThere() {
        ResearchLine line = new ResearchLine();
        assertFalse(line.toggle(ResearchNode.CORE_RANGER, ResearchSet.EMPTY, 1, 5));
        assertFalse(line.pick(ResearchNode.CORE_RANGER, ResearchSet.EMPTY, 1, 5));
        assertTrue(line.empty());
    }

    /** A Basic Research Lab adds what it can do itself, and leaves the harder project the other labs are on alone. */
    @Test
    void aBasicLabChangesTheSameQueue() {
        ResearchLine line = new ResearchLine();
        ResearchSet mask = ResearchSet.of(ResearchNode.CORE_RANGER);
        assertTrue(line.toggle(ResearchNode.CORE_VECTOR, mask, 3, 5));
        assertFalse(line.toggle(ResearchNode.CHASSIS_VECTOR, mask.with(ResearchNode.CHASSIS_RANGER), 3, 2));
        assertTrue(line.toggle(ResearchNode.MINING, mask, 3, 2));
        assertSame(ResearchNode.CORE_VECTOR, line.target());
        assertTrue(line.pick(ResearchNode.CORE_VECTOR, mask, 3, 2), "It cannot stop it");
        assertSame(ResearchNode.MINING, line.target());
    }

    @Test
    void whatNeedsAProjectGoesOutWithIt() {
        ResearchLine line = new ResearchLine();
        line.merge(List.of(ResearchNode.MINING, ResearchNode.SHAPE, ResearchNode.EXCHANGE, ResearchNode.SOLAR), ResearchSet.EMPTY, 5);
        line.toggle(ResearchNode.SHAPE, ResearchSet.EMPTY, 5, 5);
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(ResearchNode.SOLAR), line.waiting());
    }
}
