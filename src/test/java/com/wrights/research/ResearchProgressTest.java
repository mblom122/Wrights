package com.wrights.research;

import com.wrights.platform.Nbt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ResearchProgressTest {
    @Test
    void largeRestoredProgressFinishesWithoutWrapping() {
        ResearchProgress progress = new ResearchProgress();
        progress.restore(ResearchNode.SHAPE, 1, Integer.MAX_VALUE);
        assertTrue(progress.add(ResearchNode.SHAPE, 4));
        assertTrue(progress.has(ResearchNode.SHAPE));
    }

    /** Works a project to the end the way a lab does, one sample at a time. */
    private static void research(ResearchProgress progress, ResearchNode node) {
        int cost = node.cost(1, 100);
        for (int i = 1; i < cost; i++) {
            assertFalse(progress.add(node, cost), node + " finished early at sample " + i);
        }
        assertTrue(progress.add(node, cost), node + " did not finish on its last sample");
    }

    @Test
    void aProjectWithNothingAboveItCanStartAtOnce() {
        assertTrue(ResearchNode.MINING.available(ResearchSet.EMPTY));
        assertFalse(ResearchNode.MODULES.available(ResearchSet.EMPTY), "It opens nothing now");
        assertTrue(ResearchNode.SOLAR.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.PERSONAL_PORT.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.ENERGY_UPGRADE_1.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.BAY_UPGRADE_1.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.CHASSIS_RANGER.available(ResearchSet.EMPTY));
    }

    @Test
    void buildToolsUnlockInTwoSteps() {
        assertTrue(ResearchNode.SHAPE.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.BLUEPRINTS.available(ResearchSet.EMPTY));
        assertFalse(ResearchNode.EXCHANGE.available(ResearchSet.of(ResearchNode.BLUEPRINTS)));
        assertTrue(ResearchNode.EXCHANGE.available(ResearchSet.of(ResearchNode.SHAPE)));
        assertFalse(ResearchNode.MIRROR.available(ResearchSet.of(ResearchNode.SHAPE)));
        assertTrue(ResearchNode.MIRROR.available(ResearchSet.of(ResearchNode.BLUEPRINTS)));
    }

    @Test
    void aProjectWaitsForEverythingItBuildsOn() {
        assertFalse(ResearchNode.SCANNING.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.SCANNING.available(ResearchSet.of(ResearchNode.MINING, ResearchNode.ORE_PING)));
        assertFalse(ResearchNode.SCANNING.available(ResearchSet.of(ResearchNode.MODULES)));
        assertTrue(ResearchNode.SCANNING.available(ResearchSet.of(ResearchNode.MINING, ResearchNode.ORE_PING, ResearchNode.MODULES)), "Old worlds have both");
        assertFalse(ResearchNode.ENERGY_UPGRADE_3.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.ENERGY_UPGRADE_3.available(ResearchSet.of(ResearchNode.ENERGY_UPGRADE_2)));
        assertFalse(ResearchNode.ENERGY_UPGRADE_2.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.ENERGY_UPGRADE_2.available(ResearchSet.of(ResearchNode.ENERGY_UPGRADE_1)));
        assertFalse(ResearchNode.BAY_UPGRADE_2.available(ResearchSet.of(ResearchNode.ENERGY_UPGRADE_1)));
        assertTrue(ResearchNode.BAY_UPGRADE_2.available(ResearchSet.of(ResearchNode.BAY_UPGRADE_1)));
        assertFalse(ResearchNode.ROTOR_VECTOR.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.ROTOR_VECTOR.available(ResearchSet.of(ResearchNode.ROTOR_RANGER)));
    }

    @Test
    void theAdvancedAssemblerComesAfterVectorAndHyperSpeedAfterApex() {
        ResearchSet below = ResearchSet.of(ResearchNode.CHASSIS_RANGER);
        assertFalse(ResearchNode.ADVANCED_ASSEMBLER.available(below));
        assertTrue(ResearchNode.ADVANCED_ASSEMBLER.available(below.with(ResearchNode.CHASSIS_VECTOR)));
        assertFalse(ResearchNode.ASSEMBLER_HYPER.available(ResearchSet.of(ResearchNode.ADVANCED_ASSEMBLER)));
        assertFalse(ResearchNode.ASSEMBLER_HYPER.available(ResearchSet.of(ResearchNode.CHASSIS_APEX)));
        assertTrue(ResearchNode.ASSEMBLER_HYPER.available(ResearchSet.of(ResearchNode.ADVANCED_ASSEMBLER, ResearchNode.CHASSIS_APEX)));
    }

    @Test
    void aFinishedProjectIsNoLongerOnOffer() {
        assertFalse(ResearchNode.MINING.available(ResearchSet.of(ResearchNode.MINING)));
        assertFalse(ResearchNode.MINING.available(ResearchSet.all()));
    }

    @Test
    void theTreeHasNoLoops() {
        // Take what builds on nothing that is left, again and again: a loop would never be taken.
        Set<ResearchNode> left = new HashSet<>(java.util.List.of(ResearchNode.values()));
        while (left.removeIf(node -> node.needs().stream().noneMatch(left::contains))) {
            assertNotNull(left);
        }
        assertTrue(left.isEmpty(), "These wait for each other: " + left);
    }

    @Test
    void idsAreUniqueAndFoundAgain() {
        Set<String> seen = new HashSet<>();
        for (ResearchNode node : ResearchNode.values()) {
            assertTrue(seen.add(node.id()), "two projects share the id " + node.id());
            assertEquals(node, ResearchNode.byId(node.id()));
            assertEquals(node, ResearchNode.at(node.ordinal()));
        }
        assertNull(ResearchNode.byId("no_such_project"));
        assertNull(ResearchNode.at(-1));
        assertNull(ResearchNode.at(ResearchNode.count()));
    }

    @Test
    void everyPartTierAboveScoutHasAProject() {
        for (ResearchNode.Group group : new ResearchNode.Group[] {ResearchNode.Group.CHASSIS, ResearchNode.Group.ROTOR,
                ResearchNode.Group.FABRICATOR, ResearchNode.Group.CORE}) {
            assertNull(ResearchNode.partTier(group, 1));
            for (int tier = 2; tier <= 5; tier++) {
                ResearchNode node = ResearchNode.partTier(group, tier);
                assertNotNull(node, group + " tier " + tier);
                assertEquals(tier, node.tier());
                assertEquals(group, node.group());
            }
        }
    }

    @Test
    void costFollowsTheServerPercentage() {
        assertEquals(12, ResearchNode.SCANNING.cost(1, 100));
        assertEquals(24, ResearchNode.SCANNING.cost(1, 200));
        assertEquals(6, ResearchNode.SCANNING.cost(1, 50));
        // Rounded up, and never free.
        assertEquals(1, ResearchNode.MINING.cost(1, 1));
        assertEquals(2, ResearchNode.MINING.cost(1, 26));
        assertEquals(1, ResearchNode.MINING.cost(1, 0));
    }

    @Test
    void samplesAddUpToTheCostAndThenTheProjectIsDone() {
        ResearchProgress progress = new ResearchProgress();
        int cost = ResearchNode.MINING.cost(1, 100);
        assertFalse(progress.add(ResearchNode.MINING, cost));
        assertEquals(1, progress.points(ResearchNode.MINING, cost));
        assertFalse(progress.has(ResearchNode.MINING));
        for (int i = 2; i < cost; i++) {
            assertFalse(progress.add(ResearchNode.MINING, cost));
        }
        assertTrue(progress.add(ResearchNode.MINING, cost));
        assertTrue(progress.has(ResearchNode.MINING));
        assertEquals(cost, progress.points(ResearchNode.MINING, cost));
    }

    @Test
    void aLabCannotSkipAheadInTheTree() {
        ResearchProgress progress = new ResearchProgress();
        int cost = ResearchNode.SCANNING.cost(1, 100);
        for (int i = 0; i < cost * 2; i++) {
            assertFalse(progress.add(ResearchNode.SCANNING, cost));
        }
        assertFalse(progress.has(ResearchNode.SCANNING));
        assertEquals(0, progress.points(ResearchNode.SCANNING, cost));
        assertTrue(progress.empty());

        research(progress, ResearchNode.MINING);
        assertFalse(progress.add(ResearchNode.SCANNING, cost));
        assertEquals(0, progress.points(ResearchNode.SCANNING, cost));

        research(progress, ResearchNode.ORE_PING);
        progress.setAge(2);
        research(progress, ResearchNode.SCANNING);
        assertTrue(progress.has(ResearchNode.SCANNING));
    }

    @Test
    void aFinishedProjectTakesNoMoreSamples() {
        ResearchProgress progress = new ResearchProgress();
        research(progress, ResearchNode.MINING);
        assertFalse(progress.add(ResearchNode.MINING, ResearchNode.MINING.cost(1, 100)));
        assertEquals(0, progress.saved(ResearchNode.MINING));
    }

    @Test
    void twoLabsOnOneProjectShareItsSamples() {
        // Two labs are two callers of add; the project needs the same samples in total.
        ResearchProgress progress = new ResearchProgress();
        int cost = ResearchNode.PERSONAL_PORT.cost(1, 100);
        int used = 0;
        boolean done = false;
        while (!done) {
            done = progress.add(ResearchNode.PERSONAL_PORT, cost);
            used++;
            if (!done) {
                done = progress.add(ResearchNode.PERSONAL_PORT, cost);
                used++;
            }
        }
        assertEquals(cost, used);
    }

    @Test
    void switchingProjectsKeepsTheSamplesAlreadyIn() {
        ResearchProgress progress = new ResearchProgress();
        progress.add(ResearchNode.MINING, 4);
        progress.add(ResearchNode.MINING, 4);
        progress.add(ResearchNode.SOLAR, 4);
        assertEquals(2, progress.points(ResearchNode.MINING, 4));
        assertEquals(1, progress.points(ResearchNode.SOLAR, 4));
    }

    @Test
    void aLowerCostFinishesOnTheNextSample() {
        // The server made research cheaper while a project was part done.
        ResearchProgress progress = new ResearchProgress();
        progress.setAge(2);
        for (int i = 0; i < 10; i++) {
            progress.add(ResearchNode.CHASSIS_VECTOR.needs().get(0), 100);
        }
        ResearchNode first = ResearchNode.CHASSIS_VECTOR.needs().get(0);
        assertEquals(3, progress.points(first, 4), "a part-done project never reads as full");
        assertTrue(progress.add(first, 4));
    }

    @Test
    void aCommandCanGrantAndTakeBack() {
        ResearchProgress progress = new ResearchProgress();
        assertTrue(progress.finish(ResearchNode.ENERGY_UPGRADE_3));
        assertFalse(progress.finish(ResearchNode.ENERGY_UPGRADE_3));
        assertTrue(progress.has(ResearchNode.ENERGY_UPGRADE_3));
        assertFalse(progress.has(ResearchNode.ENERGY_UPGRADE_2));

        assertTrue(progress.forget(ResearchNode.ENERGY_UPGRADE_3));
        assertFalse(progress.forget(ResearchNode.ENERGY_UPGRADE_3));
        assertFalse(progress.has(ResearchNode.ENERGY_UPGRADE_3));
        assertTrue(progress.empty());
    }

    @Test
    void retiredPortTiersMapToUpgradeLevels() {
        assertEquals(java.util.List.of(ResearchNode.ENERGY_UPGRADE_1, ResearchNode.BAY_UPGRADE_1), ResearchNode.retired("port_mk2"));
        assertEquals(java.util.List.of(ResearchNode.ENERGY_UPGRADE_1, ResearchNode.BAY_UPGRADE_1), ResearchNode.retired("wrightport_mk2"));
        assertTrue(ResearchNode.retired("wrightport_mk3").contains(ResearchNode.BAY_UPGRADE_2));
        assertTrue(ResearchNode.retired("port_mk3").contains(ResearchNode.ENERGY_UPGRADE_2));
        assertTrue(ResearchNode.retired("mining").isEmpty());
    }

    @Test
    void takingAProjectBackAlsoDropsItsSamples() {
        ResearchProgress progress = new ResearchProgress();
        progress.add(ResearchNode.MINING, 4);
        assertTrue(progress.forget(ResearchNode.MINING));
        assertEquals(0, progress.points(ResearchNode.MINING, 4));
        assertTrue(progress.empty());
    }

    @Test
    void savedSamplesComeBackAfterALoad() {
        ResearchProgress before = new ResearchProgress();
        research(before, ResearchNode.MINING);
        before.add(ResearchNode.SOLAR, 4);
        before.add(ResearchNode.SOLAR, 4);

        ResearchProgress after = new ResearchProgress();
        for (ResearchNode node : ResearchNode.values()) {
            if (before.has(node)) {
                after.finish(node);
            } else {
                after.restore(node, 1, before.saved(node));
            }
        }
        assertEquals(before.mask(), after.mask());
        assertEquals(2, after.points(ResearchNode.SOLAR, 4));
        assertEquals(0, after.saved(ResearchNode.MINING));
        assertNotNull(ResearchNode.byId(ResearchNode.MODULES.id()));
    }

    /** Each level is worked on by itself: its own price, its own samples, and none of the next when it is done. */
    @Test
    void levelsAreDoneOneByOne() {
        ResearchProgress progress = new ResearchProgress();
        progress.setAge(5);
        progress.finish(ResearchNode.FABRICATOR_APEX);
        int before = 0;
        for (int level = 1; level <= 11; level++) {
            assertEquals(level, ResearchNode.WORK_APEX.next(progress.mask()));
            int cost = ResearchNode.WORK_APEX.cost(level, 100);
            assertTrue(cost > before, "Level " + level + " costs " + cost);
            before = cost;
            for (int i = 1; i < cost; i++) {
                assertFalse(progress.add(ResearchNode.WORK_APEX, cost));
            }
            assertEquals(cost - 1, progress.points(ResearchNode.WORK_APEX, cost));
            assertFalse(progress.has(ResearchNode.WORK_APEX));
            assertTrue(progress.add(ResearchNode.WORK_APEX, cost));
            assertEquals(level, progress.level(ResearchNode.WORK_APEX));
            assertEquals(0, progress.saved(ResearchNode.WORK_APEX));
        }
        assertTrue(progress.has(ResearchNode.WORK_APEX));
        assertFalse(progress.add(ResearchNode.WORK_APEX, 1), "It is full");
    }

    @Test
    void aLaterLevelCanNeedMore() {
        ResearchProgress progress = new ResearchProgress();
        progress.setAge(5);
        progress.finish(ResearchNode.RESONANCE_OVERDRIVE_1);
        assertTrue(progress.add(ResearchNode.STRONGER_OVERDRIVE, 1));
        assertFalse(progress.add(ResearchNode.STRONGER_OVERDRIVE, 1), "The second needs the Apex Power Core");
        progress.finish(ResearchNode.CORE_APEX);
        assertTrue(progress.add(ResearchNode.STRONGER_OVERDRIVE, 1));
        assertEquals(2, progress.level(ResearchNode.STRONGER_OVERDRIVE));
    }

    @Test
    void levelsAreTakenAwayFromTheTop() {
        ResearchProgress progress = new ResearchProgress();
        assertTrue(progress.finish(ResearchNode.WORK_APEX, 7));
        assertFalse(progress.finish(ResearchNode.WORK_APEX, 5), "They have it");
        assertTrue(progress.forget(ResearchNode.WORK_APEX, 4));
        assertEquals(3, progress.level(ResearchNode.WORK_APEX));
        assertFalse(progress.forget(ResearchNode.WORK_APEX, 5));
        assertTrue(progress.forget(ResearchNode.WORK_APEX));
        assertTrue(progress.empty());
    }

    @Test
    void nothingHappensForNoProject() {
        ResearchProgress progress = new ResearchProgress();
        assertFalse(progress.add(null, 4));
        assertFalse(progress.finish(null));
        assertFalse(progress.forget(null));
        assertFalse(progress.has(null));
        assertEquals(0, progress.points(null, 4));
        assertEquals(0, progress.saved(null));
        progress.restore(null, 1, 3);
        assertTrue(progress.empty());
    }

    @Test
    void aProjectOfALaterAgeTakesNoSamples() {
        ResearchProgress progress = new ResearchProgress();
        assertFalse(progress.add(ResearchNode.CORE_RANGER, 1));
        assertTrue(progress.empty());
        progress.setAge(2);
        assertTrue(progress.add(ResearchNode.CORE_RANGER, 1));
    }

    @Test
    void onlyAFullWrightOfTheAgeCountsAsFlown() {
        ResearchProgress progress = new ResearchProgress();
        progress.placed(3, 0);
        assertEquals(3, progress.built());
        assertFalse(progress.flown());
        progress.placed(1, 1);
        assertTrue(progress.flown());
        progress.setAge(3);
        progress.placed(1, 2);
        assertFalse(progress.flown());
        progress.placed(1, 4);
        assertTrue(progress.flown(), "A better wright counts too");
        // One weak block does not take it back.
        progress.placed(1, 1);
        assertTrue(progress.flown());
    }

    @Test
    void builtBlocksNeverWrap() {
        ResearchProgress progress = new ResearchProgress();
        progress.placed(Integer.MAX_VALUE, 1);
        progress.placed(Integer.MAX_VALUE, 1);
        assertTrue(progress.built() > 0);
        progress.placed(-5, 1);
        assertTrue(progress.built() > 0);
    }

    @Test
    void theNextAgeStartsCountingAgain() {
        ResearchProgress progress = new ResearchProgress();
        research(progress, ResearchNode.MINING);
        progress.placed(700, 1);
        assertTrue(progress.advance());
        assertEquals(2, progress.age());
        assertEquals(0, progress.built());
        assertFalse(progress.flown());
        assertTrue(progress.has(ResearchNode.MINING));
        assertTrue(progress.advance());
        assertTrue(progress.advance());
        assertTrue(progress.advance());
        assertEquals(5, progress.age());
        progress.placed(9, 5);
        assertFalse(progress.advance());
        assertEquals(5, progress.age());
        assertEquals(9, progress.built());
    }

    @Test
    void anAgeOutsideTheFiveIsPulledIn() {
        ResearchProgress progress = new ResearchProgress();
        progress.setAge(0);
        assertEquals(1, progress.age());
        progress.setAge(9);
        assertEquals(5, progress.age());
    }

    @Test
    void builtBlocksAloneAreWorthSaving() {
        ResearchProgress progress = new ResearchProgress();
        assertTrue(progress.empty());
        progress.placed(1, 0);
        assertFalse(progress.empty());
        ResearchProgress later = new ResearchProgress();
        later.setAge(2);
        assertFalse(later.empty());
    }

    @Test
    void anOldWorldStartsAtTheAgeOfItsBestPart() {
        ResearchProgress progress = new ResearchProgress();
        assertEquals(1, progress.impliedAge());
        // Only parts count: these could be had at once before there were ages.
        progress.finish(ResearchNode.MIRROR);
        progress.finish(ResearchNode.ENERGY_UPGRADE_3);
        assertEquals(1, progress.impliedAge());
        progress.finish(ResearchNode.CORE_VECTOR);
        progress.finish(ResearchNode.CHASSIS_RANGER);
        assertEquals(3, progress.impliedAge());
    }

    private static net.minecraft.nbt.CompoundTag oldWorld(java.util.UUID player, String... done) {
        var entry = new net.minecraft.nbt.CompoundTag();
        Nbt.putUUID(entry, "id", player);
        var list = new net.minecraft.nbt.ListTag();
        for (String id : done) {
            list.add(net.minecraft.nbt.StringTag.valueOf(id));
        }
        entry.put("done", list);
        var points = new net.minecraft.nbt.CompoundTag();
        points.putInt("chassis_tempest", 7);
        entry.put("points", points);
        var players = new net.minecraft.nbt.ListTag();
        players.add(entry);
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.put("players", players);
        return tag;
    }

    @Test
    void anOldWorldKeepsEverythingAndGetsItsAge() {
        var player = java.util.UUID.randomUUID();
        ResearchLedger ledger = ResearchLedger.load(oldWorld(player, "chassis_ranger", "chassis_vector", "energy_upgrade_3", "mirror"), null);
        assertEquals(3, ledger.age(player));
        assertTrue(ledger.has(player, ResearchNode.CHASSIS_VECTOR));
        assertTrue(ledger.has(player, ResearchNode.ENERGY_UPGRADE_3), "Finished projects of a later age stay finished");
        assertTrue(ledger.has(player, ResearchNode.MIRROR));
        assertEquals(7, ledger.points(player, ResearchNode.CHASSIS_TEMPEST, 16));
        assertEquals(1, ResearchLedger.load(oldWorld(player, "mirror"), null).age(player));
    }

    /** An age has more projects now, so the next one asks for more of them. Whoever was past it already stays past it. */
    @Test
    void aPlayerWhoReachedAnAgeBeforeItGotMoreProjectsKeepsThatAge() {
        var player = java.util.UUID.randomUUID();
        for (int age = 1; age <= 5; age++) {
            // Seven of the Vector age's projects were enough before Chest Space I; eight are asked for now.
            var tag = oldWorld(player, "chassis_vector", "rotor_vector", "fabricator_vector", "core_vector", "energy_upgrade_2", "bay_upgrade_2", "assembler_fast_2");
            Nbt.getCompound(Nbt.getList(tag, "players", net.minecraft.nbt.Tag.TAG_COMPOUND), 0).putInt("age", age);
            ResearchLedger ledger = ResearchLedger.load(tag, null);
            assertEquals(age, ledger.age(player), "age " + age);
            assertEquals(age, ResearchLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), null), null).age(player), "age " + age + " after saving");
            assertFalse(ledger.has(player, ResearchNode.CHEST_SPACE_1));
            assertEquals(age >= 3, ResearchNode.CHEST_SPACE_1.available(ledger.mask(player).with(ResearchNode.CHEST_TAGS).with(ResearchNode.WRIGHTS_CHESTS), ledger.age(player)));
        }
    }

    @Test
    void aPlayerFromBeforeTheBasicLabKeepsTheResearchLab() {
        var player = java.util.UUID.randomUUID();
        assertTrue(ResearchLedger.load(oldWorld(player, "mirror"), null).has(player, ResearchNode.RESEARCH_LAB));
        assertFalse(ResearchLedger.load(oldWorld(player), null).has(player, ResearchNode.RESEARCH_LAB), "Nothing was finished");
        for (int age = 1; age <= 5; age++) {
            var tag = oldWorld(player, "mining");
            Nbt.getCompound(Nbt.getList(tag, "players", net.minecraft.nbt.Tag.TAG_COMPOUND), 0).putInt("age", age);
            ResearchLedger ledger = ResearchLedger.load(tag, null);
            assertEquals(age >= 3, ledger.has(player, ResearchNode.RESEARCH_LAB), "age " + age);
            assertEquals(age, ledger.age(player));
        }
    }

    @Test
    void theLedgerSavesTheAgeAsItIs() {
        var player = java.util.UUID.randomUUID();
        ResearchLedger ledger = ResearchLedger.load(oldWorld(player, "chassis_vector"), null);
        ledger.setAge(player, 2);
        ledger.placed(player, 40, 2);
        ResearchLedger again = ResearchLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), null), null);
        assertEquals(2, again.age(player), "A saved age is not worked out again");
        assertEquals(40, again.built(player));
        assertTrue(again.flown(player));

        var builder = java.util.UUID.randomUUID();
        again.placed(builder, 5, 0);
        assertEquals(5, ResearchLedger.load(again.save(new net.minecraft.nbt.CompoundTag(), null), null).built(builder));
        assertEquals(1, again.age(null));
    }
}
