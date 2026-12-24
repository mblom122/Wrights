package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.FilterRules.Kind;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class FilterRulesTest {
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COPPER = ResourceLocation.parse("minecraft:copper_ingot");
    private static final ResourceLocation STONE = ResourceLocation.parse("minecraft:stone");
    private static final ResourceLocation INGOTS = ResourceLocation.parse("c:ingots");
    private static final ResourceLocation GOLD_INGOTS = ResourceLocation.parse("c:ingots/gold");
    private static final ResourceLocation EMPTY = ResourceLocation.parse("c:nothing_in_it");
    private static final Map<ResourceLocation, Set<ResourceLocation>> TAGS = Map.of(INGOTS, Set.of(GOLD, IRON, COPPER), GOLD_INGOTS, Set.of(GOLD), EMPTY, Set.of());
    private static final Function<ResourceLocation, Set<ResourceLocation>> IN_TAG = tag -> TAGS.getOrDefault(tag, Set.of());

    @Test
    void aNewRuleGoesToTheBottomAndNotThisToTheTop() {
        List<Rule> rules = FilterRules.add(List.of(Rule.takeTag(INGOTS)), Rule.take(STONE));
        assertEquals(List.of(Rule.takeTag(INGOTS), Rule.take(STONE)), rules);
        assertEquals(List.of(Rule.not(GOLD), Rule.takeTag(INGOTS), Rule.take(STONE)), FilterRules.notThis(rules, GOLD));
        // "Not this" for an item that already has a rule moves it to the top as a "Not".
        assertEquals(List.of(Rule.not(STONE), Rule.takeTag(INGOTS)), FilterRules.notThis(rules, STONE));
        // The same thing twice changes nothing.
        assertSame(rules, FilterRules.add(rules, Rule.not(STONE)));
        assertSame(rules, FilterRules.add(rules, Rule.takeTag(INGOTS)));
    }

    @Test
    void aFullListTakesNoMore() {
        List<Rule> full = new ArrayList<>();
        for (int i = 0; i < ChestFilter.MAX_RULES; i++) {
            full.add(Rule.take(ResourceLocation.parse("minecraft:item_" + i)));
        }
        assertSame(full, FilterRules.add(full, Rule.take(STONE)));
        assertSame(full, FilterRules.notThis(full, STONE));
        // An item that already has a rule still moves to the top: the list grows no longer.
        assertEquals(ChestFilter.MAX_RULES, FilterRules.notThis(full, ResourceLocation.parse("minecraft:item_7")).size());
    }

    @Test
    void aListFromAnOlderWorldThatIsLongerThanTheLimitKeepsEveryRuleThroughEveryChange() {
        List<Rule> old = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            old.add(Rule.take(ResourceLocation.parse("minecraft:item_" + i)));
        }
        // Nothing is added to it,
        assertSame(old, FilterRules.add(old, Rule.take(STONE)));
        assertSame(old, FilterRules.notThis(old, STONE));
        // and every other change keeps all the rules it had.
        assertEquals(100, FilterRules.flip(old, 99).size());
        assertEquals(100, FilterRules.move(old, 99, 0).size());
        assertEquals(Rule.take(ResourceLocation.parse("minecraft:item_99")), FilterRules.move(old, 99, 0).getFirst());
        assertEquals(100, FilterRules.notThis(old, ResourceLocation.parse("minecraft:item_80")).size());
        assertEquals(99, FilterRules.remove(old, 70).size());
        assertEquals(100, ChestFilter.rules(FilterRules.flip(old, 99)).rules().size());
    }

    @Test
    void rulesAreFlippedRemovedAndMovedAndABadPlaceChangesNothing() {
        List<Rule> rules = List.of(Rule.not(GOLD), Rule.takeTag(INGOTS), Rule.take(STONE));
        assertEquals(List.of(Rule.take(GOLD), Rule.takeTag(INGOTS), Rule.take(STONE)), FilterRules.flip(rules, 0));
        assertEquals(List.of(Rule.not(GOLD), Rule.notTag(INGOTS), Rule.take(STONE)), FilterRules.flip(rules, 1));
        assertEquals(List.of(Rule.not(GOLD), Rule.take(STONE)), FilterRules.remove(rules, 1));
        assertEquals(List.of(Rule.takeTag(INGOTS), Rule.not(GOLD), Rule.take(STONE)), FilterRules.move(rules, 0, 1));
        assertEquals(List.of(Rule.take(STONE), Rule.not(GOLD), Rule.takeTag(INGOTS)), FilterRules.move(rules, 2, 0));
        assertEquals(List.of(Rule.takeTag(INGOTS), Rule.take(STONE), Rule.not(GOLD)), FilterRules.move(rules, 0, 2));
        for (int bad : new int[] {-1, 3, 99}) {
            assertSame(rules, FilterRules.flip(rules, bad));
            assertSame(rules, FilterRules.remove(rules, bad));
            assertSame(rules, FilterRules.move(rules, bad, 0));
            assertSame(rules, FilterRules.move(rules, 0, bad));
            assertSame(rules, FilterRules.toTag(rules, bad, INGOTS));
        }
        assertSame(rules, FilterRules.move(rules, 1, 1));
    }

    @Test
    void anItemRuleBecomesATagRuleThatDecidesTheSameWay() {
        assertEquals(List.of(Rule.takeTag(INGOTS), Rule.take(STONE)), FilterRules.toTag(List.of(Rule.take(IRON), Rule.take(STONE)), 0, INGOTS));
        assertEquals(List.of(Rule.take(STONE), Rule.notTag(INGOTS)), FilterRules.toTag(List.of(Rule.take(STONE), Rule.not(IRON)), 1, INGOTS));
        // The tag is in the list already: the item's rule just goes.
        assertEquals(List.of(Rule.takeTag(INGOTS)), FilterRules.toTag(List.of(Rule.takeTag(INGOTS), Rule.take(IRON)), 1, INGOTS));
    }

    @Test
    void aRuleBelowOneThatAlreadyDecidesAllItNamesIsNeverReached() {
        // Gold below all ingots is never read; gold above them is.
        assertArrayEquals(new boolean[] {false, true}, FilterRules.neverReached(List.of(Rule.takeTag(INGOTS), Rule.not(GOLD)), IN_TAG));
        assertArrayEquals(new boolean[] {false, false}, FilterRules.neverReached(List.of(Rule.not(GOLD), Rule.takeTag(INGOTS)), IN_TAG));
        // A narrow tag below the wide one that holds all of it.
        assertArrayEquals(new boolean[] {false, true, false}, FilterRules.neverReached(List.of(Rule.takeTag(INGOTS), Rule.notTag(GOLD_INGOTS), Rule.take(STONE)), IN_TAG));
        // The wide tag below the narrow one still decides iron and copper.
        assertArrayEquals(new boolean[] {false, false}, FilterRules.neverReached(List.of(Rule.notTag(GOLD_INGOTS), Rule.takeTag(INGOTS)), IN_TAG));
        // A tag whose every item has its own rule above.
        assertArrayEquals(new boolean[] {false, false, false, true},
                FilterRules.neverReached(List.of(Rule.take(GOLD), Rule.not(IRON), Rule.take(COPPER), Rule.takeTag(INGOTS)), IN_TAG));
        // A tag with nothing in it, or one nobody knows, is not marked.
        assertArrayEquals(new boolean[] {false, false, false}, FilterRules.neverReached(List.of(Rule.takeTag(INGOTS), Rule.takeTag(EMPTY), Rule.takeTag(STONE)), IN_TAG));
        assertArrayEquals(new boolean[0], FilterRules.neverReached(List.of(), IN_TAG));
    }

    @Test
    void theListIsSaidInPlainWords() {
        var metals = FilterRules.summary(List.of(Rule.not(GOLD), Rule.takeTag(INGOTS)), IN_TAG);
        assertEquals(new FilterRules.Summary(Kind.ONLY_BUT, List.of(Rule.takeTag(INGOTS)), List.of(Rule.not(GOLD))), metals);
        // The "Not" is below the tag and never reached: it takes all ingots, gold too.
        assertEquals(new FilterRules.Summary(Kind.ONLY, List.of(Rule.takeTag(INGOTS)), List.of()), FilterRules.summary(List.of(Rule.takeTag(INGOTS), Rule.not(GOLD)), IN_TAG));
        // A "Not" below the last "Take" changes nothing: what no rule names is not taken anyway.
        assertEquals(new FilterRules.Summary(Kind.ONLY, List.of(Rule.take(IRON)), List.of()), FilterRules.summary(List.of(Rule.take(IRON), Rule.not(STONE)), IN_TAG));
        assertEquals(new FilterRules.Summary(Kind.ALL_BUT, List.of(), List.of(Rule.not(GOLD), Rule.not(STONE))), FilterRules.summary(List.of(Rule.not(GOLD), Rule.not(STONE)), IN_TAG));
        assertEquals(Kind.NOTHING, FilterRules.summary(List.of(), IN_TAG).kind());
    }
}
