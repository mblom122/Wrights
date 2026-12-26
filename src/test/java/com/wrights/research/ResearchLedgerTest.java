package com.wrights.research;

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
        player.putUUID("id", PLAYER);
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
        return ledger.save(new CompoundTag(), null).getList("players", Tag.TAG_COMPOUND).getCompound(0);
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
        assertTrue(ledger.has(PLAYER, ResearchNode.RESONANCE_OVERDRIVE_1) && ledger.has(PLAYER, ResearchNode.RESONANCE_OVERDRIVE));
        assertFalse(ledger.has(PLAYER, ResearchNode.RESONANCE_OVERDRIVE_3));
        // A lab lets go of a project in the queue that is done already.
        var line = ledger.of(PLAYER).line();
        line.settle(ledger.mask(PLAYER), ledger.age(PLAYER));
        assertEquals(List.of(), line.waiting());
        assertFalse(line.target() == ResearchNode.RESONANCE_OVERDRIVE_1);
        // Without the second level nothing is given.
        ledger = ResearchLedger.load(world(names("crystal_generator"), "exchange", names()), null);
        assertFalse(ledger.has(PLAYER, ResearchNode.RESONANCE_OVERDRIVE_1));
        // A world saved since then has to find it: taken away again, it stays away.
        ledger.finish(PLAYER, ResearchNode.RESONANCE_OVERDRIVE);
        assertFalse(ResearchLedger.load(ledger.save(new CompoundTag(), null), null).has(PLAYER, ResearchNode.RESONANCE_OVERDRIVE_1));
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
        tag.getList("players", Tag.TAG_COMPOUND).getCompound(0).getCompound("points").putInt("from_a_later_version_3", 7);
        var ledger = ResearchLedger.load(tag, null);
        assertEquals(ResearchSet.of(ResearchNode.SHAPE, ResearchNode.RESEARCH_LAB), ledger.mask(PLAYER));
        assertEquals(List.of(ResearchNode.SOLAR, ResearchNode.MINING), ledger.of(PLAYER).line().waiting());
        var saved = saved(ledger);
        assertTrue(names(saved.getList("done", Tag.TAG_STRING)).contains("from_a_later_version_2"));
        assertEquals(7, saved.getCompound("points").getInt("from_a_later_version_3"));
        assertEquals(List.of("solar", "from_a_later_version_1", "mining", "from_a_later_version_3"), names(saved.getList("queue", Tag.TAG_STRING)));
        assertEquals(saved, saved(ResearchLedger.load(ledger.save(new CompoundTag(), null), null)));

        // Play goes on: what was first is done, and the unknown ones keep their turn.
        ledger.finish(PLAYER, ResearchNode.EXCHANGE);
        ledger.of(PLAYER).line().settle(ledger.mask(PLAYER), 3);
        assertEquals(ResearchNode.SOLAR, ledger.of(PLAYER).line().target());
        assertTrue(names(saved(ledger).getList("queue", Tag.TAG_STRING)).containsAll(List.of("from_a_later_version_1", "mining", "from_a_later_version_3")));
    }

    @Test
    void anUnknownProjectInTheLabWaitsFirstInTheQueue() {
        var ledger = ResearchLedger.load(world(names(), "from_a_later_version_2", names("mining")), null);
        ledger.of(PLAYER).line().settle(ledger.mask(PLAYER), 3);
        assertEquals(ResearchNode.MINING, ledger.of(PLAYER).line().target());
        assertEquals(List.of("from_a_later_version_2"), names(saved(ledger).getList("queue", Tag.TAG_STRING)));
    }

    /** What an older version called a project counts as what replaced it, and the old name goes away. */
    @Test
    void retiredNamesAreNotKept() {
        var saved = saved(ResearchLedger.load(world(names("port_mk2"), "exchange", names()), null));
        var done = names(saved.getList("done", Tag.TAG_STRING));
        assertTrue(done.contains("energy_upgrade_1") && done.contains("bay_upgrade_1") && !done.contains("port_mk2"));
    }

    @Test
    void takingEverythingBackTakesTheUnknownToo() {
        var ledger = ResearchLedger.load(world(names("shape", "from_a_later_version_2"), "", names("from_a_later_version_1")), null);
        ResearchCommand.change(ledger, PLAYER, null, false);
        assertFalse(names(saved0(ledger)).contains("from_a_later_version_2"));
    }

    private static ListTag saved0(ResearchLedger ledger) {
        var players = ledger.save(new CompoundTag(), null).getList("players", Tag.TAG_COMPOUND);
        return players.isEmpty() ? new ListTag() : players.getCompound(0).getList("done", Tag.TAG_STRING);
    }

    @Test
    void aPlayerWithOnlyUnknownResearchIsSaved() {
        var tag = world(names("from_a_later_version_2"), "", names());
        var player = tag.getList("players", Tag.TAG_COMPOUND).getCompound(0);
        player.putInt("age", 1);
        player.putInt("built", 0);
        player.putBoolean("flown", false);
        player.put("points", new CompoundTag());
        assertEquals(List.of("from_a_later_version_2"), names(saved(ResearchLedger.load(tag, null)).getList("done", Tag.TAG_STRING)));
    }

    /**
     * Machine Feeding is one more project of the Vector age, so that age now asks for eleven of fourteen where it
     * asked for ten of thirteen. A player who went on to the Tempest age with ten is still there, and can still find it.
     */
    @Test
    void aWorldThatHadLeftTheVectorAgeBeforeMachineFeedingStaysWhereItWas() {
        CompoundTag world = world(names("chest_tags", "research_lab", "chassis_vector", "rotor_vector", "fabricator_vector", "core_vector", "energy_upgrade_2",
                "bay_upgrade_2", "assembler_fast_2", "hotter_burn_2", "vector_solar_panel", "chest_space_1"), "", names());
        world.getList("players", Tag.TAG_COMPOUND).getCompound(0).putInt("age", 4);
        var ledger = ResearchLedger.load(world, null);
        assertEquals(10, Ages.found(3, ledger.mask(PLAYER)));
        assertTrue(Ages.found(3, ledger.mask(PLAYER)) < Ages.needed(3, 75), "It would not leave the age today");
        assertEquals(4, ledger.age(PLAYER));
        assertEquals(4, ResearchLedger.load(ledger.save(new CompoundTag(), null), null).age(PLAYER));
        assertFalse(ResearchNode.MACHINE_FEEDING.done(ledger.mask(PLAYER)));
        assertTrue(ResearchNode.MACHINE_FEEDING.available(ledger.mask(PLAYER), 4), "It is still there to be found");
    }
}
