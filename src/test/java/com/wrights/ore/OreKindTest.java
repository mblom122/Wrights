package com.wrights.ore;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** What counts as one kind of ore, and which lens it takes when no list names it. */
class OreKindTest {
    @Test
    void stoneAndDeepslateOfOneOreAreOneKind() {
        assertEquals("c:ores/iron", OreKind.id("minecraft:iron_ore", List.of("minecraft:mineable/pickaxe", "c:ores", "c:ores/iron", "c:ores_in_ground/stone")));
        assertEquals("c:ores/iron", OreKind.id("minecraft:deepslate_iron_ore", List.of("c:ores_in_ground/deepslate", "c:ores/iron", "c:ores")));
    }

    @Test
    void anOreWithoutAGroupIsAKindOfItsOwn() {
        assertEquals("some_mod:odd_ore", OreKind.id("some_mod:odd_ore", List.of("c:ores", "c:ores_in_ground/stone")));
    }

    @Test
    void theOrderOfTheTagsDoesNotMatter() {
        assertEquals("c:ores/tin", OreKind.id("a:b", List.of("c:ores/zinc", "c:ores/tin")));
        assertEquals("c:ores/tin", OreKind.id("a:b", List.of("c:ores/tin", "c:ores/zinc")));
    }

    @Test
    void anotherOreGoesByThePickaxeItNeeds() {
        assertEquals(OreLens.METALS, OreLens.byPickaxe(false, false, false));
        assertEquals(OreLens.MINERALS, OreLens.byPickaxe(true, false, false));
        assertEquals(OreLens.GEMS, OreLens.byPickaxe(false, true, false));
        assertEquals(OreLens.DEEP, OreLens.byPickaxe(false, false, true));
        assertEquals(OreLens.DEEP, OreLens.byPickaxe(true, true, true), "The best pickaxe it asks for counts");
    }

    @Test
    void aKindKeepsItsColourAndIsNeverWhite() {
        assertEquals(0xD8AF93, OreKind.color("c:ores/iron"));
        assertEquals(OreKind.color("c:ores/tin"), OreKind.color("c:ores/tin"));
        assertNotEquals(OreKind.color("c:ores/tin"), OreKind.color("c:ores/lead"));
        for (String id : List.of("c:ores/tin", "c:ores/osmium", "x:odd", "y:other")) {
            int color = OreKind.color(id);
            int most = Math.max(color >> 16 & 255, Math.max(color >> 8 & 255, color & 255));
            int least = Math.min(color >> 16 & 255, Math.min(color >> 8 & 255, color & 255));
            assertEquals(true, most - least > 60 && most > 200, id + " looks like an unknown signal: " + Integer.toHexString(color));
        }
    }

    @Test
    void aGroupWithoutATextIsNamedAfterItsTag() {
        assertEquals("Tin", OreKind.plain("c:ores/tin"));
        assertEquals("Rose Quartz", OreKind.plain("c:ores/rose_quartz"));
        assertEquals("Odd Ore", OreKind.plain("some_mod:odd_ore"));
    }

    @Test
    void theLensesGoUpOneByOne() {
        for (OreLens lens : OreLens.values()) {
            assertEquals(lens.ordinal() + 1, lens.level());
        }
        assertEquals(null, OreLens.at(0));
        assertEquals(OreLens.DEEP, OreLens.at(4));
        assertEquals(null, OreLens.at(5));
    }
}
