package com.wrights.research;

import com.wrights.platform.Nbt;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import static com.wrights.research.ResearchNode.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The projects for finding ores, and what an old world gets. */
class OreResearchTest {
    private static final UUID PLAYER = new UUID(3, 4);

    private static void project(ResearchNode node, String id, int age, int samples, ResearchNode... needs) {
        assertEquals(id, node.id());
        assertEquals(age, node.age(), id);
        assertEquals(samples, node.samples(1), id);
        assertEquals(List.of(needs), node.needs(), id);
        assertEquals(Branch.DIGGING, node.branch(), id);
        assertTrue(node.ordinal() > TOOL_SLOT.ordinal(), id + " is not last");
    }

    @Test
    void theEightProjects() {
        project(ORE_PING, "ore_ping", 1, 6, MINING);
        project(METALS_LENS, "metals_lens", 2, 10, SCANNING);
        project(SURVEY, "survey", 3, 16, SCANNING);
        project(MINERALS_LENS, "minerals_lens", 3, 16, METALS_LENS, SURVEY);
        project(STANDING_ORDER, "standing_order", 4, 24, SURVEY);
        project(GEMS_LENS, "gems_lens", 4, 28, MINERALS_LENS, STANDING_ORDER);
        project(DEEP_SCAN, "deep_scan", 5, 36, STANDING_ORDER);
        project(DEEP_LENS, "deep_lens", 5, 40, GEMS_LENS, DEEP_SCAN);
        assertEquals(2, SCANNING.age());
        assertEquals(12, SCANNING.samples(1));
        assertTrue(SCANNING.needs().containsAll(List.of(MINING, ORE_PING)) && SCANNING.needs().size() == 2);
    }

    @Test
    void allOfThemCanBeResearched() {
        for (ResearchNode node : List.of(ORE_PING, SCANNING, SURVEY, STANDING_ORDER, DEEP_SCAN, METALS_LENS, MINERALS_LENS, GEMS_LENS, DEEP_LENS)) {
            assertTrue(node.researchable(), node.id());
        }
        assertTrue(ORE_PING.available(ResearchSet.of(MINING), 1));
        assertFalse(SCANNING.available(ResearchSet.of(MINING), 2));
        assertTrue(SCANNING.available(ResearchSet.of(MINING, ORE_PING), 2));
        assertTrue(METALS_LENS.available(ResearchSet.of(MINING, ORE_PING, SCANNING), 2));
        assertFalse(MINERALS_LENS.available(ResearchSet.of(MINING, ORE_PING, SCANNING, METALS_LENS), 3));
        assertTrue(MINERALS_LENS.available(ResearchSet.of(MINING, ORE_PING, SCANNING, METALS_LENS, SURVEY), 3));
        assertFalse(GEMS_LENS.available(ResearchSet.of(MINING, ORE_PING, SCANNING, METALS_LENS, SURVEY, MINERALS_LENS), 4));
        assertTrue(GEMS_LENS.available(ResearchSet.of(MINING, ORE_PING, SCANNING, METALS_LENS, SURVEY, MINERALS_LENS, STANDING_ORDER), 4));
    }

    /** No player may be left without a way to a lens: one asks for a way of looking only when that can be researched. */
    @Test
    void aLensWaitsOnlyForAWayOfLookingThatIsSwitchedOn() {
        Set<ResearchNode> none = Set.of();
        Set<ResearchNode> all = Set.of(SURVEY, STANDING_ORDER, DEEP_SCAN);
        assertEquals(List.of(METALS_LENS), MINERALS_LENS.needs(all));
        assertEquals(List.of(MINERALS_LENS), GEMS_LENS.needs(all));
        assertEquals(List.of(GEMS_LENS), DEEP_LENS.needs(all));
        assertEquals(List.of(METALS_LENS, SURVEY), MINERALS_LENS.needs(none));
        assertEquals(List.of(MINERALS_LENS, STANDING_ORDER), GEMS_LENS.needs(none));
        assertEquals(List.of(GEMS_LENS, DEEP_SCAN), DEEP_LENS.needs(none));
        // One at a time: only its own lens waits for it.
        assertEquals(List.of(METALS_LENS, SURVEY), MINERALS_LENS.needs(Set.of(STANDING_ORDER, DEEP_SCAN)));
        assertEquals(List.of(MINERALS_LENS), GEMS_LENS.needs(Set.of(STANDING_ORDER, DEEP_SCAN)));
        assertEquals(List.of(GEMS_LENS), DEEP_LENS.needs(Set.of(STANDING_ORDER)), "Deep Scan cannot be reached without Standing Order");
        for (Set<ResearchNode> off : List.of(none, all, Set.of(STANDING_ORDER, DEEP_SCAN), Set.of(DEEP_SCAN))) {
            for (ResearchNode lens : List.of(METALS_LENS, MINERALS_LENS, GEMS_LENS, DEEP_LENS)) {
                assertTrue(lens.needs(off).stream().noneMatch(off::contains), lens + " waits for what is off");
            }
            assertEquals(List.of(SURVEY), STANDING_ORDER.needs(off), "Only a lens lets go of a need");
        }
    }

    /** Whoever has a lens keeps it when the way of looking it needs comes later. */
    @Test
    void aLensThatIsDoneIsNeverTakenBack() {
        var ledger = new ResearchLedger();
        for (ResearchNode node : List.of(MINING, ORE_PING, SCANNING, METALS_LENS, MINERALS_LENS, GEMS_LENS)) {
            ledger.finish(PLAYER, node);
        }
        ledger.fitLens(PLAYER, 3);
        var later = again(ledger);
        assertTrue(later.mask(PLAYER).has(MINERALS_LENS) && later.mask(PLAYER).has(GEMS_LENS) && !later.mask(PLAYER).has(SURVEY));
        assertEquals(3, later.lens(PLAYER));
        assertTrue(DEEP_LENS.needs(Set.of(SURVEY, STANDING_ORDER, DEEP_SCAN)).stream().allMatch(node -> node.done(later.mask(PLAYER))));
    }

    private static CompoundTag old(List<String> done, String target, List<String> queue) {
        CompoundTag player = new CompoundTag();
        Nbt.putUUID(player, "id", PLAYER);
        player.put("done", names(done));
        player.putInt("age", 2);
        player.putBoolean("digging", true);
        player.putString("target", target);
        player.put("queue", names(queue));
        CompoundTag points = new CompoundTag();
        points.putInt("scanning", 7);
        player.put("points", points);
        ListTag players = new ListTag();
        players.add(player);
        CompoundTag tag = new CompoundTag();
        tag.put("players", players);
        return tag;
    }

    private static ListTag names(List<String> names) {
        ListTag list = new ListTag();
        names.forEach(name -> list.add(StringTag.valueOf(name)));
        return list;
    }

    private static ResearchLedger again(ResearchLedger ledger) {
        return ResearchLedger.load(ledger.save(new CompoundTag(), null), null);
    }

    @Test
    void anOldWorldWithScanningKeepsWhatItHad() {
        var ledger = ResearchLedger.load(old(List.of("mining", "scanning"), "", List.of()), null);
        assertEquals(ResearchSet.of(MINING, SCANNING, ORE_PING, METALS_LENS), ledger.mask(PLAYER));
        assertEquals(1, ledger.lens(PLAYER), "The Metals Lens is fitted");
        assertEquals(1, again(ledger).lens(PLAYER));
    }

    @Test
    void anOldWorldWithoutScanningGetsNothing() {
        var ledger = ResearchLedger.load(old(List.of("mining"), "", List.of()), null);
        assertEquals(ResearchSet.of(MINING), ledger.mask(PLAYER));
        assertEquals(0, ledger.lens(PLAYER));
    }

    /** Only the first load gives it: later, Scanning is researched like any project. */
    @Test
    void aWorldOfTodayGetsNoLensForFree() {
        var ledger = new ResearchLedger();
        ledger.finish(PLAYER, MINING);
        ledger.finish(PLAYER, SCANNING);
        assertEquals(ResearchSet.of(MINING, SCANNING), again(ledger).mask(PLAYER));
        assertEquals(0, again(ledger).lens(PLAYER));
    }

    /** Scanning was on its way: the samples stay in it, and Ore Ping goes first since it is needed now. */
    @Test
    void scanningOnItsWayWaitsForOrePing() {
        var running = ResearchLedger.load(old(List.of("mining"), "scanning", List.of("kinetic")), null);
        var line = running.of(PLAYER).line();
        line.settle(running.mask(PLAYER), 2);
        assertEquals(ORE_PING, line.target());
        assertEquals(List.of(SCANNING, KINETIC), line.waiting());
        assertEquals(7, running.points(PLAYER, SCANNING, 12));

        var queued = ResearchLedger.load(old(List.of(), "mining", List.of("kinetic", "scanning")), null);
        line = queued.of(PLAYER).line();
        line.settle(queued.mask(PLAYER), 2);
        assertEquals(MINING, line.target());
        assertEquals(List.of(KINETIC, ORE_PING, SCANNING), line.waiting());
    }

    @Test
    void aLensIsSavedAndNeverGoesDown() {
        var ledger = new ResearchLedger();
        assertTrue(ledger.fitLens(PLAYER, 2));
        assertFalse(ledger.fitLens(PLAYER, 1));
        assertFalse(ledger.fitLens(PLAYER, 2));
        assertFalse(ledger.fitLens(PLAYER, 9));
        assertEquals(2, again(ledger).lens(PLAYER), "A player with only a lens is saved");
        assertEquals(0, ledger.lens(new UUID(9, 9)));
    }

    @Test
    void takingAllResearchBackTakesTheLensToo() {
        var ledger = new ResearchLedger();
        ledger.fitLens(PLAYER, 3);
        ResearchCommand.change(ledger, PLAYER, METALS_LENS, false);
        assertEquals(3, ledger.lens(PLAYER));
        ResearchCommand.change(ledger, PLAYER, null, false);
        assertEquals(0, ledger.lens(PLAYER));
    }

    @Test
    void aBadNumberInTheFileDoesNoHarm() {
        var tag = old(List.of("mining"), "", List.of());
        Nbt.getCompound(Nbt.getList(tag, "players", Tag.TAG_COMPOUND), 0).putInt("lens", 77);
        assertEquals(4, ResearchLedger.load(tag, null).lens(PLAYER));
    }
}
