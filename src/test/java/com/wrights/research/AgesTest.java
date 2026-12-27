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
                EnumSet.of(MODULES, SHAPE, BLUEPRINTS, EXCHANGE, MINING, PERSONAL_PORT, SOLAR, CHEST_TAGS, KEEP_BLOCKS, ORE_PING, WORK_SCOUT),
                EnumSet.of(MIRROR, SCANNING, CHASSIS_RANGER, ROTOR_RANGER, FABRICATOR_RANGER, CORE_RANGER, KINETIC,
                        ENERGY_UPGRADE_1, BAY_UPGRADE_1, ASSEMBLER_FAST_1, RESEARCH_LAB, HOTTER_BURN_1, RANGER_SOLAR_PANEL, WRIGHTS_CHESTS, FORTUNE_1, SILK_TOUCH, STACK_UPGRADE_1, METALS_LENS, WORK_RANGER),
                EnumSet.of(CHASSIS_VECTOR, ROTOR_VECTOR, FABRICATOR_VECTOR, CORE_VECTOR, ENERGY_UPGRADE_2, BAY_UPGRADE_2, ASSEMBLER_FAST_2, HOTTER_BURN_2, VECTOR_SOLAR_PANEL, CHEST_SPACE_1, FORTUNE_2, STACK_UPGRADE_2, HARVEST, MACHINE_FEEDING, SURVEY, MINERALS_LENS, WORK_VECTOR, WORMHOLE),
                EnumSet.of(CHASSIS_TEMPEST, ROTOR_TEMPEST, FABRICATOR_TEMPEST, CORE_TEMPEST, ENERGY_UPGRADE_3, BAY_UPGRADE_3,
                        ADVANCED_ASSEMBLER, HOTTER_BURN_3, TEMPEST_SOLAR_PANEL, CARRY, CRYSTAL_GENERATOR, RESONANCE_OVERDRIVE_1, BEAM_LINKS, CHEST_SPACE_2, STACK_UPGRADE_3, STANDING_ORDER, GEMS_LENS, WORK_TEMPEST),
                EnumSet.of(CHASSIS_APEX, ROTOR_APEX, FABRICATOR_APEX, CORE_APEX, ASSEMBLER_HYPER, FUSION_CORE, APEX_SOLAR_PANEL, STRONGER_OVERDRIVE, STRONGER_BEAMS, CHEST_SPACE_3, FORTUNE_3, TOOL_SLOT, STACK_UPGRADE_4, DEEP_SCAN, DEEP_LENS, WORK_APEX, APEX_WORMHOLE));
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
        assertEquals(Branch.POWER, HOTTER_BURN_1.branch());
        assertEquals(Branch.POWER, HOTTER_BURN_3.branch());
        assertEquals(Branch.POWER, RANGER_SOLAR_PANEL.branch());
        assertEquals(Branch.POWER, APEX_SOLAR_PANEL.branch());
        assertEquals(Branch.STORAGE, CHEST_TAGS.branch());
        assertEquals(Branch.STORAGE, WRIGHTS_CHESTS.branch());
        assertEquals(Branch.STORAGE, MACHINE_FEEDING.branch());
        assertEquals(3, MACHINE_FEEDING.age());
        assertEquals(List.of(CHEST_TAGS), MACHINE_FEEDING.needs());
    }

    @Test
    void aProjectOpensTheOnesThatNeedIt() {
        assertEquals(List.of(CHASSIS_VECTOR, ASSEMBLER_FAST_1), CHASSIS_RANGER.opens());
        assertEquals(List.of(SCANNING, KEEP_BLOCKS, ORE_PING), MINING.opens());
        assertEquals(List.of(FUSION_CORE, APEX_WORMHOLE, STRONGER_OVERDRIVE), CORE_APEX.opens());
        assertTrue(FUSION_CORE.opens().isEmpty());
    }

    /** All wrights use the first one. The second one is for whole Apex only, and comes after everything they are built of. */
    @Test
    void theWormholesComeInTheirOrder() {
        assertEquals(List.of(APEX_WORMHOLE), WORMHOLE.opens());
        assertEquals(List.of(WORMHOLE, CHASSIS_APEX, ROTOR_APEX, CORE_APEX, WORK_APEX), APEX_WORMHOLE.needs());
        assertTrue(APEX_WORMHOLE.opens().isEmpty());
        assertEquals(Branch.WRIGHTS, WORMHOLE.branch());
        assertEquals(Branch.WRIGHTS, APEX_WORMHOLE.branch());
        for (ResearchNode without : APEX_WORMHOLE.needs()) {
            var rest = EnumSet.copyOf(APEX_WORMHOLE.needs());
            rest.remove(without);
            assertFalse(APEX_WORMHOLE.available(ResearchSet.of(rest.toArray(ResearchNode[]::new)), 5), "Without " + without);
        }
        // Three of the eleven Head Boosts are enough, as before there were eleven.
        var most = ResearchSet.of(WORMHOLE, CHASSIS_APEX, ROTOR_APEX, CORE_APEX);
        assertFalse(APEX_WORMHOLE.available(most.with(WORK_APEX, 2), 5));
        assertTrue(APEX_WORMHOLE.available(most.with(WORK_APEX, 3), 5));
    }

    /** Tagging chests comes in the first age and the mod's own chests in the second, after it. */
    @Test
    void theStorageProjectsComeInTheirOrder() {
        assertEquals(1, CHEST_TAGS.age());
        assertEquals(2, WRIGHTS_CHESTS.age());
        assertTrue(CHEST_TAGS.needs().isEmpty());
        assertEquals(List.of(CHEST_TAGS), WRIGHTS_CHESTS.needs());
        assertEquals(List.of(WRIGHTS_CHESTS, MACHINE_FEEDING), CHEST_TAGS.opens());
        // Feeding machines needs tagging only, and waits for the Vector age.
        assertFalse(MACHINE_FEEDING.available(ResearchSet.of(CHEST_TAGS), 2));
        assertTrue(MACHINE_FEEDING.available(ResearchSet.of(CHEST_TAGS), 3));
        assertFalse(MACHINE_FEEDING.available(ResearchSet.EMPTY, 5));
        assertTrue(CHEST_TAGS.available(ResearchSet.EMPTY, 1));
        assertFalse(WRIGHTS_CHESTS.available(ResearchSet.of(CHEST_TAGS), 1));
        assertTrue(WRIGHTS_CHESTS.available(ResearchSet.of(CHEST_TAGS), 2));
        assertFalse(WRIGHTS_CHESTS.available(ResearchSet.EMPTY, 5));
        assertEquals(List.of(CHEST_TAGS, WRIGHTS_CHESTS, MACHINE_FEEDING), Group.STORAGE.nodes());
        assertTrue(slices().contains(Branch.STORAGE));
    }

    @Test
    void aLaterAgeKeepsAProjectClosed() {
        assertTrue(MIRROR.available(ResearchSet.of(BLUEPRINTS)));
        assertFalse(MIRROR.available(ResearchSet.of(BLUEPRINTS), 1));
        assertTrue(MIRROR.available(ResearchSet.of(BLUEPRINTS), 2));
        assertFalse(MIRROR.available(ResearchSet.EMPTY, 5));
    }

    /** Worlds hold these names. The order of the list and new names are free, but none of these may change or go without {@code retired}. */
    @Test
    void everyNameThatWasEverSavedIsStillKnown() {
        for (String id : ("shape blueprints exchange mirror mining modules scanning chassis_ranger chassis_vector chassis_tempest chassis_apex"
                + " assembler_fast_1 assembler_fast_2 rotor_ranger rotor_vector rotor_tempest rotor_apex fabricator_ranger fabricator_vector fabricator_tempest"
                + " fabricator_apex core_ranger core_vector core_tempest core_apex port_mk1 solar kinetic energy_upgrade_1 energy_upgrade_2 energy_upgrade_3"
                + " bay_upgrade_1 bay_upgrade_2 bay_upgrade_3 research_lab advanced_assembler assembler_hyper fusion_core hotter_burn_1 hotter_burn_2 hotter_burn_3 carry"
                + " keep_blocks fortune_1 fortune_2 fortune_3 silk_touch tool_slot harvest ore_ping metals_lens survey minerals_lens standing_order gems_lens deep_scan deep_lens work_scout_1 work_ranger_1 work_ranger_2"
                + " work_vector_1 work_vector_2 beam_links beam_links_2 beam_links_3 resonance_overdrive_1 resonance_overdrive resonance_overdrive_3 work_tempest_1 work_tempest_2 work_apex_1 work_apex_2 work_apex_3").split(" ")) {
            assertTrue(byName(id) != null || !retired(id).isEmpty(), id);
        }
        assertEquals(count(), java.util.Arrays.stream(values()).map(ResearchNode::id).distinct().count());
    }

    @Test
    void onlyTheRangerAgeHasAProjectItCannotBeLeftWithout() {
        assertEquals(RESEARCH_LAB, Ages.key(2));
        for (int age : new int[] {1, 3, 4, 5}) {
            org.junit.jupiter.api.Assertions.assertNull(Ages.key(age));
        }
        assertEquals(List.of(FABRICATOR_RANGER, CORE_RANGER), RESEARCH_LAB.needs());
        assertEquals(12, RESEARCH_LAB.samples(1));
        assertEquals("research_lab", RESEARCH_LAB.id());
    }

    @Test
    void threeQuartersAreRoundedUp() {
        assertEquals(8, Ages.needed(1, 75), "Of the ten that can be researched");
        assertEquals(15, Ages.needed(2, 75), "Of twenty, with the Metals Lens and two Head Boosts");
        assertEquals(15, Ages.needed(3, 75), "Of nineteen, with Harvest Crystals, Machine Feeding, Survey, the Minerals Lens, Wormhole and two Head Boosts");
        assertEquals(15, Ages.needed(4, 75), "Of nineteen, with Standing Order, the Gems Lens, Resonance Overdrive I and two Head Boosts");
        assertEquals(10, Ages.needed(1, 100));
        assertEquals(0, Ages.needed(1, 0));
        assertEquals(10, Ages.needed(1, 400));
    }

    /** Whoever had found enough with Controller Modules among them still has. */
    @Test
    void aProjectThatIsGoneIsNotCountedAndClosesNoAge() {
        var all = EnumSet.of(SHAPE, BLUEPRINTS, EXCHANGE, MINING, PERSONAL_PORT, SOLAR, CHEST_TAGS, KEEP_BLOCKS, ORE_PING, WORK_SCOUT);
        assertEquals(10, Ages.found(1, ResearchSet.of(all.toArray(ResearchNode[]::new)).with(MODULES)));
        for (var without : all) {
            var rest = EnumSet.copyOf(all);
            rest.remove(without);
            assertTrue(Ages.found(1, ResearchSet.of(rest.toArray(ResearchNode[]::new)).with(MODULES)) >= Ages.needed(1, 75), "Without " + without);
        }
    }

    /** A project with levels counts as many times as it has levels, so none of them can be left out of the last age, and half of it counts as half. */
    @Test
    void eachLevelCounts() {
        assertEquals(1, Ages.found(5, ResearchSet.EMPTY.with(WORK_APEX, 1)));
        assertEquals(11, Ages.found(5, ResearchSet.of(WORK_APEX)));
        assertEquals(places() - 1, java.util.stream.IntStream.rangeClosed(1, 5).map(age -> Ages.needed(age, 100)).sum(), "All but Controller Modules");
        assertEquals(Ages.needed(5, 100), Ages.found(5, ResearchSet.all()));
    }

    @Test
    void foundCountsOnlyThatAge() {
        assertEquals(2, Ages.found(1, ResearchSet.of(SHAPE, MINING, CORE_RANGER)));
        assertEquals(1, Ages.found(2, ResearchSet.of(SHAPE, MINING, CORE_RANGER)));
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
