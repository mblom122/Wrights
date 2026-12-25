package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import net.minecraft.network.chat.contents.TranslatableContents;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.network.OrePayloads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The row of ores to pick from. */
class OreChipsTest {
    private static final List<String> METALS = List.of("c:ores/iron", "c:ores/copper", "c:ores/gold");

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        OreChips.reset();
    }

    @AfterEach
    void after() {
        OreChips.reset();
    }

    private static String key(net.minecraft.network.chat.Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void thereAreNoneBeforeTheServerSaysSo() {
        assertFalse(OreChips.ready());
        OreChips.accept(new OrePayloads.Sight(false, 0, 0, List.of(), List.of()));
        assertFalse(OreChips.ready(), "Ore Ping has no filter");
        OreChips.accept(new OrePayloads.Sight(true, 0, 0, List.of(), List.of()));
        assertTrue(OreChips.ready());
    }

    @Test
    void allSignalsComesFirstAndEachMissingLensHasALockedOne() {
        OreChips.accept(new OrePayloads.Sight(true, 1, 1, METALS, List.of()));
        var chips = OreChips.chips();
        assertEquals(7, chips.size());
        assertTrue(chips.getFirst().on() && chips.getFirst().kind().isEmpty());
        assertEquals(METALS, chips.subList(1, 4).stream().map(OreChips.Chip::kind).toList());
        for (var locked : chips.subList(4, 7)) {
            assertNotNull(locked.lock());
            assertEquals("menu.wrights.ore_locked", key(locked.name()));
            assertTrue(locked.kind().isEmpty(), "It says which ore is hidden");
        }
        assertEquals("menu.wrights.ore_picked", key(OreChips.count()));
    }

    @Test
    void aPickTurnsAllSignalsOff() {
        OreChips.accept(new OrePayloads.Sight(true, 1, 1, METALS, List.of("c:ores/copper")));
        assertEquals(List.of("c:ores/copper"), OreChips.chips().stream().filter(OreChips.Chip::on).map(OreChips.Chip::kind).toList());
    }

    @Test
    void theDeepLensLeavesNothingLockedAndHasNoLimit() {
        OreChips.accept(new OrePayloads.Sight(true, 4, Integer.MAX_VALUE, METALS, METALS));
        assertTrue(OreChips.chips().stream().allMatch(chip -> chip.lock() == null));
        assertEquals("menu.wrights.ore_picked_any", key(OreChips.count()));
    }

    @Test
    void linesHoldWhatFitsAndLoseNothing() {
        int[] widths = {60, 40, 50, 30, 200, 10, 90, 90, 90};
        var lines = OreChips.lines(widths, 150, 4);
        List<Integer> all = new ArrayList<>();
        for (var line : lines) {
            assertFalse(line.isEmpty());
            int wide = line.stream().mapToInt(i -> widths[i] + 4).sum() - 4;
            assertTrue(wide <= 150 || line.size() == 1, line + " is " + wide);
            all.addAll(line);
        }
        assertEquals(IntStream.range(0, widths.length).boxed().toList(), all);
    }

    @Test
    void thePageHasThemAllAlsoInABigPack() {
        List<String> many = IntStream.range(0, 40).mapToObj(i -> "c:ores/some_long_ore_name_" + i).toList();
        OreChips.accept(new OrePayloads.Sight(true, 2, 2, many, List.of(many.get(39))));
        var tree = List.of(new HoldMenu.Entry("dig", "label.dig", "house", null, false, () -> {
        }, ToolPageTest.DIG.stream().map(tool -> new HoldMenu.Entry(tool, "label." + tool, "house", null, false, () -> {
        }, List.of())).toList()));
        var page = new ToolPage("dig", "mine_ores", () -> tree, went -> {
        });
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int turn = 0; turn < 60; turn++) {
            var parts = ToolPageTest.parts(page);
            MenuChecks.page(parts.all());
            MenuChecks.big(parts.all(), "ore/", "ores_next", "ores_stop");
            assertTrue(parts.all().stream().anyMatch(part -> part.id().equals("tunnels")), "It does not say whether tunnels are on");
            parts.all().stream().map(MenuParts.Part::id).filter(id -> id.startsWith("ore/")).forEach(seen::add);
            var next = ToolPageTest.part(parts, "ores_next");
            if (next.click() == null) {
                break;
            }
            next.click().run();
        }
        assertEquals(1 + 40 + 2, seen.size());
    }
}
