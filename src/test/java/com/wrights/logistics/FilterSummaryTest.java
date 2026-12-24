package com.wrights.logistics;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FilterSummaryTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final ResourceLocation COPPER = ResourceLocation.parse("minecraft:copper_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation ORES = ResourceLocation.parse("c:ores");
    /** "minecraft:iron_ingot" is called "Iron Ingot". */
    private static final Function<ResourceLocation, String> NAME = id -> {
        StringBuilder name = new StringBuilder();
        for (String word : id.getPath().split("_")) {
            name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    };
    private static final Function<ResourceLocation, String> TAG = id -> "#" + id.getPath();

    private static String text(ChestRole role, ChestFilter filter) {
        return FilterSummary.of(role, filter, NAME, TAG).text("Anything", "Nothing yet");
    }

    @Test
    void dumpAndSupplyChestsNeedNoSecondLine() {
        assertEquals(FilterSummary.Kind.NONE, FilterSummary.of(ChestRole.DUMP, ChestFilter.any(), NAME, TAG).kind());
        assertEquals("", text(ChestRole.SUPPLY, ChestFilter.pick(List.of(IRON), List.of())));
    }

    @Test
    void aStorageChestThatTakesEverythingSaysAnything() {
        assertEquals("Anything", text(ChestRole.STORAGE, ChestFilter.any()));
    }

    @Test
    void namedItemsAreWrittenOutUpToTwoAndTheRestCounted() {
        assertEquals("Iron Ingot", text(ChestRole.STORAGE, ChestFilter.pick(List.of(IRON), List.of())));
        assertEquals("Iron Ingot, Gold Ingot", text(ChestRole.STORAGE, ChestFilter.remember(List.of(IRON, GOLD))));
        assertEquals("Iron Ingot, Gold Ingot +2", text(ChestRole.STORAGE, ChestFilter.remember(List.of(IRON, GOLD, COPPER, COAL))));
    }

    @Test
    void itemTagsComeAfterTheItemsAndAreCountedToo() {
        assertEquals("Iron Ingot, #ores", text(ChestRole.STORAGE, ChestFilter.pick(List.of(IRON), List.of(ORES))));
        assertEquals("Iron Ingot, Gold Ingot +1", text(ChestRole.STORAGE, ChestFilter.pick(List.of(IRON, GOLD), List.of(ORES))));
    }

    @Test
    void aFilterThatNamesNothingSaysSo() {
        assertEquals("Nothing yet", text(ChestRole.STORAGE, ChestFilter.remember(List.of())));
        assertEquals("Nothing yet", text(ChestRole.STORAGE, ChestFilter.pick(List.of(), List.of())));
        assertEquals("Nothing yet", text(ChestRole.REQUEST, ChestFilter.request(Map.of())));
    }

    @Test
    void aRequestChestShowsEachItemWithItsCount() {
        Map<ResourceLocation, Integer> wanted = new LinkedHashMap<>();
        wanted.put(COAL, 64);
        assertEquals("Coal 64", text(ChestRole.REQUEST, ChestFilter.request(wanted)));
        wanted.put(IRON, 16);
        wanted.put(GOLD, 8);
        assertEquals("Coal 64, Iron Ingot 16 +1", text(ChestRole.REQUEST, ChestFilter.request(wanted)));
    }
}
