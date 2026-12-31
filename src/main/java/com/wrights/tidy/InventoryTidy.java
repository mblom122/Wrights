package com.wrights.tidy;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import com.wrights.logistics.OwnStorage;
import com.wrights.logistics.PortStorage.Problem;
import com.wrights.platform.Players;
import com.wrights.tidy.TidyRules.Mode;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyTrip.Load;

/**
 * Works out what should leave a player's inventory and what should come to it, as {@link TidyRules} say, against the storage of their
 * Personal Wrightport and of their placed ports around them. A wright then carries it: see {@link TidyFleet}. Only the 36 places of the
 * inventory and the hotbar are looked at, never armour, the off hand or a worn port. The place in the hand can be filled up, but nothing is
 * taken out of it, unless the player picks another item for it.
 */
public final class InventoryTidy {
    /** What was in the way. Sent to the client by its place in the list. */
    public enum Trouble {
        NONE,
        /** There is no storage at all. */
        NO_STORAGE,
        CHEST_GONE, CHEST_SHUT,
        /** The storage is in a place that is not loaded. */
        AWAY,
        /** The digital storage does not answer: it has no power, or it is gone. */
        OFF,
        /** No room for an item. */
        FULL,
        /** No chest lets an item in. */
        REFUSED,
        /** The storage has too few of a kept item. */
        SHORT,
        /** There is no storage here, and the player's placed ports are too far away. */
        FAR_PORTS,
        /** The chest that takes an item, or that has a kept one, is too far away. */
        FAR,
        /** A port, a wright or the controller lies where something else should be kept. */
        STAYS;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Whether the item it is about is part of what is said. */
        public boolean names() {
            return this == FULL || this == REFUSED || this == SHORT || this == FAR || this == STAYS;
        }

        static Trouble of(Problem problem) {
            return switch (problem) {
                case OK -> NONE;
                case CHEST_GONE -> CHEST_GONE;
                case CHEST_SHUT -> CHEST_SHUT;
                case AWAY -> AWAY;
                case NET_OFF -> OFF;
                case CHEST_FULL, NET_FULL, FULL -> FULL;
                case CHEST_REFUSES -> REFUSED;
                case NO_CHEST, NO_NETWORK, NO_NET_CHEST, NOTHING -> NO_STORAGE;
            };
        }
    }

    /**
     * A place things went to or came from.
     *
     * @param at   the chest, or empty for the digital storage
     * @param name of the chest
     * @param what the item it was, or empty when there were several kinds
     */
    public record Went(Optional<GlobalPos> at, Component name, int stored, int fetched, Component what) {
    }

    /** Why what lies in a place is still there, or why a kept place is short. */
    public record Stay(int slot, Trouble why) {
    }

    /**
     * What came of it.
     *
     * @param stored  items that went to the storage
     * @param fetched items that came from it
     * @param trouble the first thing that was in the way
     * @param about   the item it was about, or empty
     * @param went    where things went and came from
     * @param stays   each place that is not as the player wants it, and why
     */
    public record Result(int stored, int fetched, Trouble trouble, ItemStack about, List<Went> went, List<Stay> stays) {
        public Result(int stored, int fetched, Trouble trouble, ItemStack about) {
            this(stored, fetched, trouble, about, List.of(), List.of());
        }

        static Result nothing(Trouble trouble) {
            return new Result(0, 0, trouble, ItemStack.EMPTY);
        }
    }

    /**
     * What the player wants done.
     *
     * @param tidy  what should not be there goes to the storage
     * @param fill  the places that keep an item are filled from the storage
     * @param picks places the player picked an item for. What else lies there goes to the storage, also out of the hand, and then the place is filled
     */
    record Wish(boolean tidy, boolean fill, Set<Integer> picks) {
        static final Wish NOTHING = new Wish(false, false, Set.of());
        static final Wish ALL = new Wish(true, true, Set.of());

        boolean isEmpty() {
            return !tidy && !fill && picks.isEmpty();
        }

        Wish all() {
            return new Wish(true, true, picks);
        }

        Wish pick(int slot) {
            Set<Integer> more = new java.util.TreeSet<>(picks);
            more.add(slot);
            return new Wish(tidy, fill, Set.copyOf(more));
        }
    }

    /**
     * What one wright can do of it next.
     *
     * @param more something is left for another wright, or for later
     */
    record Plan(List<Load> takes, List<Load> brings, boolean more) {
        boolean isEmpty() {
            return takes.isEmpty() && brings.isEmpty();
        }
    }

    private final Inventory bag;
    private final TidyRules rules;
    /** What lies in each place: the inventory itself, or a copy to plan on. */
    private final List<ItemStack> items;
    @Nullable
    private OwnStorage storage;
    @Nullable
    private TidyReport report;
    private int carry;
    private final List<Load> takes = new ArrayList<>();
    private final List<Load> brings = new ArrayList<>();
    /** What is already on its way to the storage and from it, one stack for each kind, of any count. */
    private final List<ItemStack> going = new ArrayList<>();
    private final List<ItemStack> coming = new ArrayList<>();
    /** Places another wright is on its way to empty. */
    private final Set<Integer> busy = new HashSet<>();
    /** Places whose item the storage does not take. */
    private final Set<Integer> refused = new HashSet<>();
    private boolean more;
    private boolean shifted;

    private InventoryTidy(ServerPlayer player, TidyRules rules, List<ItemStack> items) {
        this.bag = player.getInventory();
        this.rules = rules;
        this.items = items;
    }

    // ------------------------------------------------------------------ the rules

    /** Whether there is something to send away, or a kept item is short, for those that are asked about. It only looks at the inventory. */
    static boolean wants(Inventory bag, TidyRules rules, boolean tidy, boolean fill) {
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            Place place = rules.place(slot);
            ItemStack there = Players.items(bag).get(slot);
            if (fill && rules.covers(slot) && missing(place, there) > 0 || tidy && open(bag, rules, slot) && extra(rules, place, there) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Whether something may be taken out of this place now. */
    private static boolean open(Inventory bag, TidyRules rules, int slot) {
        return rules.covers(slot) && slot != Players.slot(bag) && rules.place(slot).mode() != Mode.LOCKED;
    }

    /** How many of what lies in that place should not be there. */
    private static int extra(TidyRules rules, Place place, ItemStack there) {
        return there.isEmpty() || rules.stays(there) ? 0 : place.keeps(there) ? Math.max(0, there.getCount() - place.count()) : there.getCount();
    }

    /** How many a kept place is short of, or 0 when something else lies there. */
    private static int missing(Place place, ItemStack there) {
        return !place.keeps() || !there.isEmpty() && !place.keeps(there) ? 0 : Math.max(0, place.count() - there.getCount());
    }

    /** How many may leave that place now. @param picked the player picked another item for it */
    static int leaves(Inventory bag, TidyRules rules, int slot, boolean picked) {
        ItemStack there = Players.items(bag).get(slot);
        Place place = rules.place(slot);
        if (picked && place.keeps() && !place.keeps(there) && !TidyRules.always(there)) {
            return there.getCount();
        }
        return open(bag, rules, slot) ? extra(rules, place, there) : 0;
    }

    /** How many of that item the place lacks now. @param picked the player picked an item for it, so it is filled also in a part that is off */
    static int lacks(Inventory bag, TidyRules rules, int slot, ItemStack item, boolean picked) {
        Place place = rules.place(slot);
        return (picked || rules.covers(slot)) && place.keeps(item) ? missing(place, Players.items(bag).get(slot)) : 0;
    }

    static Trouble whole(OwnStorage storage) {
        Trouble trouble = Trouble.of(storage.problem());
        return trouble == Trouble.NO_STORAGE && storage.farFromPorts() ? Trouble.FAR_PORTS : trouble;
    }

    /** What is wrong with the storage as a whole, without moving anything. */
    public static Result look(ServerPlayer player) {
        return Result.nothing(whole(OwnStorage.of(player)));
    }

    /** The storage as a whole can be used, so what is too far away is only the chest for this one. */
    static Trouble item(Problem problem) {
        return problem == Problem.AWAY ? Trouble.FAR : Trouble.of(problem);
    }

    // ------------------------------------------------------------------ within the inventory

    /** Fills the kept places with what the player carries loose. That takes no wright. */
    static void gather(ServerPlayer player, TidyRules rules, Wish wish) {
        InventoryTidy tidy = new InventoryTidy(player, rules, Players.items(player.getInventory()));
        wish.picks().forEach(slot -> tidy.gather(slot, true));
        for (int slot = 0; (wish.tidy() || wish.fill()) && slot < TidyRules.PLACES; slot++) {
            tidy.gather(slot, false);
        }
        if (tidy.shifted) {
            tidy.bag.setChanged();
            player.inventoryMenu.broadcastChanges();
        }
    }

    private void gather(int slot, boolean picked) {
        for (int from = 0; from < TidyRules.PLACES && missing(slot, picked) > 0; from++) {
            if (from != slot && !busy.contains(from)) {
                shift(from, slot, picked);
            }
        }
    }

    /** More of the item in the hand disturbs nothing. */
    private int missing(int slot, boolean picked) {
        return picked || rules.covers(slot) ? missing(rules.place(slot), items.get(slot)) : 0;
    }

    private void shift(int from, int to, boolean picked) {
        ItemStack there = items.get(from);
        if (!open(bag, rules, from) || !rules.place(to).keeps(there)) {
            return;
        }
        int moved = Math.min(extra(rules, rules.place(from), there), missing(to, picked));
        if (moved > 0) {
            add(items, to, take(items, from, moved));
            shifted = true;
        }
    }

    // ------------------------------------------------------------------ what a wright does

    /**
     * What a wright that carries {@code carry} items does next. Nothing moves.
     *
     * @param others the wrights that are on their way for the player already. What they do is not ordered again
     * @param report told what is in the way
     */
    static Plan plan(ServerPlayer player, TidyRules rules, Wish wish, int carry, OwnStorage storage, Collection<TidyTrip> others, TidyReport report) {
        List<ItemStack> copy = new ArrayList<>();
        Players.items(player.getInventory()).forEach(stack -> copy.add(stack.copy()));
        InventoryTidy tidy = new InventoryTidy(player, rules, copy);
        tidy.storage = storage;
        tidy.carry = carry;
        tidy.report = report;
        others.forEach(tidy::knows);
        wish.picks().forEach(tidy::one);
        if (wish.tidy() || wish.fill()) {
            tidy.all(wish.tidy(), wish.fill());
        }
        return new Plan(List.copyOf(tidy.takes), List.copyOf(tidy.brings), tidy.more);
    }

    private void knows(TidyTrip trip) {
        trip.takes.forEach(load -> busy.add(load.slot()));
        trip.takes.forEach(load -> count(going, load.stack()));
        trip.away.forEach(load -> count(going, load.stack()));
        trip.brings.forEach(load -> count(coming, load.stack()));
        // It is as if they had come already.
        java.util.stream.Stream.concat(trip.brings.stream(), trip.got.stream()).forEach(load -> land(load.slot(), load.stack()));
    }

    private void land(int slot, ItemStack stack) {
        ItemStack there = items.get(slot);
        if (there.isEmpty() || ItemStack.isSameItemSameComponents(there, stack)) {
            add(items, slot, stack);
        }
    }

    private static int count(List<ItemStack> kinds, ItemStack stack) {
        for (ItemStack kind : kinds) {
            if (ItemStack.isSameItemSameComponents(kind, stack)) {
                kind.grow(stack.getCount());
                return kind.getCount();
            }
        }
        kinds.add(stack.copy());
        return stack.getCount();
    }

    private static int of(List<ItemStack> kinds, ItemStack like) {
        return kinds.stream().filter(kind -> ItemStack.isSameItemSameComponents(kind, like)).mapToInt(ItemStack::getCount).findFirst().orElse(0);
    }

    /** The player picked an item for this place. When what else lies there finds no room, nothing is fetched. */
    private void one(int slot) {
        Place place = rules.place(slot);
        ItemStack there = items.get(slot);
        if (!place.keeps()) {
            return;
        }
        if (!there.isEmpty() && !place.keeps(there)) {
            if (TidyRules.always(there)) {
                report.trouble(slot, Trouble.STAYS, there);
                return;
            }
            // Also a tool: the player asked for this place.
            store(slot, there.getCount(), true);
            if (!items.get(slot).isEmpty()) {
                return;
            }
        }
        gather(slot, true);
        fetch(slot, true);
    }

    private void all(boolean tidy, boolean fill) {
        // What lies in the place of a kept item goes first, so that there is room for it.
        for (int slot = 0; tidy && slot < TidyRules.PLACES; slot++) {
            Place place = rules.place(slot);
            if (place.keeps() && open(bag, rules, slot) && !place.keeps(items.get(slot))) {
                store(slot, extra(rules, place, items.get(slot)), false);
            }
        }
        // What the player already carries fills the kept places before the storage does.
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            gather(slot, false);
        }
        for (int slot = 0; tidy && slot < TidyRules.PLACES; slot++) {
            if (!open(bag, rules, slot)) {
                continue;
            }
            if (awaited(items.get(slot))) {
                more = true;
            } else {
                store(slot, extra(rules, rules.place(slot), items.get(slot)), false);
            }
        }
        for (int slot = 0; fill && slot < TidyRules.PLACES; slot++) {
            fetch(slot, false);
        }
    }

    /** Whether a place that keeps this is about to be emptied. Then it is not carried away first. */
    private boolean awaited(ItemStack stack) {
        for (int slot = 0; !stack.isEmpty() && slot < TidyRules.PLACES; slot++) {
            Place place = rules.place(slot);
            ItemStack there = items.get(slot);
            if (place.keeps(stack) && !there.isEmpty() && !place.keeps(there) && !refused.contains(slot) && (busy.contains(slot) || open(bag, rules, slot) && extra(rules, place, there) > 0)) {
                return true;
            }
        }
        return false;
    }

    private static int total(List<Load> loads) {
        return loads.stream().mapToInt(load -> load.stack().getCount()).sum();
    }

    private void store(int slot, int count, boolean picked) {
        if (count <= 0) {
            return;
        }
        if (busy.contains(slot)) {
            more = true;
            return;
        }
        if (report.gaveUp(slot)) {
            refused.add(slot);
            return;
        }
        int most = Math.min(count, carry - total(takes));
        more |= most < count;
        if (most <= 0) {
            return;
        }
        ItemStack there = items.get(slot);
        int before = of(going, there);
        int room = Math.clamp(sum(storage.room(there.copyWithCount(before + most))) - before, 0, most);
        if (room < most) {
            refused.add(slot);
            ItemStack left = there.copyWithCount(most - room);
            report.trouble(slot, item(storage.refusal(left)), left);
        }
        if (room > 0) {
            ItemStack load = take(items, slot, room);
            count(going, load);
            takes.add(new Load(slot, load, picked));
        }
    }

    private void fetch(int slot, boolean picked) {
        int missing = missing(slot, picked);
        if (missing == 0 || report.gaveUp(slot)) {
            return;
        }
        if (busy.contains(slot)) {
            more = true;
            return;
        }
        int most = Math.min(missing, carry - total(brings));
        more |= most < missing;
        if (most <= 0) {
            return;
        }
        ItemStack item = rules.place(slot).item();
        int before = of(coming, item);
        int lies = Math.clamp(sum(storage.lies(item, before + most)) - before, 0, most);
        if (lies > 0) {
            ItemStack load = item.copyWithCount(lies);
            count(coming, load);
            brings.add(new Load(slot, load, picked));
            add(items, slot, load);
        }
        if (lies < most) {
            Trouble why = item(storage.shortage(item));
            report.trouble(slot, why == Trouble.NONE ? Trouble.SHORT : why, item);
        }
    }

    private static int sum(Map<OwnStorage.Stop, Integer> places) {
        return places.values().stream().mapToInt(Integer::intValue).sum();
    }

    static ItemStack take(List<ItemStack> items, int slot, int count) {
        ItemStack there = items.get(slot);
        ItemStack taken = there.copyWithCount(count);
        there.shrink(count);
        if (there.isEmpty()) {
            items.set(slot, ItemStack.EMPTY);
        }
        return taken;
    }

    /** Lays it on the same item, or in the empty place. Whoever asks has counted that there is room. */
    static void add(List<ItemStack> items, int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack there = items.get(slot);
        if (there.isEmpty()) {
            items.set(slot, stack.copy());
        } else {
            there.grow(stack.getCount());
        }
    }
}
