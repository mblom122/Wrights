package com.wrights.research;

import com.wrights.platform.Nbt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** Research in saved worlds: from before, and from versions that know more projects than this one. */
class ResearchLedgerTest {
    private static final UUID PLAYER = new UUID(1, 2);

    private static ListTag names(String... names) {
        ListTag list = new ListTag();
        for (String name : names) {
            list.add(StringTag.valueOf(name));
        }
        return list;
    }

    private static List<String> names(ListTag list) {
        return list.stream().map(Tag::getAsString).toList();
    }

    /** A world as the version before this one saved it. */
    private static CompoundTag world(ListTag done, String target, ListTag queue) {
        CompoundTag player = new CompoundTag();
        Nbt.putUUID(player, "id", PLAYER);
        player.put("done", done);
        CompoundTag points = new CompoundTag();
        points.putInt("exchange", 3);
        player.put("points", points);
        player.putInt("age", 3);
        player.putInt("built", 420);
        player.putBoolean("flown", true);
        player.putString("target", target);
        player.put("queue", queue);
        ListTag players = new ListTag();
        players.add(player);
        CompoundTag tag = new CompoundTag();
        tag.put("players", players);
        return tag;
    }

    private static CompoundTag saved(ResearchLedger ledger) {
        return Nbt.getCompound(Nbt.getList(ledger.save(new CompoundTag(), null), "players", Tag.TAG_COMPOUND), 0);
    }

    /** Quarries gave their blocks before that was a project. A world saved since then has to find it. */
    @Test
    void onlyAnOldWorldGetsKeepTheBlocksForFree() {
        var ledger = new ResearchLedger();
        ledger.finish(PLAYER, ResearchNode.MINING);
        var again = ResearchLedger.load(ledger.save(new CompoundTag(), null), null);
        assertEquals(ResearchSet.of(ResearchNode.MINING), again.mask(PLAYER));
    }

    /** Resonance Overdrive was one project, which is the second of three now. Whoever has it gets the first one too, once. */
    @Test
    void anOldWorldWithResonanceOverdriveGetsTheFirstLevelToo() {
        var ledger = ResearchLedger.load(world(names("crystal_generator", "resonance_overdrive"), "exchange", names("resonance_overdrive_1")), null);
        assertTrue(ledger.has(PLAYER, ResearchNode.RESONANCE_OVERDRIVE_1));
        assertEquals(1, ledger.level(PLAYER, ResearchNode.STRONGER_OVERDRIVE));
        assertFalse(ledger.has(PLAYER, ResearchNode.STRONGER_OVERDRIVE));
        // A lab lets go of a project in the queue that is done already.
        var line = ledger.of(PLAYER).line();
        line.settle(ledger.mask(PLAYER), ledger.age(PLAYER));
        assertEquals(List.of(), line.waiting());
        assertFalse(line.target() == ResearchNode.RESONANCE_OVERDRIVE_1);
        // Without the second level nothing is given.
        ledger = ResearchLedger.load(world(names("crystal_generator"), "exchange", names()), null);
        assertFalse(ledger.has(PLAYER, ResearchNode.RESONANCE_OVERDRIVE_1));
        // A world saved since then has to find it: taken away again, it stays away.
        ledger.finish(PLAYER, ResearchNode.STRONGER_OVERDRIVE, 1);
        assertFalse(ResearchLedger.load(ledger.save(new CompoundTag(), null), null).has(PLAYER, ResearchNode.RESONANCE_OVERDRIVE_1));
    }

    /** Every Head Boost and every pair that is one project now: whoever had so many of them has that level, under the names they were always saved by. */
    @Test
    void whatWereProjectsOfTheirOwnAreLevelsNow() {
        String[][] old = {{"work_scout_1"}, {"work_ranger_1", "work_ranger_2"}, {"work_vector_1", "work_vector_2"}, {"work_tempest_1", "work_tempest_2"},
                {"work_apex_1", "work_apex_2", "work_apex_3"}, {"resonance_overdrive", "resonance_overdrive_3"}, {"beam_links_2", "beam_links_3"}};
        ResearchNode[] now = {ResearchNode.WORK_SCOUT, ResearchNode.WORK_RANGER, ResearchNode.WORK_VECTOR, ResearchNode.WORK_TEMPEST, ResearchNode.WORK_APEX,
                ResearchNode.STRONGER_OVERDRIVE, ResearchNode.STRONGER_BEAMS};
        for (int i = 0; i < old.length; i++) {
            for (int had = 0; had <= old[i].length; had++) {
                String[] done = java.util.Arrays.copyOf(old[i], had);
                var ledger = ResearchLedger.load(world(names(done), "", names()), null);
                assertEquals(had, ledger.level(PLAYER, now[i]), now[i] + " after " + had);
                var again = names(Nbt.getList(saved(ledger), "done", Tag.TAG_STRING));
                assertTrue(again.containsAll(List.of(done)), again.toString());
                assertEquals(ledger.mask(PLAYER), ResearchLedger.load(ledger.save(new CompoundTag(), null), null).mask(PLAYER));
            }
        }
    }

    /** One project of the old ones half done in the lab, and the one after it in the queue. */
    @Test
    void anOldHeadBoostHalfDoneAndQueuedGoesOnWhereItWas() {
        CompoundTag world = world(names("fabricator_apex", "work_apex_1"), "work_apex_2", names("work_apex_3", "mining", "beam_links_2", "beam_links_3", "work_ranger_1"));
        CompoundTag player = Nbt.getCompound(Nbt.getList(world, "players", Tag.TAG_COMPOUND), 0);
        Nbt.getList(player, "done", Tag.TAG_STRING).add(StringTag.valueOf("beam_links"));
        Nbt.getList(player, "done", Tag.TAG_STRING).add(StringTag.valueOf("fabricator_ranger"));
        player.putInt("age", 5);
        Nbt.getCompound(player, "points").putInt("work_apex_2", 17);
        Nbt.getCompound(player, "points").putInt("beam_links_2", 5);
        var ledger = ResearchLedger.load(world, null);
        for (int pass = 0; pass < 2; pass++) {
            var progress = ledger.of(PLAYER);
            assertEquals(1, progress.level(ResearchNode.WORK_APEX));
            assertEquals(17, ledger.points(PLAYER, ResearchNode.WORK_APEX, 32));
            assertEquals(5, ledger.points(PLAYER, ResearchNode.STRONGER_BEAMS, 32));
            assertEquals(ResearchNode.WORK_APEX, progress.line().target());
            assertEquals(List.of(ResearchNode.WORK_APEX, ResearchNode.MINING, ResearchNode.STRONGER_BEAMS, ResearchNode.STRONGER_BEAMS, ResearchNode.WORK_RANGER), progress.line().waiting());
            assertEquals("work_apex_2", Nbt.getString(saved(ledger), "target"));
            assertEquals(List.of("work_apex_3", "mining", "beam_links_2", "beam_links_3", "work_ranger_1"), names(Nbt.getList(saved(ledger), "queue", Tag.TAG_STRING)));
            ledger = ResearchLedger.load(ledger.save(new CompoundTag(), null), null);
        }
        // The labs finish the second and go on with the third, which was queued.
        for (int i = 17; i < 32; i++) {
            ledger.add(PLAYER, ResearchNode.WORK_APEX, 32);
        }
        assertEquals(2, ledger.level(PLAYER, ResearchNode.WORK_APEX));
        assertEquals(ResearchNode.WORK_APEX, ledger.of(PLAYER).line().target());
        assertEquals(0, ledger.points(PLAYER, ResearchNode.WORK_APEX, 48));
    }

    /** Resonance Overdrive in the lab of a world from when it was the only one of its kind. */
    @Test
    void anOldResonanceOverdriveInTheLabIsTheFirstLevel() {
        CompoundTag world = world(names("crystal_generator", "resonance_overdrive_1"), "resonance_overdrive", names("resonance_overdrive_3", "core_apex"));
        CompoundTag player = Nbt.getCompound(Nbt.getList(world, "players", Tag.TAG_COMPOUND), 0);
        player.putInt("age", 5);
        Nbt.getCompound(player, "points").putInt("resonance_overdrive", 39);
        var ledger = ResearchLedger.load(world, null);
        assertEquals(ResearchNode.STRONGER_OVERDRIVE, ledger.of(PLAYER).line().target());
        assertEquals(39, ledger.points(PLAYER, ResearchNode.STRONGER_OVERDRIVE, 40));
        assertTrue(ledger.add(PLAYER, ResearchNode.STRONGER_OVERDRIVE, 40));
        assertEquals(1, ledger.level(PLAYER, ResearchNode.STRONGER_OVERDRIVE));
    }

    /** The command takes the old names, which are the levels, and the name of the whole project. */
    @Test
    void theCommandKnowsLevelsAndWholeProjects() {
        var ledger = new ResearchLedger();
        var second = ResearchNode.byName("work_apex_2");
        assertEquals(new ResearchNode.Level(ResearchNode.WORK_APEX, 2), second);
        ResearchCommand.change(ledger, PLAYER, second.node(), second.level(), true);
        assertEquals(2, ledger.level(PLAYER, ResearchNode.WORK_APEX));
        var eighth = ResearchNode.byName("work_apex_8");
        ResearchCommand.change(ledger, PLAYER, eighth.node(), eighth.level(), true);
        ResearchCommand.change(ledger, PLAYER, second.node(), second.level(), true);
        assertEquals(8, ledger.level(PLAYER, ResearchNode.WORK_APEX), "A lower level takes nothing away");
        ResearchCommand.change(ledger, PLAYER, second.node(), second.level(), false);
        assertEquals(1, ledger.level(PLAYER, ResearchNode.WORK_APEX));
        assertEquals(new ResearchNode.Level(ResearchNode.WORK_APEX, 11), ResearchNode.byName("work_apex"));
        ResearchCommand.change(ledger, PLAYER, ResearchNode.WORK_APEX, true);
        assertTrue(ledger.has(PLAYER, ResearchNode.WORK_APEX));
        ResearchCommand.change(ledger, PLAYER, null, true);
        assertEquals(ResearchSet.all(), ledger.mask(PLAYER));
        assertEquals(new ResearchNode.Level(ResearchNode.STRONGER_OVERDRIVE, 1), ResearchNode.byName("resonance_overdrive"));
        assertEquals(null, ResearchNode.byName("work_apex_12"));
    }

    @Test
    void anOldWorldKeepsItsResearchItsSamplesAndItsQueue() {
        var ledger = ResearchLedger.load(world(names("shape", "mining", "research_lab", "assembler_hyper"), "exchange", names("modules", "scanning")), null);
        assertEquals(ResearchSet.of(ResearchNode.SHAPE, ResearchNode.MINING, ResearchNode.KEEP_BLOCKS, ResearchNode.RESEARCH_LAB, ResearchNode.ASSEMBLER_HYPER), ledger.mask(PLAYER));
        assertEquals(3, ledger.points(PLAYER, ResearchNode.EXCHANGE, 6));
        assertEquals(3, ledger.age(PLAYER));
        assertEquals(420, ledger.built(PLAYER));
        assertTrue(ledger.flown(PLAYER));
        assertEquals(ResearchNode.EXCHANGE, ledger.of(PLAYER).line().target());
        assertEquals(List.of(ResearchNode.MODULES, ResearchNode.ORE_PING, ResearchNode.SCANNING), ledger.of(PLAYER).line().waiting());
        assertEquals(saved(ledger), saved(ResearchLedger.load(ledger.save(new CompoundTag(), null), null)));
    }

    /** An old queue may hold Controller Modules, which nobody can start now: the lab goes on with the next, and its samples are still known. */
    @Test
    void aQueuedProjectThatIsGoneMakesRoomForTheNext() {
        for (String target : new String[] {"modules", "shape"}) {
            var ledger = ResearchLedger.load(world(names("mining"), target, names(target.equals("shape") ? "modules" : "shape", "scanning")), null);
            var line = ledger.of(PLAYER).line();
            line.settle(ledger.mask(PLAYER), 3);
            assertEquals(ResearchNode.SHAPE, line.target());
            assertEquals(List.of(ResearchNode.ORE_PING, ResearchNode.SCANNING), line.waiting());
        }
        var kept = ResearchLedger.load(world(names("mining", "modules"), "shape", names("scanning")), null);
        assertTrue(kept.mask(PLAYER).has(ResearchNode.MODULES));
    }

    /** Someone opens a world in an older version and goes back: nothing of the newer one is gone. */
    @Test
    void projectsOfANewerVersionAreKept() {
        var tag = world(names("shape", "from_a_later_version_2", "research_lab"), "exchange", names("solar", "from_a_later_version_1", "mining", "from_a_later_version_3"));
        Nbt.getCompound(Nbt.getCompound(Nbt.getList(tag, "players", Tag.TAG_COMPOUND), 0), "points").putInt("from_a_later_version_3", 7);
        var ledger = ResearchLedger.load(tag, null);
        assertEquals(ResearchSet.of(ResearchNode.SHAPE, ResearchNode.RESEARCH_LAB), ledger.mask(PLAYER));
        assertEquals(List.of(ResearchNode.SOLAR, ResearchNode.MINING), ledger.of(PLAYER).line().waiting());
        var saved = saved(ledger);
        assertTrue(names(Nbt.getList(saved, "done", Tag.TAG_STRING)).contains("from_a_later_version_2"));
        assertEquals(7, Nbt.getInt(Nbt.getCompound(saved, "points"), "from_a_later_version_3"));
        assertEquals(List.of("solar", "from_a_later_version_1", "mining", "from_a_later_version_3"), names(Nbt.getList(saved, "queue", Tag.TAG_STRING)));
        assertEquals(saved, saved(ResearchLedger.load(ledger.save(new CompoundTag(), null), null)));

        // Play goes on: what was first is done, and the unknown ones keep their turn.
        ledger.finish(PLAYER, ResearchNode.EXCHANGE);
        ledger.of(PLAYER).line().settle(ledger.mask(PLAYER), 3);
        assertEquals(ResearchNode.SOLAR, ledger.of(PLAYER).line().target());
        assertTrue(names(Nbt.getList(saved(ledger), "queue", Tag.TAG_STRING)).containsAll(List.of("from_a_later_version_1", "mining", "from_a_later_version_3")));
    }

    @Test
    void anUnknownProjectInTheLabWaitsFirstInTheQueue() {
        var ledger = ResearchLedger.load(world(names(), "from_a_later_version_2", names("mining")), null);
        ledger.of(PLAYER).line().settle(ledger.mask(PLAYER), 3);
        assertEquals(ResearchNode.MINING, ledger.of(PLAYER).line().target());
        assertEquals(List.of("from_a_later_version_2"), names(Nbt.getList(saved(ledger), "queue", Tag.TAG_STRING)));
    }

    /** What an older version called a project counts as what replaced it, and the old name goes away. */
    @Test
    void retiredNamesAreNotKept() {
        var saved = saved(ResearchLedger.load(world(names("port_mk2"), "exchange", names()), null));
        var done = names(Nbt.getList(saved, "done", Tag.TAG_STRING));
        assertTrue(done.contains("energy_upgrade_1") && done.contains("bay_upgrade_1") && !done.contains("port_mk2"));
    }

    @Test
    void takingEverythingBackTakesTheUnknownToo() {
        var ledger = ResearchLedger.load(world(names("shape", "from_a_later_version_2"), "", names("from_a_later_version_1")), null);
        ResearchCommand.change(ledger, PLAYER, null, false);
        assertFalse(names(saved0(ledger)).contains("from_a_later_version_2"));
    }

    private static ListTag saved0(ResearchLedger ledger) {
        var players = Nbt.getList(ledger.save(new CompoundTag(), null), "players", Tag.TAG_COMPOUND);
        return players.isEmpty() ? new ListTag() : Nbt.getList(Nbt.getCompound(players, 0), "done", Tag.TAG_STRING);
    }

    @Test
    void aPlayerWithOnlyUnknownResearchIsSaved() {
        var tag = world(names("from_a_later_version_2"), "", names());
        var player = Nbt.getCompound(Nbt.getList(tag, "players", Tag.TAG_COMPOUND), 0);
        player.putInt("age", 1);
        player.putInt("built", 0);
        player.putBoolean("flown", false);
        player.put("points", new CompoundTag());
        assertEquals(List.of("from_a_later_version_2"), names(Nbt.getList(saved(ResearchLedger.load(tag, null)), "done", Tag.TAG_STRING)));
    }

    /**
     * Machine Feeding is one more project of the Vector age, so that age now asks for eleven of fourteen where it
     * asked for ten of thirteen. A player who went on to the Tempest age with ten is still there, and can still find it.
     */
    @Test
    void aWorldThatHadLeftTheVectorAgeBeforeMachineFeedingStaysWhereItWas() {
        CompoundTag world = world(names("chest_tags", "research_lab", "chassis_vector", "rotor_vector", "fabricator_vector", "core_vector", "energy_upgrade_2",
                "bay_upgrade_2", "assembler_fast_2", "hotter_burn_2", "vector_solar_panel", "chest_space_1"), "", names());
        Nbt.getCompound(Nbt.getList(world, "players", Tag.TAG_COMPOUND), 0).putInt("age", 4);
        var ledger = ResearchLedger.load(world, null);
        assertEquals(10, Ages.found(3, ledger.mask(PLAYER)));
        assertTrue(Ages.found(3, ledger.mask(PLAYER)) < Ages.needed(3, 75), "It would not leave the age today");
        assertEquals(4, ledger.age(PLAYER));
        assertEquals(4, ResearchLedger.load(ledger.save(new CompoundTag(), null), null).age(PLAYER));
        assertFalse(ResearchNode.MACHINE_FEEDING.done(ledger.mask(PLAYER)));
        assertTrue(ResearchNode.MACHINE_FEEDING.available(ledger.mask(PLAYER), 4), "It is still there to be found");
    }
}
