package com.wrights.research;

import static com.wrights.research.ResearchNode.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.wrights.research.ResearchNode.Branch;

class AgesTest {
    @Test
    void everyProjectHasItsAge() {
        List<Set<ResearchNode>> ages = List.of(
                EnumSet.of(MODULES, SHAPE, BLUEPRINTS, EXCHANGE, MINING, PERSONAL_PORT, SOLAR),
                EnumSet.of(MIRROR, SCANNING, CHASSIS_RANGER, ROTOR_RANGER, FABRICATOR_RANGER, CORE_RANGER, KINETIC,
                        ENERGY_UPGRADE_1, BAY_UPGRADE_1, ASSEMBLER_FAST_1, RESEARCH_LAB),
                EnumSet.of(CHASSIS_VECTOR, ROTOR_VECTOR, FABRICATOR_VECTOR, CORE_VECTOR, ENERGY_UPGRADE_2, BAY_UPGRADE_2, ASSEMBLER_FAST_2),
                EnumSet.of(CHASSIS_TEMPEST, ROTOR_TEMPEST, FABRICATOR_TEMPEST, CORE_TEMPEST, ENERGY_UPGRADE_3, BAY_UPGRADE_3,
                        ADVANCED_ASSEMBLER),
                EnumSet.of(CHASSIS_APEX, ROTOR_APEX, FABRICATOR_APEX, CORE_APEX, ASSEMBLER_HYPER, FUSION_CORE));
        int all = 0;
        for (int age = 1; age <= Ages.LAST; age++) {
            assertEquals(ages.get(age - 1), new HashSet<>(ofAge(age)), "age " + age);
            all += ofAge(age).size();
        }
        assertEquals(count(), all);
    }

    @Test
    void noProjectNeedsOneOfALaterAge() {
        for (ResearchNode node : values()) {
            for (ResearchNode need : node.needs()) {
                assertTrue(need.age() <= node.age(), node + " needs the later " + need);
            }
        }
    }

    @Test
    void everyProjectHasItsBranch() {
        assertEquals(Branch.CONTROLLER, EXCHANGE.branch());
        assertEquals(Branch.CONTROLLER, MIRROR.branch());
        assertEquals(Branch.WRIGHTS, CORE_APEX.branch());
        assertEquals(Branch.WRIGHTS, ASSEMBLER_FAST_2.branch());
        assertEquals(Branch.DIGGING, MODULES.branch());
        assertEquals(Branch.DIGGING, SCANNING.branch());
        assertEquals(Branch.PORTS, SOLAR.branch());
        assertEquals(Branch.PORTS, BAY_UPGRADE_3.branch());
    }

    @Test
    void aProjectOpensTheOnesThatNeedIt() {
        assertEquals(List.of(CHASSIS_VECTOR, ASSEMBLER_FAST_1), CHASSIS_RANGER.opens());
        assertEquals(List.of(SCANNING), MINING.opens());
        assertEquals(List.of(FUSION_CORE), CORE_APEX.opens());
        assertTrue(FUSION_CORE.opens().isEmpty());
    }

    @Test
    void aLaterAgeKeepsAProjectClosed() {
        assertTrue(MIRROR.available(BLUEPRINTS.bit()));
        assertFalse(MIRROR.available(BLUEPRINTS.bit(), 1));
        assertTrue(MIRROR.available(BLUEPRINTS.bit(), 2));
        assertFalse(MIRROR.available(0L, 5));
    }

    @Test
    void theSavedMaskHasRoomForMore() {
        assertTrue(count() <= 60, "The done mask is a long: more than 60 projects need a new way to save and send it");
    }

    /** Worlds and packets from before the project was added hold the others at these places. */
    @Test
    void newProjectsComeAfterAllTheOthers() {
        assertEquals(34, RESEARCH_LAB.ordinal());
        assertEquals(35, ADVANCED_ASSEMBLER.ordinal());
        assertEquals(36, ASSEMBLER_HYPER.ordinal());
        assertEquals(37, FUSION_CORE.ordinal());
        assertEquals(count() - 1, FUSION_CORE.ordinal());
        assertEquals(0, SHAPE.ordinal());
        assertEquals(7, CHASSIS_RANGER.ordinal());
        assertEquals(25, PERSONAL_PORT.ordinal());
        assertEquals(33, BAY_UPGRADE_3.ordinal());
    }

    @Test
    void onlyTheRangerAgeHasAProjectItCannotBeLeftWithout() {
        assertEquals(RESEARCH_LAB, Ages.key(2));
        for (int age : new int[] {1, 3, 4, 5}) {
            org.junit.jupiter.api.Assertions.assertNull(Ages.key(age));
        }
        assertEquals(List.of(FABRICATOR_RANGER, CORE_RANGER), RESEARCH_LAB.needs());
        assertEquals(12, RESEARCH_LAB.samples());
        assertEquals("research_lab", RESEARCH_LAB.id());
    }

    @Test
    void threeQuartersAreRoundedUp() {
        assertEquals(6, Ages.needed(1, 75));
        assertEquals(9, Ages.needed(2, 75));
        assertEquals(6, Ages.needed(3, 75));
        assertEquals(6, Ages.needed(4, 75));
        assertEquals(7, Ages.needed(1, 100));
        assertEquals(0, Ages.needed(1, 0));
        assertEquals(7, Ages.needed(1, 400));
    }

    @Test
    void foundCountsOnlyThatAge() {
        assertEquals(2, Ages.found(1, SHAPE.bit() | MINING.bit() | CORE_RANGER.bit()));
        assertEquals(1, Ages.found(2, SHAPE.bit() | MINING.bit() | CORE_RANGER.bit()));
    }

    @Test
    void goalsAreMetOnlyWhenAllAre() {
        assertTrue(new Ages.Goals(500, 500, true, 6, 6, true).met());
        assertFalse(new Ages.Goals(499, 500, true, 6, 6, true).met());
        assertFalse(new Ages.Goals(500, 500, false, 6, 6, true).met());
        assertFalse(new Ages.Goals(500, 500, true, 5, 6, true).met());
        assertFalse(new Ages.Goals(500, 500, true, 6, 6, false).met());
    }

    @Test
    void everyAgeHasItsNameAndColour() {
        assertEquals("research.wrights.age.scout", Ages.nameKey(1));
        assertEquals("research.wrights.age.apex", Ages.nameKey(5));
        assertEquals(0xFFF08A3C, Ages.color(1));
        assertEquals(0xFFCFD8E0, Ages.color(2));
        assertEquals(0xFFFFC83D, Ages.color(3));
        assertEquals(0xFFB46CFF, Ages.color(4));
        assertEquals(0xFF22E0F2, Ages.color(5));
    }
}
