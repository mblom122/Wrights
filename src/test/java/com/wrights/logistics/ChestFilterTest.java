package com.wrights.logistics;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestFilterTest {
    private static final ResourceLocation STONE = ResourceLocation.parse("minecraft:stone");
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation IRON_ORE = ResourceLocation.parse("minecraft:iron_ore");
    private static final ResourceLocation ORES = ResourceLocation.parse("c:ores");
    private static final Predicate<ResourceLocation> NO_TAGS = tag -> false;

    @Test
    void anyTakesEverythingAndIsNotSetAside() {
        ChestFilter any = ChestFilter.any();
        assertTrue(any.matches(STONE, NO_TAGS));
        assertTrue(any.matches(IRON_ORE, NO_TAGS));
        assertFalse(any.matches(null, NO_TAGS));
        assertFalse(any.locked());
    }

    @Test
    void pickTakesTheNamedItemsAndEverythingInANamedTag() {
        ChestFilter picked = ChestFilter.pick(List.of(STONE), List.of(ORES));
        assertTrue(picked.locked());
        assertTrue(picked.matches(STONE, NO_TAGS));
        assertFalse(picked.matches(COBBLE, NO_TAGS));
        assertTrue(picked.matches(IRON_ORE, tag -> tag.equals(ORES)));
        assertFalse(picked.matches(IRON_ORE, tag -> tag.equals(ResourceLocation.parse("c:ingots"))));
    }

    @Test
    void anEmptyRememberingChestTakesNothingUntilItHasSeenAnItem() {
        ChestFilter empty = ChestFilter.remember(List.of());
        assertTrue(empty.locked());
        assertFalse(empty.matches(STONE, NO_TAGS));
        ChestFilter taught = empty.learn(List.of(STONE));
        assertNotSame(empty, taught);
        assertTrue(taught.matches(STONE, NO_TAGS));
        assertFalse(taught.matches(COBBLE, NO_TAGS));
    }

    @Test
    void rememberingNeverForgetsAndOtherFiltersDoNotLearn() {
        ChestFilter taught = ChestFilter.remember(List.of(STONE));
        assertSame(taught, taught.learn(List.of(STONE)), "Seeing a known item again changes nothing");
        assertSame(taught, taught.learn(List.of()), "An emptied chest still remembers");
        assertEquals(Set.of(STONE, COBBLE), taught.learn(List.of(COBBLE)).items());
        ChestFilter picked = ChestFilter.pick(List.of(STONE), List.of());
        assertSame(picked, picked.learn(List.of(COBBLE)));
        assertSame(ChestFilter.any(), ChestFilter.any().learn(List.of(COBBLE)));
    }

    @Test
    void aRequestTakesOnlyWhatItAsksForAndKnowsHowMany() {
        Map<ResourceLocation, Integer> lines = new LinkedHashMap<>();
        lines.put(STONE, 128);
        lines.put(COBBLE, 0);
        ChestFilter request = ChestFilter.request(lines);
        assertTrue(request.matches(STONE, NO_TAGS));
        assertFalse(request.matches(COBBLE, NO_TAGS), "A line of zero is no line");
        assertEquals(128, request.wanted(STONE));
        assertEquals(0, request.wanted(IRON_ORE));
        ChestFilter more = request.want(IRON_ORE, 16).want(STONE, 0);
        assertEquals(Map.of(IRON_ORE, 16), more.wanted());
        assertFalse(more.matches(STONE, NO_TAGS));
    }

    @Test
    void filtersSurviveSavingAndLoading() {
        ChestFilter picked = ChestFilter.pick(List.of(STONE, COBBLE), List.of(ORES));
        assertEquals(picked, ChestFilter.load(picked.save()));
        ChestFilter remembered = ChestFilter.remember(List.of(IRON_ORE));
        assertEquals(remembered, ChestFilter.load(remembered.save()));
        assertEquals(ChestFilter.Mode.REMEMBER, ChestFilter.load(remembered.save()).mode());
        ChestFilter request = ChestFilter.request(Map.of(STONE, 64));
        assertEquals(request, ChestFilter.load(request.save()));
        assertSame(ChestFilter.any(), ChestFilter.load(ChestFilter.any().save()));
        assertSame(ChestFilter.any(), ChestFilter.load(new net.minecraft.nbt.CompoundTag()), "A missing filter takes anything");
    }
}
