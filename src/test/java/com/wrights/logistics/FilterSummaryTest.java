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
    void aChestThatGivesEverythingNeedsNoSecondLine() {
        for (ChestRole role : List.of(ChestRole.DUMP, ChestRole.SUPPLY)) {
            assertEquals(FilterSummary.Kind.NONE, FilterSummary.of(role, ChestFilter.any(), NAME, TAG).kind());
            assertEquals(FilterSummary.Kind.NONE, FilterSummary.of(role, ChestFilter.rules(List.of()), NAME, TAG).kind());
        }
    }

    /** With everything on, the picks are only remembered and are not said. What is never taken is said in both. */
    @Test
    void whatAChestGivesIsSaidByName() {
        ChestFilter picks = ChestFilter.rules(List.of(ChestFilter.Rule.take(IRON), ChestFilter.Rule.take(COAL), ChestFilter.Rule.not(GOLD)));
        for (ChestRole role : List.of(ChestRole.DUMP, ChestRole.SUPPLY)) {
            assertEquals("Coal, Iron Ingot +1", text(role, picks));
            assertEquals("Anything, -Gold Ingot", text(role, picks.withTaking(ChestFilter.Taking.NONE.withAll(true))));
            assertEquals("Anything, -Gold Ingot", text(role, ChestFilter.rules(List.of(ChestFilter.Rule.not(GOLD)))));
            assertEquals("Nothing yet", text(role, ChestFilter.rules(List.of()).withTaking(ChestFilter.Taking.NONE.withAll(false))));
        }
    }

    @Test
    void aStorageChestThatTakesEverythingSaysAnything() {
        assertEquals("Anything", text(ChestRole.STORAGE, ChestFilter.any()));
    }

    @Test
    void aMachineSaysWhatGoesInLikeAStorageChest() {
        assertEquals("Iron Ingot", text(ChestRole.MACHINE, ChestFilter.pick(List.of(IRON), List.of())));
        // By name, as on its page. Only a storage chest has an order of its own.
        assertEquals("#ores, Copper Ingot +2", text(ChestRole.MACHINE, ChestFilter.pick(List.of(IRON, GOLD, COPPER), List.of(ORES))));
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
    void rulesSayWhatIsTakenThenWhatIsLeftOut() {
        ResourceLocation gold = ResourceLocation.parse("minecraft:gold_ingot");
        ResourceLocation ingots = ResourceLocation.parse("c:ingots");
        var metals = ChestFilter.rules(List.of(ChestFilter.Rule.not(gold), ChestFilter.Rule.takeTag(ingots)));
        assertEquals(TAG.apply(ingots) + ", -" + NAME.apply(gold), text(ChestRole.STORAGE, metals));
        var noGold = ChestFilter.rules(List.of(ChestFilter.Rule.not(gold)));
        assertEquals(FilterSummary.Kind.ALL_BUT, FilterSummary.of(ChestRole.STORAGE, noGold, NAME, TAG).kind());
        assertEquals("Anything, -" + NAME.apply(gold), text(ChestRole.STORAGE, noGold));
        assertEquals("Nothing yet", text(ChestRole.STORAGE, ChestFilter.rules(List.of())));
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
        // By name, as on its page, and not in the order they were added.
        assertEquals("Coal 64, Gold Ingot 8 +1", text(ChestRole.REQUEST, ChestFilter.request(wanted)));
    }
}
