package com.wrights.client;

import com.wrights.research.ResearchSet;
import static com.wrights.research.ResearchNode.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.client.ResearchMapRules.Act;
import com.wrights.client.ResearchMapRules.Look;
import com.wrights.research.LabTeam.Wait;
import com.wrights.client.ResearchMapRules.Why;
import com.wrights.research.ResearchNode;

class ResearchMapRulesTest {
    private static ResearchSet done(ResearchNode... nodes) {
        return ResearchSet.of(nodes);
    }

    private static ResearchMapRules lab(ResearchSet mask, int age, ResearchNode target, ResearchNode... queue) {
        return new ResearchMapRules(mask, age, target, List.of(queue), true, Wait.NOTHING, 5);
    }

    @Test
    void whatAProjectLooksLike() {
        var lab = lab(done(BLUEPRINTS), 1, null);
        assertEquals(Look.FOUND, lab.look(BLUEPRINTS));
        assertEquals(Look.OPEN, lab.look(SHAPE));
        assertEquals(Look.LATER, lab.look(MIRROR));
        assertEquals(Look.UNKNOWN, lab.look(EXCHANGE));
        assertEquals(Look.UNKNOWN, lab.look(CHASSIS_APEX));
        assertEquals(Look.RUNNING, lab(ResearchSet.EMPTY, 1, SHAPE).look(SHAPE));
        // What it needs is on its way, so it can be queued already.
        assertEquals(Look.OPEN, lab(ResearchSet.EMPTY, 1, SHAPE).look(EXCHANGE));
        assertEquals(Look.OPEN, lab(ResearchSet.EMPTY, 1, MINING, SHAPE).look(EXCHANGE));
        // Found before there were ages, and later than the player's age now.
        assertEquals(Look.FOUND, lab(done(CHASSIS_APEX), 1, null).look(CHASSIS_APEX));
    }

    @Test
    void theButtonDoesOneThing() {
        assertEquals(Act.RESEARCH, lab(ResearchSet.EMPTY, 1, null).act(SHAPE));
        assertEquals(Act.QUEUE, lab(ResearchSet.EMPTY, 1, MINING).act(SHAPE));
        assertEquals(Act.QUEUE, lab(ResearchSet.EMPTY, 1, SHAPE).act(EXCHANGE));
        assertEquals(Act.STOP, lab(ResearchSet.EMPTY, 1, SHAPE).act(SHAPE));
        assertEquals(Act.REMOVE, lab(ResearchSet.EMPTY, 1, MINING, SHAPE).act(SHAPE));
        assertEquals(Act.NONE, lab(done(SHAPE), 1, null).act(SHAPE));
    }

    @Test
    void aGreyButtonSaysWhy() {
        assertEquals(Why.FOUND, lab(done(SHAPE), 1, null).why(SHAPE));
        assertEquals(Why.NEEDS, lab(ResearchSet.EMPTY, 1, null).why(EXCHANGE));
        assertEquals(List.of(SHAPE), lab(ResearchSet.EMPTY, 1, null).missing(EXCHANGE));
        assertEquals(List.of(MINING, ORE_PING), lab(done(SHAPE), 2, null).missing(SCANNING));
        assertEquals(Why.LATER, lab(done(BLUEPRINTS), 1, null).why(MIRROR));
        assertEquals(Act.QUEUE, lab(ResearchSet.EMPTY, 1, SHAPE, MINING, BLUEPRINTS, SOLAR).act(PERSONAL_PORT), "The queue has no end");
        assertEquals(Why.NONE, lab(ResearchSet.EMPTY, 1, null).why(SHAPE));
    }

    /** Controller Modules opens nothing now. Those who have it keep it, and nobody else meets it. */
    @Test
    void aProjectNobodyCanStartIsOnlyShownToThoseWhoHaveIt() {
        var lab = lab(ResearchSet.EMPTY, 5, null);
        assertFalse(lab.shown(MODULES));
        assertFalse(lab.ready(MODULES) || lab.canQueue(MODULES));
        assertEquals(Act.NONE, lab.act(MODULES));
        assertTrue(lab(done(MODULES), 1, null).shown(MODULES));
        for (var node : ResearchNode.values()) {
            assertEquals(node.researchable(), lab.shown(node), node.id());
        }
    }

    @Test
    void someoneElsesLabCanOnlyBeRead() {
        var lab = new ResearchMapRules(ResearchSet.EMPTY, 1, MINING, List.of(SHAPE, BLUEPRINTS), false, Wait.NOTHING, 5);
        for (var node : ResearchNode.values()) {
            assertEquals(Act.NONE, lab.act(node), node.id());
            assertFalse(lab.canQueue(node), node.id());
        }
        for (int place = 0; place < 2; place++) {
            assertFalse(lab.canUp(place) || lab.canDown(place), "Place " + place);
        }
        assertEquals(Why.NOT_YOURS, lab.why(SOLAR));
    }

    @Test
    void theFirstInLineMovesUpIntoTheLab() {
        var lab = lab(ResearchSet.EMPTY, 1, MINING, SHAPE, EXCHANGE, SOLAR);
        assertTrue(lab.canUp(0));
        assertFalse(lab.canUp(1), "It would come before Shape, which it needs");
        assertTrue(lab.canUp(2));
        assertTrue(lab.canDown(1));
        assertFalse(lab.canDown(2));
        assertFalse(lab(ResearchSet.EMPTY, 1, SHAPE, EXCHANGE).canUp(0), "It needs what the lab is on");
    }

    /** A project with levels is one hexagon all the way: it can be started again until it is full, and the queue says which level each place is. */
    @Test
    void aProjectWithLevelsIsWorkedOnUntilItIsFull() {
        var none = lab(done(FABRICATOR_APEX), 5, null);
        assertEquals(Look.OPEN, none.look(WORK_APEX));
        assertEquals(0, none.level(WORK_APEX));
        assertEquals(1, none.next(WORK_APEX));
        assertFalse(none.more(WORK_APEX), "There is a button to start it, not to add to it");
        var some = lab(done(FABRICATOR_APEX).with(WORK_APEX, 3), 5, null);
        assertEquals(Look.OPEN, some.look(WORK_APEX));
        assertEquals(Act.RESEARCH, some.act(WORK_APEX));
        assertEquals(4, some.next(WORK_APEX));
        assertEquals(Look.FOUND, lab(done(FABRICATOR_APEX, WORK_APEX), 5, null).look(WORK_APEX));
        assertEquals(Act.NONE, lab(done(FABRICATOR_APEX, WORK_APEX), 5, null).act(WORK_APEX));

        var busy = lab(done(FABRICATOR_APEX).with(WORK_APEX, 3), 5, WORK_APEX, WORK_APEX, MINING, WORK_APEX);
        assertEquals(Look.RUNNING, busy.look(WORK_APEX));
        assertEquals(Act.STOP, busy.act(WORK_APEX));
        assertTrue(busy.more(WORK_APEX));
        assertEquals(List.of(5, 1, 6), List.of(busy.levelAt(0), busy.levelAt(1), busy.levelAt(2)));
        assertEquals(List.of(0, 0, 1), List.of(busy.nth(0), busy.nth(1), busy.nth(2)));
        assertEquals(7, busy.moreLevel(WORK_APEX));
        assertFalse(busy.canUp(0), "It is what the lab is on already");
        assertTrue(busy.canUp(1) && busy.canUp(2) && busy.canDown(0));
        assertFalse(lab(done(FABRICATOR_APEX).with(WORK_APEX, 9), 5, WORK_APEX, WORK_APEX).more(WORK_APEX), "All eleven are on their way");
    }

    /** Someone who came so far before is not told that the project is unknown because a later level needs more. */
    @Test
    void aLevelSaysWhatItNeedsItself() {
        var first = lab(done(RESONANCE_OVERDRIVE_1), 5, null);
        assertEquals(Act.RESEARCH, first.act(STRONGER_OVERDRIVE));
        assertEquals(List.of(), first.missing(STRONGER_OVERDRIVE));
        var second = lab(done(RESONANCE_OVERDRIVE_1).with(STRONGER_OVERDRIVE, 1), 5, null);
        assertEquals(Look.OPEN, second.look(STRONGER_OVERDRIVE));
        assertEquals(Act.NONE, second.act(STRONGER_OVERDRIVE));
        assertEquals(Why.NEEDS, second.why(STRONGER_OVERDRIVE));
        assertEquals(List.of(CORE_APEX), second.missing(STRONGER_OVERDRIVE));
        assertEquals(List.of(WORK_APEX), lab(done(WORMHOLE, CHASSIS_APEX, ROTOR_APEX, CORE_APEX).with(WORK_APEX, 2), 5, null).missing(APEX_WORMHOLE));
        assertEquals(List.of(), lab(done(WORMHOLE, CHASSIS_APEX, ROTOR_APEX, CORE_APEX).with(WORK_APEX, 3), 5, null).missing(APEX_WORMHOLE));
    }

    @Test
    void theLabSaysWhatItWaitsFor() {
        assertEquals(Wait.NOTHING, lab(ResearchSet.EMPTY, 2, CORE_RANGER).waits());
        assertEquals(Wait.NOTHING, lab(ResearchSet.EMPTY, 2, null).waits());
        assertEquals(Wait.SAMPLES, new ResearchMapRules(ResearchSet.EMPTY, 2, CORE_RANGER, List.of(), true, Wait.SAMPLES, 5).waits());
        assertEquals(Wait.AGE, new ResearchMapRules(done(CORE_RANGER), 1, CORE_VECTOR, List.of(), true, Wait.AGE, 5).waits());
    }

    @Test
    void newThingsAreCountedOnce() {
        assertEquals(List.of(EXCHANGE), ResearchMapRules.fresh(ResearchSet.EMPTY, 1, done(SHAPE), 1));
        assertEquals(List.of(), ResearchMapRules.fresh(ResearchSet.EMPTY, 1, done(BLUEPRINTS), 1), "Mirror is of a later age");
        assertTrue(ResearchMapRules.fresh(done(BLUEPRINTS), 1, done(BLUEPRINTS), 2).contains(MIRROR));
        assertEquals(List.of(), ResearchMapRules.fresh(done(SHAPE), 1, done(SHAPE), 1));
        assertEquals(List.of(), ResearchMapRules.fresh(done(SHAPE), 1, ResearchSet.EMPTY, 1), "Taken away by a command");
    }

    @Test
    void itOpensWhereThereIsSomethingToDo() {
        assertEquals(CORE_RANGER, lab(ResearchSet.EMPTY, 2, CORE_RANGER).start());
        assertEquals(MINING, lab(done(SHAPE, BLUEPRINTS, EXCHANGE, PERSONAL_PORT, SOLAR), 1, null).start());
        assertNull(lab(ResearchSet.all(), 5, null).start());
    }

    @Test
    void readyMeansItCanBeStartedInThisLabNow() {
        assertTrue(lab(ResearchSet.EMPTY, 1, null).ready(SHAPE));
        assertFalse(lab(ResearchSet.EMPTY, 1, SHAPE).ready(SHAPE), "It is running");
        assertFalse(lab(ResearchSet.EMPTY, 1, SHAPE).ready(EXCHANGE), "Shape is not done yet");
        assertFalse(basic(done(CHASSIS_RANGER), 3, null).ready(CHASSIS_VECTOR), "Not in a basic lab");
        assertEquals(3, lab(done(SHAPE), 1, null).ready(ResearchNode.Branch.PORTS) + 1);
    }

    private static ResearchMapRules basic(ResearchSet mask, int age, ResearchNode target, ResearchNode... queue) {
        return new ResearchMapRules(mask, age, target, List.of(queue), true, Wait.NOTHING, 2);
    }

    @Test
    void aBasicLabShowsLaterProjectsButCannotDoThem() {
        ResearchSet mask = done(CHASSIS_RANGER);
        var lab = basic(mask, 3, null);
        assertEquals(Look.OPEN, lab.look(CHASSIS_VECTOR), "It looks as it does in any lab");
        assertEquals(Act.NONE, lab.act(CHASSIS_VECTOR));
        assertEquals(Why.LAB, lab.why(CHASSIS_VECTOR));
        assertFalse(lab.canQueue(CHASSIS_VECTOR));
        assertEquals(Why.LAB, basic(ResearchSet.EMPTY, 1, null).why(CORE_APEX));
        assertEquals(Act.RESEARCH, lab.act(CORE_RANGER));
        assertEquals(Act.QUEUE, basic(mask, 3, CORE_RANGER).act(ROTOR_RANGER));
        assertEquals(Why.FOUND, basic(done(CHASSIS_VECTOR), 3, null).why(CHASSIS_VECTOR));
        assertEquals(Act.RESEARCH, lab(mask, 3, null).act(CHASSIS_VECTOR));
    }

    @Test
    void aProjectTooLateForABasicLabWaitsAndCanBeTakenOut() {
        ResearchSet mask = done(CHASSIS_RANGER);
        assertEquals(Wait.LAB, new ResearchMapRules(mask, 3, CHASSIS_VECTOR, List.of(), true, Wait.SAMPLES, 2).waits());
        assertEquals(Wait.NOTHING, basic(mask, 3, CHASSIS_VECTOR).waits(), "A better lab is on it");
        assertEquals(Act.STOP, basic(mask, 3, CHASSIS_VECTOR).act(CHASSIS_VECTOR));
        assertEquals(Act.REMOVE, basic(mask, 3, MINING, CHASSIS_VECTOR).act(CHASSIS_VECTOR));
        assertFalse(basic(mask, 3, MINING, CHASSIS_VECTOR).canUp(0));
        assertEquals(Wait.NOTHING, basic(mask, 3, MINING).waits());
    }

    @Test
    void aBasicLabStartsOnSomethingItCanDo() {
        var first = done(java.util.Arrays.stream(ResearchNode.values()).filter(node -> node.age() <= 2).toArray(ResearchNode[]::new));
        assertNull(basic(first, 3, null).start());
        assertTrue(lab(first, 3, null).start().age() == 3);
    }

    /** Nobody finds a project, they finish it. */
    @Test
    void finishedResearchIsCalledComplete() throws Exception {
        try (var in = new java.io.InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), java.nio.charset.StandardCharsets.UTF_8)) {
            var texts = com.google.gson.JsonParser.parseReader(in).getAsJsonObject();
            assertEquals("Research complete", texts.get("screen.wrights.lab_found").getAsString());
            assertEquals("Research complete: %s", texts.get("message.wrights.research_done").getAsString());
            texts.entrySet().stream().filter(text -> text.getKey().contains("research") || text.getKey().contains("lab_") || text.getKey().contains("age_"))
                    .forEach(text -> assertEquals(false, text.getValue().getAsString().toLowerCase(java.util.Locale.ROOT).contains("found"), text.toString()));
        }
    }

    @Test
    void onlyALabThatLacksPowerSaysSo() {
        assertEquals(Wait.POWER, new ResearchMapRules(ResearchSet.EMPTY, 2, CORE_RANGER, List.of(), true, Wait.POWER, 5, true).waits());
        assertEquals(Wait.SAMPLES, new ResearchMapRules(ResearchSet.EMPTY, 2, CORE_RANGER, List.of(), true, Wait.POWER, 5, false).waits(), "Another lab lacks power, this one samples");
        assertEquals(Wait.LAB, new ResearchMapRules(done(CORE_RANGER), 3, CORE_VECTOR, List.of(), true, Wait.POWER, 2, false).waits());
    }
}
