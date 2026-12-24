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

    @Test
    void anOldWorldKeepsItsResearchItsSamplesAndItsQueue() {
        var ledger = ResearchLedger.load(world(names("shape", "mining", "research_lab", "assembler_hyper"), "exchange", names("modules", "scanning")), null);
        assertEquals(ResearchSet.of(ResearchNode.SHAPE, ResearchNode.MINING, ResearchNode.RESEARCH_LAB, ResearchNode.ASSEMBLER_HYPER), ledger.mask(PLAYER));
        assertEquals(3, ledger.points(PLAYER, ResearchNode.EXCHANGE, 6));
        assertEquals(3, ledger.age(PLAYER));
        assertEquals(420, ledger.built(PLAYER));
        assertTrue(ledger.flown(PLAYER));
        assertEquals(ResearchNode.EXCHANGE, ledger.of(PLAYER).line().target());
        assertEquals(List.of(ResearchNode.MODULES, ResearchNode.SCANNING), ledger.of(PLAYER).line().waiting());
        assertEquals(saved(ledger), saved(ResearchLedger.load(ledger.save(new CompoundTag(), null), null)));
    }

    /** Someone opens a world in an older version and goes back: nothing of the newer one is gone. */
    @Test
    void projectsOfANewerVersionAreKept() {
        var tag = world(names("shape", "from_a_later_version_2", "research_lab"), "exchange", names("modules", "from_a_later_version_1", "mining", "from_a_later_version_3"));
        tag.getList("players", Tag.TAG_COMPOUND).getCompound(0).getCompound("points").putInt("from_a_later_version_3", 7);
        var ledger = ResearchLedger.load(tag, null);
        assertEquals(ResearchSet.of(ResearchNode.SHAPE, ResearchNode.RESEARCH_LAB), ledger.mask(PLAYER));
        assertEquals(List.of(ResearchNode.MODULES, ResearchNode.MINING), ledger.of(PLAYER).line().waiting());
        var saved = saved(ledger);
        assertTrue(names(saved.getList("done", Tag.TAG_STRING)).contains("from_a_later_version_2"));
        assertEquals(7, saved.getCompound("points").getInt("from_a_later_version_3"));
        assertEquals(List.of("modules", "from_a_later_version_1", "mining", "from_a_later_version_3"), names(saved.getList("queue", Tag.TAG_STRING)));
        assertEquals(saved, saved(ResearchLedger.load(ledger.save(new CompoundTag(), null), null)));

        // Play goes on: what was first is done, and the unknown ones keep their turn.
        ledger.finish(PLAYER, ResearchNode.EXCHANGE);
        ledger.of(PLAYER).line().settle(ledger.mask(PLAYER), 3);
        assertEquals(ResearchNode.MODULES, ledger.of(PLAYER).line().target());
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
}
