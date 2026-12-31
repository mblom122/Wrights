package com.wrights.logistics;

import com.wrights.platform.Nbt;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

/**
 * Which items a tagged chest is meant for. Items are named by id, so a filter can be saved, loaded and
 * compared without the game registries.
 */
public final class ChestFilter {
    public enum Mode {
        /** Takes everything. */
        ANY,
        /** Takes the kinds of item that have been seen in the chest. Put one in to teach it. */
        REMEMBER,
        /** Takes by the list of rules the player made, read from the top. */
        PICK;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Mode byId(String id) {
            for (Mode mode : values()) {
                if (mode.id().equals(id)) {
                    return mode;
                }
            }
            return null;
        }
    }

    /**
     * One line of a picked filter: an item or an item tag that the chest takes, or does not take.
     *
     * @param take true for "Take", false for "Not"
     * @param tag  the id names an item tag and not an item
     */
    public record Rule(boolean take, boolean tag, ResourceLocation id) {
        public static Rule take(ResourceLocation item) {
            return new Rule(true, false, item);
        }

        public static Rule not(ResourceLocation item) {
            return new Rule(false, false, item);
        }

        public static Rule takeTag(ResourceLocation tag) {
            return new Rule(true, true, tag);
        }

        public static Rule notTag(ResourceLocation tag) {
            return new Rule(false, true, tag);
        }

        public Rule flipped() {
            return new Rule(!take, tag, id);
        }

        /** True when both rules name the same item or the same tag, whichever way they decide. */
        public boolean sameThing(Rule other) {
            return tag == other.tag && id.equals(other.id);
        }

        boolean covers(ResourceLocation item, Predicate<ResourceLocation> inTag) {
            return tag ? inTag.test(id) : id.equals(item);
        }
    }

    /**
     * How what is taken OUT is taken: of all there is or of what is picked, and how much must lie there first. Only for a rule
     * that takes things out; a filter for what goes in has {@link #NONE}.
     *
     * @param all   the player's choice between everything and what the rules pick; null when never made, and then the rules say
     *              it: see {@link ChestFilter#everything}. The picks are kept while everything is taken
     * @param least how many of a kind must lie there before a wright comes. 1 is right away
     * @param leave with everything: how many of each kind stay
     * @param waits what a pick waits for when that is something else than {@code least}, each under its "Take" rule
     */
    public record Taking(@javax.annotation.Nullable Boolean all, int least, int leave, Map<Rule, Integer> waits) {
        /** The most that can be waited for or left. */
        public static final int MOST = 1_000_000;
        /** Right away, and nothing chosen. */
        public static final Taking NONE = new Taking(null, 1, 0, Map.of());

        public Taking {
            least = Math.clamp(least, 1, MOST);
            leave = Math.clamp(leave, 0, MOST);
            Map<Rule, Integer> kept = new LinkedHashMap<>();
            waits.forEach((thing, count) -> {
                if (thing.id() != null && count != null && count > 0) {
                    kept.put(new Rule(true, thing.tag(), thing.id()), Math.min(MOST, count));
                }
            });
            waits = java.util.Collections.unmodifiableMap(kept);
        }

        public Taking withAll(boolean next) {
            return new Taking(next, least, leave, waits);
        }

        public Taking withWait(int next) {
            return new Taking(all, next, leave, waits);
        }

        public Taking withLeave(int next) {
            return new Taking(all, least, next, waits);
        }

        /** Another wait for one pick. Zero, or the same as the others have, takes its own away. */
        public Taking withWait(boolean tag, ResourceLocation id, int next) {
            Map<Rule, Integer> kept = new LinkedHashMap<>(waits);
            kept.remove(new Rule(true, tag, id));
            if (next > 0 && next != least) {
                kept.put(new Rule(true, tag, id), next);
            }
            return new Taking(all, least, leave, kept);
        }

        /** What a pick waits for. */
        public int least(Rule pick) {
            return waits.getOrDefault(new Rule(true, pick.tag(), pick.id()), least);
        }

        private Taking without(Rule pick) {
            Map<Rule, Integer> kept = new LinkedHashMap<>(waits);
            return kept.remove(new Rule(true, pick.tag(), pick.id())) == null ? this : new Taking(all, least, leave, kept);
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            if (all != null) {
                tag.putBoolean("all", all);
            }
            tag.putInt("wait", least);
            tag.putInt("leave", leave);
            tag.put("waits", numbers(waits));
            return tag;
        }

        static Taking load(CompoundTag tag) {
            Map<Rule, Integer> waits = new LinkedHashMap<>();
            readNumbers(Nbt.getList(tag, "waits", Tag.TAG_COMPOUND), waits::put);
            return new Taking(tag.contains("all") ? Nbt.getBoolean(tag, "all") : null, Nbt.getInt(tag, "wait"), Nbt.getInt(tag, "leave"), waits);
        }
    }

    /** How a filter comes to take an item. The planner prefers the chest that names the item most exactly. */
    public enum Match {
        /** Not taken. */
        NONE,
        /** A rule names the item itself, or the chest remembers it. */
        EXACT,
        /** A rule names a tag the item is in. */
        TAG,
        /** The list holds only "Not" rules and none of them names the item. */
        REST,
        /** The chest takes anything. */
        ANY;

        public boolean taken() {
            return this != NONE;
        }
    }

    /**
     * A player adds no rule to a filter that has this many. A filter can hold more: one saved before there were
     * rules, or made from what a chest had remembered, keeps every name it had.
     */
    public static final int MAX_RULES = 64;
    private static final ChestFilter EVERYTHING = new ChestFilter(Mode.ANY, Set.of(), Set.of(), Map.of(), List.of(), Map.of(), Taking.NONE);

    private final Mode mode;
    private final Set<ResourceLocation> items;
    private final Set<ResourceLocation> tags;
    /** For a request chest: how many of each item it should hold. */
    private final Map<ResourceLocation, Integer> wanted;
    /** For a picked filter: its rules from the top. The first one that names an item decides. */
    private final List<Rule> rules;
    /**
     * How many a tag for some sides keeps of a thing it names, by its "Take" rule. What it keeps them for is the role's: a Machine
     * tag is filled up to so many, a Dump or Supply tag leaves so many behind, and a Request tag asks for so many of an item tag.
     * A thing without a number here is kept as it was before there were any.
     */
    private final Map<Rule, Integer> amounts;
    private final Taking taking;
    /**
     * What a picked filter with rules has answered, by kind of item, so that a long list is read once for each kind
     * and not once for each slot of each chest. A filter never changes: a change makes a new one, with nothing in
     * here. Not a part of what the filter is, so two filters with the same rules are still the same.
     */
    private final Map<net.minecraft.world.item.Item, Match> answered = new java.util.concurrent.ConcurrentHashMap<>();
    /** The same for {@link #gives}. */
    private final Map<net.minecraft.world.item.Item, Boolean> given = new java.util.concurrent.ConcurrentHashMap<>();
    /** The count of {@link #TAG_LOADS} that {@link #answered} was filled under. */
    private volatile int answeredUnder;
    /** Counts each time the game's tags are loaded anew: after that an item may be in other tags than before. */
    private static final java.util.concurrent.atomic.AtomicInteger TAG_LOADS = new java.util.concurrent.atomic.AtomicInteger();

    /** Called when the game's tags were loaded anew: every filter reads its rules again. */
    public static void tagsChanged() {
        TAG_LOADS.incrementAndGet();
    }

    private ChestFilter(Mode mode, Set<ResourceLocation> items, Set<ResourceLocation> tags, Map<ResourceLocation, Integer> wanted, List<Rule> rules, Map<Rule, Integer> amounts, Taking taking) {
        this.taking = taking;
        this.mode = mode;
        this.items = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(items));
        this.tags = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(tags));
        this.wanted = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(wanted));
        this.rules = List.copyOf(rules);
        this.amounts = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(amounts));
    }

    public static ChestFilter any() {
        return EVERYTHING;
    }

    public static ChestFilter remember(Collection<ResourceLocation> seen) {
        return new ChestFilter(Mode.REMEMBER, new LinkedHashSet<>(seen), Set.of(), Map.of(), List.of(), Map.of(), Taking.NONE);
    }

    /** A picked filter that takes these items and these tags, as filters were before they had rules. */
    public static ChestFilter pick(Collection<ResourceLocation> items, Collection<ResourceLocation> tags) {
        List<Rule> rules = new ArrayList<>();
        items.forEach(item -> rules.add(Rule.take(item)));
        tags.forEach(tag -> rules.add(Rule.takeTag(tag)));
        return rules(rules);
    }

    /**
     * A picked filter with these rules from the top. A rule that names the same item or tag as one above it is
     * left out, since it could never decide anything. Nothing else is: see {@link #MAX_RULES}.
     */
    public static ChestFilter rules(List<Rule> rules) {
        List<Rule> kept = new ArrayList<>();
        // The same thing is the same item or the same tag, whether taken or not.
        Set<Rule> seen = new java.util.HashSet<>();
        Set<ResourceLocation> items = new LinkedHashSet<>();
        Set<ResourceLocation> tags = new LinkedHashSet<>();
        for (Rule rule : rules) {
            if (rule == null || rule.id() == null || !seen.add(new Rule(true, rule.tag(), rule.id()))) {
                continue;
            }
            kept.add(rule);
            if (rule.take()) {
                (rule.tag() ? tags : items).add(rule.id());
            }
        }
        return new ChestFilter(Mode.PICK, items, tags, Map.of(), kept, Map.of(), Taking.NONE);
    }

    /** A request chest: each item with the count to keep. Counts below one are left out. */
    public static ChestFilter request(Map<ResourceLocation, Integer> wanted) {
        Map<ResourceLocation, Integer> kept = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, Integer> line : wanted.entrySet()) {
            if (line.getValue() != null && line.getValue() > 0) {
                kept.put(line.getKey(), line.getValue());
            }
        }
        return new ChestFilter(Mode.PICK, kept.keySet(), Set.of(), kept, List.of(), Map.of(), Taking.NONE);
    }

    public Mode mode() {
        return mode;
    }

    /** The items the filter takes by name: what it remembers, what it asks for, or its "Take" rules for items. */
    public Set<ResourceLocation> items() {
        return items;
    }

    /** The item tags of the filter's "Take" rules. */
    public Set<ResourceLocation> tags() {
        return tags;
    }

    /** The rules of a picked filter from the top. Empty for every other filter. */
    public List<Rule> rules() {
        return rules;
    }

    /** True for a filter the player made of rules: picked, and not the lines of a request chest. */
    public boolean ruled() {
        return mode == Mode.PICK && wanted.isEmpty();
    }

    public Map<ResourceLocation, Integer> wanted() {
        return wanted;
    }

    /** How many of this item a request chest should hold. 0 when it does not ask for it. */
    public int wanted(ResourceLocation item) {
        return wanted.getOrDefault(item, 0);
    }

    /** True when the chest is set aside for named items, so it comes before a chest that takes anything. */
    public boolean locked() {
        return mode != Mode.ANY;
    }

    /**
     * @param inTag says whether the item is in an item tag, by the tag's id
     */
    public boolean matches(ResourceLocation item, Predicate<ResourceLocation> inTag) {
        return match(item, inTag).taken();
    }

    /**
     * Whether the filter takes an item, and by what. A picked filter is read from the top and the first rule
     * that names the item decides. When none does the item is not taken, unless the list holds only "Not" rules:
     * then it takes everything else. An empty list takes nothing.
     *
     * @param inTag says whether the item is in an item tag, by the tag's id
     */
    public Match match(ResourceLocation item, Predicate<ResourceLocation> inTag) {
        if (item == null) {
            return Match.NONE;
        }
        if (mode == Mode.ANY) {
            return Match.ANY;
        }
        if (!ruled()) {
            return items.contains(item) ? Match.EXACT : Match.NONE;
        }
        boolean onlyNot = !rules.isEmpty();
        for (Rule rule : rules) {
            if (rule.covers(item, inTag)) {
                return !rule.take() ? Match.NONE : rule.tag() ? Match.TAG : Match.EXACT;
            }
            onlyNot &= !rule.take();
        }
        return onlyNot ? Match.REST : Match.NONE;
    }

    public Match match(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return Match.NONE;
        }
        if (!ruled()) {
            return match(BuiltInRegistries.ITEM.getKey(stack.getItem()), tag -> false);
        }
        // Which tags an item is in belongs to the kind of item, not to the one stack, so the answer is kept by kind.
        fresh();
        return answered.computeIfAbsent(stack.getItem(), item -> match(BuiltInRegistries.ITEM.getKey(item), tag -> stack.is(TagKey.create(Registries.ITEM, tag))));
    }

    /** Drops what was answered before the game's tags were loaded anew. */
    private void fresh() {
        int loads = TAG_LOADS.get();
        if (answeredUnder != loads) {
            answered.clear();
            given.clear();
            answeredUnder = loads;
        }
    }

    // ------------------------------------------------------------------ what is taken out

    public Taking taking() {
        return taking;
    }

    public ChestFilter withTaking(Taking next) {
        return next.equals(taking) ? this : new ChestFilter(mode, items, tags, wanted, rules, amounts, next);
    }

    /** Whether a rule with this filter takes everything out, but for its "Not" rules. Until the player has chosen it does so when nothing is picked. */
    public boolean everything() {
        return taking.all() != null ? taking.all() : rules.stream().noneMatch(Rule::take);
    }

    /** Whether a rule with this filter takes this out: with everything all but what a "Not" rule names, else what the first rule that names it says. */
    public boolean gives(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        fresh();
        return given.computeIfAbsent(stack.getItem(), item -> {
            if (!everything()) {
                return rule(stack) != null;
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            return rules.stream().noneMatch(rule -> !rule.take() && rule.covers(id, tag -> stack.is(TagKey.create(Registries.ITEM, tag))));
        });
    }

    /** How many of this must lie there before a wright comes for it. 1 is right away. */
    public int waits(ItemStack stack) {
        Rule pick = everything() || taking.waits().isEmpty() ? null : rule(stack);
        return pick == null ? taking.least() : taking.least(pick);
    }

    /**
     * The rules in the order that suits a list without one: what names an item itself decides before what names a group, and
     * of those "Not" before "Take". Else "never coal" would say nothing under "all fuels".
     */
    public ChestFilter arranged() {
        List<Rule> next = new ArrayList<>(rules);
        next.sort(java.util.Comparator.comparing(Rule::tag).thenComparing(Rule::take));
        return next.equals(rules) ? this : withRules(next);
    }

    public boolean matches(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return match(stack).taken();
    }

    /** A remembering filter that has now also seen these items. Other filters come back unchanged. */
    public ChestFilter learn(Collection<ResourceLocation> seen) {
        if (mode != Mode.REMEMBER || items.containsAll(seen)) {
            return this;
        }
        Set<ResourceLocation> grown = new LinkedHashSet<>(items);
        grown.addAll(seen);
        return new ChestFilter(Mode.REMEMBER, grown, Set.of(), Map.of(), List.of(), Map.of(), Taking.NONE);
    }

    /** The same request with one line set. A count of zero or less removes the line. */
    public ChestFilter want(ResourceLocation item, int count) {
        Map<ResourceLocation, Integer> next = new LinkedHashMap<>(wanted);
        if (count > 0) {
            next.put(item, count);
        } else {
            next.remove(item);
        }
        return request(next).withAmounts(amounts).withTaking(taking);
    }

    /** The numbers kept of what this names, each under a "Take" rule for the thing. */
    public Map<Rule, Integer> amounts() {
        return amounts;
    }

    /** How many are kept of an item or an item tag, or 0 when no number is set. */
    public int amount(boolean tag, ResourceLocation id) {
        return amounts.getOrDefault(new Rule(true, tag, id), 0);
    }

    private ChestFilter withAmounts(Map<Rule, Integer> next) {
        return mode != Mode.PICK || next.equals(amounts) ? this : new ChestFilter(mode, items, tags, wanted, rules, next, taking);
    }

    /** The same filter with a number for one thing. Zero or less takes the number away. */
    public ChestFilter withAmount(boolean tag, ResourceLocation id, int count) {
        Map<Rule, Integer> next = new LinkedHashMap<>(amounts);
        if (count > 0) {
            next.put(new Rule(true, tag, id), count);
        } else {
            next.remove(new Rule(true, tag, id));
        }
        return withAmounts(next);
    }

    /** The same filter with other rules. The numbers stay, but for those of rules that are gone. */
    public ChestFilter withRules(List<Rule> next) {
        ChestFilter filter = rules(next);
        Map<Rule, Integer> kept = new LinkedHashMap<>(amounts);
        Taking takes = taking;
        for (Rule rule : rules) {
            if (filter.rules.stream().noneMatch(rule::sameThing)) {
                kept.remove(new Rule(true, rule.tag(), rule.id()));
                takes = takes.without(rule);
            }
        }
        return filter.withAmounts(kept).withTaking(takes);
    }

    /** Whether nothing is named here at all. */
    public boolean blank() {
        return items.isEmpty() && rules.isEmpty() && wanted.isEmpty() && amounts.isEmpty() && taking.equals(Taking.NONE);
    }

    /** The first "Take" rule that lets this in, or null when none names it. */
    @javax.annotation.Nullable
    public Rule rule(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        for (Rule rule : rules) {
            if (rule.covers(id, tag -> stack.is(TagKey.create(Registries.ITEM, tag)))) {
                return rule.take() ? rule : null;
            }
        }
        return null;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("mode", mode.id());
        if (!amounts.isEmpty()) {
            // Written only when there are any, so that a filter without reads as it always did.
            tag.put("amounts", numbers(amounts));
        }
        if (!taking.equals(Taking.NONE)) {
            tag.put("taking", taking.save());
        }
        if (!wanted.isEmpty()) {
            CompoundTag lines = new CompoundTag();
            wanted.forEach((item, count) -> lines.putInt(item.toString(), count));
            tag.put("wanted", lines);
            return tag;
        }
        // For a picked filter these two are what it takes by name, as it was saved before there were rules.
        tag.put("items", ids(items));
        tag.put("tags", ids(tags));
        if (ruled()) {
            ListTag list = new ListTag();
            for (Rule rule : rules) {
                CompoundTag line = new CompoundTag();
                line.putString("id", rule.id().toString());
                if (rule.tag()) {
                    line.putBoolean("tag", true);
                }
                if (!rule.take()) {
                    line.putBoolean("not", true);
                }
                list.add(line);
            }
            tag.put("rules", list);
        }
        return tag;
    }

    private static ListTag numbers(Map<Rule, Integer> numbers) {
        ListTag list = new ListTag();
        numbers.forEach((thing, count) -> {
            CompoundTag line = new CompoundTag();
            line.putString("id", thing.id().toString());
            line.putInt("count", count);
            if (thing.tag()) {
                line.putBoolean("tag", true);
            }
            list.add(line);
        });
        return list;
    }

    private static void readNumbers(ListTag list, java.util.function.BiConsumer<Rule, Integer> to) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag line = Nbt.getCompound(list, i);
            ResourceLocation id = ResourceLocation.tryParse(Nbt.getString(line, "id"));
            if (id != null) {
                to.accept(new Rule(true, Nbt.getBoolean(line, "tag"), id), Nbt.getInt(line, "count"));
            }
        }
    }

    public static ChestFilter load(CompoundTag tag) {
        ChestFilter[] filter = {loadNames(tag)};
        readNumbers(Nbt.getList(tag, "amounts", Tag.TAG_COMPOUND), (thing, count) -> filter[0] = filter[0].withAmount(thing.tag(), thing.id(), count));
        // Not there in data from before the player could choose: then what is taken out is as it was, and right away.
        return Nbt.contains(tag, "taking", Tag.TAG_COMPOUND) ? filter[0].withTaking(Taking.load(Nbt.getCompound(tag, "taking"))) : filter[0];
    }

    private static ChestFilter loadNames(CompoundTag tag) {
        if (Nbt.contains(tag, "wanted", Tag.TAG_COMPOUND)) {
            Map<ResourceLocation, Integer> wanted = new LinkedHashMap<>();
            CompoundTag lines = Nbt.getCompound(tag, "wanted");
            for (String key : Nbt.keys(lines)) {
                ResourceLocation item = ResourceLocation.tryParse(key);
                if (item != null) {
                    wanted.put(item, Nbt.getInt(lines, key));
                }
            }
            return request(wanted);
        }
        Mode mode = Mode.byId(Nbt.getString(tag, "mode"));
        if (mode == null || mode == Mode.ANY) {
            return EVERYTHING;
        }
        if (mode == Mode.REMEMBER) {
            return remember(read(Nbt.getList(tag, "items", Tag.TAG_STRING)));
        }
        if (Nbt.contains(tag, "rules", Tag.TAG_LIST)) {
            List<Rule> rules = new ArrayList<>();
            ListTag list = Nbt.getList(tag, "rules", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag line = Nbt.getCompound(list, i);
                // A rule whose id no longer parses is skipped so the rest of the filter still loads.
                ResourceLocation id = ResourceLocation.tryParse(Nbt.getString(line, "id"));
                if (id != null) {
                    rules.add(new Rule(!Nbt.getBoolean(line, "not"), Nbt.getBoolean(line, "tag"), id));
                }
            }
            return rules(rules);
        }
        // Saved before there were rules: everything it named is taken.
        return pick(read(Nbt.getList(tag, "items", Tag.TAG_STRING)), read(Nbt.getList(tag, "tags", Tag.TAG_STRING)));
    }

    private static ListTag ids(Set<ResourceLocation> ids) {
        ListTag list = new ListTag();
        for (ResourceLocation id : ids) {
            list.add(StringTag.valueOf(id.toString()));
        }
        return list;
    }

    private static Set<ResourceLocation> read(ListTag list) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        for (int i = 0; i < list.size(); i++) {
            // An id that no longer parses is skipped so the rest of the filter still loads.
            ResourceLocation id = ResourceLocation.tryParse(Nbt.getString(list, i));
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ChestFilter filter && mode == filter.mode && items.equals(filter.items)
                && tags.equals(filter.tags) && wanted.equals(filter.wanted) && rules.equals(filter.rules) && amounts.equals(filter.amounts) && taking.equals(filter.taking);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(mode, items, tags, wanted, rules, amounts, taking);
    }

    @Override
    public String toString() {
        if (ruled()) {
            StringBuilder text = new StringBuilder("pick[");
            for (Rule rule : rules) {
                text.append(text.length() > 5 ? ", " : "").append(rule.take() ? "+" : "-").append(rule.tag() ? "#" : "").append(rule.id());
            }
            return text.append(']').toString();
        }
        return wanted.isEmpty() ? mode.id() + items : "request" + wanted;
    }
}
