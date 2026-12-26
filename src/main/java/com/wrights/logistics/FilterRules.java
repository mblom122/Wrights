package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.resources.ResourceLocation;

import com.wrights.logistics.ChestFilter.Rule;

/**
 * The changes a player makes to the rules of a picked filter, and what the list then says. Only lists and ids, so
 * that it can be tested without the game.
 */
public final class FilterRules {
    private FilterRules() {
    }

    /**
     * A new rule at the bottom of the list. One that names the same item or tag as a rule already there changes
     * nothing: the one above would always decide first.
     */
    public static List<Rule> add(List<Rule> rules, Rule rule) {
        if (rules.size() >= ChestFilter.MAX_RULES || rules.stream().anyMatch(rule::sameThing)) {
            return rules;
        }
        List<Rule> next = new ArrayList<>(rules);
        next.add(rule);
        return next;
    }

    /** "Not this": a "Not" rule for the item at the top, where it decides before everything else. An older rule for the same item goes. */
    public static List<Rule> notThis(List<Rule> rules, ResourceLocation item) {
        return notThis(rules, Rule.not(item));
    }

    /** The same for a "Not" rule of either kind. */
    static List<Rule> notThis(List<Rule> rules, Rule not) {
        List<Rule> next = new ArrayList<>();
        next.add(not);
        for (Rule rule : rules) {
            if (!rule.sameThing(not)) {
                next.add(rule);
            }
        }
        // Only a list that grows is held to the limit: one that was longer already may still have a rule moved to the top.
        return next.size() > rules.size() && next.size() > ChestFilter.MAX_RULES ? rules : next;
    }

    public static List<Rule> remove(List<Rule> rules, int index) {
        if (index < 0 || index >= rules.size()) {
            return rules;
        }
        List<Rule> next = new ArrayList<>(rules);
        next.remove(index);
        return next;
    }

    /** Turns "Take" into "Not" and back. */
    public static List<Rule> flip(List<Rule> rules, int index) {
        if (index < 0 || index >= rules.size()) {
            return rules;
        }
        List<Rule> next = new ArrayList<>(rules);
        next.set(index, rules.get(index).flipped());
        return next;
    }

    /** Moves a rule to another place in the list. The others keep their order. */
    public static List<Rule> move(List<Rule> rules, int from, int to) {
        if (from < 0 || from >= rules.size() || to < 0 || to >= rules.size() || from == to) {
            return rules;
        }
        List<Rule> next = new ArrayList<>(rules);
        next.add(to, next.remove(from));
        return next;
    }

    /**
     * Makes the rule at a place name an item tag instead, keeping whether it takes. When the tag is already in the
     * list the rule just goes: the tag's own rule stays where it is.
     */
    public static List<Rule> toTag(List<Rule> rules, int index, ResourceLocation tag) {
        if (index < 0 || index >= rules.size()) {
            return rules;
        }
        Rule wide = new Rule(rules.get(index).take(), true, tag);
        List<Rule> next = new ArrayList<>(rules);
        if (rules.stream().anyMatch(wide::sameThing)) {
            next.remove(index);
        } else {
            next.set(index, wide);
        }
        return next;
    }

    /**
     * Which rules can never decide anything, because the rules above already decide every item they name.
     *
     * @param inTag the items of an item tag, by the tag's id. An unknown tag has none
     * @return for each rule, true when it is never reached
     */
    public static boolean[] neverReached(List<Rule> rules, Function<ResourceLocation, Set<ResourceLocation>> inTag) {
        boolean[] dead = new boolean[rules.size()];
        for (int i = 1; i < rules.size(); i++) {
            Rule rule = rules.get(i);
            List<Rule> above = rules.subList(0, i);
            if (rule.tag()) {
                Set<ResourceLocation> items = inTag.apply(rule.id());
                // A tag with nothing in it decides nothing, but that is not the list's doing: it is not marked.
                dead[i] = items != null && !items.isEmpty() && items.stream().allMatch(item -> decided(above, item, inTag));
            } else {
                dead[i] = decided(above, rule.id(), inTag);
            }
        }
        return dead;
    }

    private static boolean decided(List<Rule> rules, ResourceLocation item, Function<ResourceLocation, Set<ResourceLocation>> inTag) {
        for (Rule rule : rules) {
            if (rule.tag()) {
                Set<ResourceLocation> items = inTag.apply(rule.id());
                if (items != null && items.contains(item)) {
                    return true;
                }
            } else if (rule.id().equals(item)) {
                return true;
            }
        }
        return false;
    }

    /** What the list as a whole does, for the line of plain words under it. */
    public enum Kind {
        /** No rules: the chest takes nothing. */
        NOTHING,
        /** Only "Not" rules: everything but those. */
        ALL_BUT,
        /** "Take" rules and no "Not" rule that matters. */
        ONLY,
        /** "Take" rules with "Not" rules among them. */
        ONLY_BUT
    }

    /**
     * The list in a few words: what it takes and what it leaves out, each in the order of the list. Rules that
     * are never reached are left out, and so are "Not" rules below the last "Take", which change nothing.
     */
    public record Summary(Kind kind, List<Rule> takes, List<Rule> nots) {
    }

    public static Summary summary(List<Rule> rules, Function<ResourceLocation, Set<ResourceLocation>> inTag) {
        boolean[] dead = neverReached(rules, inTag);
        int lastTake = -1;
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).take() && !dead[i]) {
                lastTake = i;
            }
        }
        List<Rule> takes = new ArrayList<>();
        List<Rule> nots = new ArrayList<>();
        for (int i = 0; i < rules.size(); i++) {
            Rule rule = rules.get(i);
            if (dead[i]) {
                continue;
            }
            if (rule.take()) {
                takes.add(rule);
            } else if (lastTake < 0 || i < lastTake) {
                nots.add(rule);
            }
        }
        if (takes.isEmpty()) {
            return new Summary(nots.isEmpty() ? Kind.NOTHING : Kind.ALL_BUT, takes, nots);
        }
        return new Summary(nots.isEmpty() ? Kind.ONLY : Kind.ONLY_BUT, takes, nots);
    }
}
