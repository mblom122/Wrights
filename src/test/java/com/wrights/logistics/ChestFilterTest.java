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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COPPER = ResourceLocation.parse("minecraft:copper_ingot");
    private static final ResourceLocation INGOTS = ResourceLocation.parse("c:ingots");
    private static final Map<ResourceLocation, Set<ResourceLocation>> TAGS = Map.of(INGOTS, Set.of(GOLD, IRON, COPPER), ORES, Set.of(IRON_ORE));

    private static ChestFilter.Match match(ChestFilter filter, ResourceLocation item) {
        return filter.match(item, tag -> TAGS.getOrDefault(tag, Set.of()).contains(item));
    }

    @Test
    void theFirstRuleThatNamesTheItemDecides() {
        // All ingots, but not gold: the "Not" stands above the tag, so it decides gold first.
        ChestFilter metals = ChestFilter.rules(List.of(ChestFilter.Rule.not(GOLD), ChestFilter.Rule.takeTag(INGOTS)));
        assertEquals(ChestFilter.Match.NONE, match(metals, GOLD));
        assertEquals(ChestFilter.Match.TAG, match(metals, IRON));
        assertEquals(ChestFilter.Match.TAG, match(metals, COPPER));
        assertEquals(ChestFilter.Match.NONE, match(metals, STONE), "No rule names stone, and there is a Take rule: not taken");
        // The other way round the tag decides gold before the "Not" is read.
        ChestFilter turned = ChestFilter.rules(List.of(ChestFilter.Rule.takeTag(INGOTS), ChestFilter.Rule.not(GOLD)));
        assertEquals(ChestFilter.Match.TAG, match(turned, GOLD));
        // No ingots, but gold all the same.
        ChestFilter onlyGold = ChestFilter.rules(List.of(ChestFilter.Rule.take(GOLD), ChestFilter.Rule.notTag(INGOTS)));
        assertEquals(ChestFilter.Match.EXACT, match(onlyGold, GOLD));
        assertEquals(ChestFilter.Match.NONE, match(onlyGold, IRON));
        assertEquals(ChestFilter.Match.NONE, match(onlyGold, STONE), "One Take rule in the list: the rest is not taken");
    }

    @Test
    void aListOfOnlyNotRulesTakesEverythingElseAndAnEmptyListNothing() {
        ChestFilter noGold = ChestFilter.rules(List.of(ChestFilter.Rule.not(GOLD), ChestFilter.Rule.notTag(ORES)));
        assertEquals(ChestFilter.Match.NONE, match(noGold, GOLD));
        assertEquals(ChestFilter.Match.NONE, match(noGold, IRON_ORE));
        assertEquals(ChestFilter.Match.REST, match(noGold, STONE));
        assertEquals(ChestFilter.Match.REST, match(noGold, IRON));
        ChestFilter empty = ChestFilter.rules(List.of());
        assertEquals(ChestFilter.Match.NONE, match(empty, STONE));
        assertTrue(empty.locked() && empty.ruled());
        assertEquals(ChestFilter.Match.ANY, match(ChestFilter.any(), STONE));
        assertEquals(ChestFilter.Match.EXACT, match(ChestFilter.remember(List.of(STONE)), STONE));
        assertEquals(ChestFilter.Match.NONE, match(ChestFilter.remember(List.of(STONE)), COBBLE));
    }

    @Test
    void aRuleForTheSameThingAsOneAboveIsLeftOutAndNothingElseIs() {
        ChestFilter filter = ChestFilter.rules(List.of(ChestFilter.Rule.take(GOLD), ChestFilter.Rule.not(GOLD), ChestFilter.Rule.takeTag(GOLD), ChestFilter.Rule.take(IRON)));
        // A tag and an item of the same id are different things.
        assertEquals(List.of(ChestFilter.Rule.take(GOLD), ChestFilter.Rule.takeTag(GOLD), ChestFilter.Rule.take(IRON)), filter.rules());
        List<ChestFilter.Rule> many = new java.util.ArrayList<>();
        for (int i = 0; i < 300; i++) {
            many.add(ChestFilter.Rule.take(ResourceLocation.parse("minecraft:item_" + i)));
        }
        // The limit is on what a player adds, not on what a filter holds: see FilterRulesTest.
        assertEquals(many, ChestFilter.rules(many).rules());
    }

    private static List<ResourceLocation> hundred() {
        List<ResourceLocation> names = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) {
            names.add(ResourceLocation.parse("minecraft:item_" + i));
        }
        return names;
    }

    @Test
    void anOldFilterOfAHundredItemsKeepsThemAllThroughLoadingSavingAndLoadingAgain() {
        // As saved before there were rules: a mode and the names, nothing else.
        net.minecraft.nbt.CompoundTag old = new net.minecraft.nbt.CompoundTag();
        old.putString("mode", ChestFilter.Mode.PICK.id());
        net.minecraft.nbt.ListTag names = new net.minecraft.nbt.ListTag();
        hundred().forEach(name -> names.add(net.minecraft.nbt.StringTag.valueOf(name.toString())));
        old.put("items", names);
        ChestFilter loaded = ChestFilter.load(old);
        assertEquals(100, loaded.rules().size());
        ChestFilter again = ChestFilter.load(ChestFilter.load(loaded.save()).save());
        assertEquals(loaded.rules(), again.rules());
        for (ResourceLocation name : hundred()) {
            assertEquals(ChestFilter.Match.EXACT, match(again, name), name.toString());
        }
        assertEquals(new java.util.LinkedHashSet<>(hundred()), again.items());
    }

    @Test
    void aChestThatRememberedAHundredKindsTakesThemAllWhenItIsSwitchedToPick() {
        ChestFilter remembered = ChestFilter.remember(hundred());
        ChestFilter picked = ChestFilter.pick(remembered.items(), List.of());
        assertEquals(100, picked.rules().size());
        ChestFilter loaded = ChestFilter.load(picked.save());
        for (ResourceLocation name : hundred()) {
            assertEquals(ChestFilter.Match.EXACT, match(loaded, name), name.toString());
        }
    }

    @Test
    void rulesSurviveSavingInTheirOrderAndAFilterFromBeforeRulesTakesAllItNamed() {
        ChestFilter filter = ChestFilter.rules(List.of(ChestFilter.Rule.not(GOLD), ChestFilter.Rule.takeTag(INGOTS), ChestFilter.Rule.take(STONE), ChestFilter.Rule.notTag(ORES)));
        ChestFilter back = ChestFilter.load(filter.save());
        assertEquals(filter, back);
        assertEquals(filter.rules(), back.rules());
        assertEquals(Set.of(STONE), back.items(), "The items it takes by name");
        assertEquals(Set.of(INGOTS), back.tags());
        // As it was saved before there were rules: the mode with its items and tags.
        net.minecraft.nbt.CompoundTag old = ChestFilter.pick(List.of(STONE, COBBLE), List.of(ORES)).save();
        old.remove("rules");
        ChestFilter loaded = ChestFilter.load(old);
        assertEquals(List.of(ChestFilter.Rule.take(STONE), ChestFilter.Rule.take(COBBLE), ChestFilter.Rule.takeTag(ORES)), loaded.rules());
        assertEquals(ChestFilter.Match.EXACT, match(loaded, COBBLE));
        assertEquals(ChestFilter.Match.TAG, match(loaded, IRON_ORE));
        assertEquals(ChestFilter.Match.NONE, match(loaded, GOLD));
        // A rule whose id is broken is skipped and the rest still loads.
        net.minecraft.nbt.CompoundTag broken = filter.save();
        broken.getList("rules", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(1).putString("id", "Not An Id");
        assertEquals(3, ChestFilter.load(broken).rules().size());
        // The lines of a request chest are not rules.
        assertTrue(ChestFilter.request(Map.of(STONE, 64)).rules().isEmpty() && !ChestFilter.request(Map.of(STONE, 64)).ruled());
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

    @Test
    void theNumbersOfAFilterSurviveSavingAndGoWithTheirRules() {
        ResourceLocation coal = ResourceLocation.parse("minecraft:coal");
        ResourceLocation ores = ResourceLocation.parse("c:ores");
        ChestFilter plain = ChestFilter.rules(java.util.List.of(ChestFilter.Rule.take(coal), ChestFilter.Rule.takeTag(ores)));
        assertFalse(plain.save().contains("amounts"), "Without numbers it is saved as before");
        ChestFilter filter = plain.withAmount(false, coal, 32).withAmount(true, ores, 8);
        assertEquals(filter, ChestFilter.load(filter.save()));
        assertEquals(32, filter.amount(false, coal));
        assertEquals(0, filter.amount(true, coal));
        assertNotEquals(plain, filter);
        assertEquals(plain, filter.withAmount(false, coal, 0).withAmount(true, ores, 0));
        ChestFilter fewer = filter.withRules(java.util.List.of(ChestFilter.Rule.takeTag(ores)));
        assertEquals(java.util.Map.of(ChestFilter.Rule.takeTag(ores), 8), fewer.amounts());
        ChestFilter asks = ChestFilter.request(java.util.Map.of(coal, 5)).withAmount(true, ores, 9);
        assertEquals(asks, ChestFilter.load(asks.save()));
        assertEquals(9, asks.want(coal, 6).amount(true, ores), "Another line changed and this one went");
        assertFalse(asks.want(coal, 0).blank());
    }
}
