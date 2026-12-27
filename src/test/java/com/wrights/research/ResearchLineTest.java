package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ResearchLineTest {
    private static final ResearchSet RANGER = ResearchSet.of(ResearchNode.FABRICATOR_RANGER);
    private static final ResearchSet APEX = ResearchSet.of(ResearchNode.FABRICATOR_APEX);
    private static final ResearchNode BOOST = ResearchNode.WORK_APEX;

    private static List<ResearchNode.Level> first(ResearchNode... nodes) {
        return java.util.Arrays.stream(nodes).map(node -> new ResearchNode.Level(node, 1)).toList();
    }

    private static ResearchLine line(ResearchSet mask, ResearchNode... nodes) {
        ResearchLine line = new ResearchLine();
        for (ResearchNode node : nodes) {
            assertTrue(line.toggle(node, mask, 5, 5), node.id());
        }
        return line;
    }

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
        line.merge(first(ResearchNode.MINING, ResearchNode.SOLAR), ResearchSet.of(ResearchNode.KINETIC), 5);
        line.merge(first(ResearchNode.SOLAR, ResearchNode.KINETIC, ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR), ResearchSet.of(ResearchNode.KINETIC), 5);
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(ResearchNode.SOLAR, ResearchNode.CHASSIS_RANGER, ResearchNode.CHASSIS_VECTOR), line.waiting());
    }

    @Test
    void aProjectOfALaterAgeWaitsAndLetsAnotherGoFirst() {
        ResearchLine line = new ResearchLine();
        line.merge(first(ResearchNode.CORE_RANGER, ResearchNode.MINING), ResearchSet.EMPTY, 1);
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
        line.merge(first(ResearchNode.MINING, ResearchNode.SOLAR, ResearchNode.KINETIC), ResearchSet.EMPTY, 5);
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
        line.merge(first(ResearchNode.MINING, ResearchNode.SHAPE, ResearchNode.EXCHANGE, ResearchNode.SOLAR), ResearchSet.EMPTY, 5);
        line.toggle(ResearchNode.SHAPE, ResearchSet.EMPTY, 5, 5);
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(ResearchNode.SOLAR), line.waiting());
    }

    /** Queued three times it waits for three levels, and is never taken out by that. */
    @Test
    void aProjectWithLevelsWaitsOnceForEach() {
        ResearchLine line = line(APEX, BOOST, BOOST, ResearchNode.MINING, BOOST);
        assertSame(BOOST, line.target());
        assertEquals(List.of(BOOST, ResearchNode.MINING, BOOST), line.waiting());
        assertEquals("work_apex_1", line.savedTarget(APEX));
        assertEquals(List.of("work_apex_2", "mining", "work_apex_3"), line.saved(APEX));
        line = line(RANGER, ResearchNode.WORK_RANGER, ResearchNode.WORK_RANGER);
        assertFalse(line.toggle(ResearchNode.WORK_RANGER, RANGER, 5, 5), "There are two");
    }

    @Test
    void oneLevelOfThemIsTakenOutOrMoved() {
        ResearchLine line = line(APEX, ResearchNode.SOLAR, BOOST, ResearchNode.MINING, BOOST, ResearchNode.SHAPE, BOOST);
        assertTrue(line.remove(BOOST, 1, APEX, 5));
        assertEquals(List.of(BOOST, ResearchNode.MINING, ResearchNode.SHAPE, BOOST), line.waiting());
        assertFalse(line.remove(BOOST, 2, APEX, 5));
        assertTrue(line.move(BOOST, 1, true, APEX));
        assertEquals(List.of(BOOST, ResearchNode.MINING, BOOST, ResearchNode.SHAPE), line.waiting());
        assertTrue(line.remove(ResearchNode.MINING, 0, APEX, 5));
        assertFalse(line.move(BOOST, 0, false, APEX), "Two levels of one project have their order");
    }

    /** A finished level is the one the labs were on, wherever the others wait. */
    @Test
    void aFinishedLevelLeavesTheOthersInTheQueue() {
        ResearchProgress progress = new ResearchProgress();
        progress.setAge(5);
        progress.finish(ResearchNode.FABRICATOR_APEX);
        ResearchLine line = progress.line();
        for (ResearchNode node : List.of(BOOST, ResearchNode.MINING, BOOST)) {
            line.toggle(node, progress.mask(), 5, 5);
        }
        progress.add(BOOST, 1);
        assertEquals(1, progress.level(BOOST));
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(BOOST), line.waiting());
        // Without a place in the queue it does not go on by itself.
        progress.add(ResearchNode.MINING, 1);
        progress.add(BOOST, 1);
        assertEquals(2, progress.level(BOOST));
        assertNull(line.target());
    }

    @Test
    void stoppingItStopsItsOtherLevelsToo() {
        ResearchLine line = line(APEX, BOOST, BOOST, ResearchNode.MINING, BOOST);
        assertTrue(line.pick(BOOST, APEX, 5, 5));
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(), line.waiting());
    }

    @Test
    void anotherProjectInBetweenSendsTheLevelBackToTheQueue() {
        ResearchLine line = line(APEX, BOOST, BOOST);
        assertTrue(line.pick(ResearchNode.MINING, APEX, 5, 5));
        assertSame(ResearchNode.MINING, line.target());
        assertEquals(List.of(BOOST, BOOST), line.waiting());
        assertTrue(line.pick(BOOST, APEX, 5, 5));
        assertSame(BOOST, line.target());
        assertEquals(List.of(ResearchNode.MINING, BOOST), line.waiting());
    }

    /** A command gives levels while the labs are at it: those are no longer waited for. */
    @Test
    void levelsFromACommandLeaveTheQueue() {
        ResearchProgress progress = new ResearchProgress();
        progress.setAge(5);
        progress.finish(ResearchNode.FABRICATOR_APEX);
        for (int i = 0; i < 4; i++) {
            progress.line().toggle(BOOST, progress.mask(), 5, 5);
        }
        progress.finish(BOOST, 3);
        progress.line().settle(progress.mask(), 5);
        assertSame(BOOST, progress.line().target());
        assertEquals(List.of(), progress.line().waiting());
        progress.finish(BOOST);
        progress.line().settle(progress.mask(), 5);
        assertTrue(progress.line().empty());
    }
}
