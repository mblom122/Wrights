package com.wrights.tidy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import com.wrights.logistics.OwnStorage;
import com.wrights.logistics.PortStorage.Problem;
import com.wrights.tidy.TidyRules.Mode;
import com.wrights.tidy.TidyRules.Place;

/**
 * Tidies a player's inventory against the storage of their Personal Wrightport and of their placed ports around them, as {@link TidyRules} say. Only the 36 places of the
 * inventory and the hotbar are looked at, never armour, the off hand, a worn port or the place in the hand.
 *
 * <p>An item leaves its place first and what the storage did not take comes back to it at once, so none is lost and none is there twice.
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
        FAR;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Whether the item it is about is part of what is said. */
        public boolean names() {
            return this == FULL || this == REFUSED || this == SHORT || this == FAR;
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

    private final Inventory bag;
    private final TidyRules rules;
    private final OwnStorage storage;
    private int most;
    private int stored;
    private int fetched;
    private Trouble trouble = Trouble.NONE;
    private ItemStack about = ItemStack.EMPTY;
    private final List<Stay> stays = new ArrayList<>();

    private InventoryTidy(ServerPlayer player, TidyRules rules, OwnStorage storage, int most) {
        this.bag = player.getInventory();
        this.rules = rules;
        this.storage = storage;
        this.most = most;
    }

    /** Whether anything lies where it should not, or a kept item is short. It only looks at the inventory. */
    static boolean wants(Inventory bag, TidyRules rules) {
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            if (!open(bag, rules, slot)) {
                continue;
            }
            Place place = rules.place(slot);
            ItemStack there = bag.items.get(slot);
            if (place.keeps() && (there.isEmpty() || place.keeps(there) && there.getCount() < place.count()) || extra(rules, place, there) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Whether this place may be touched now. */
    private static boolean open(Inventory bag, TidyRules rules, int slot) {
        return rules.covers(slot) && slot != bag.selected && rules.place(slot).mode() != Mode.LOCKED;
    }

    /** How many of what lies in that place should not be there. */
    private static int extra(TidyRules rules, Place place, ItemStack there) {
        return there.isEmpty() || rules.stays(there) ? 0 : place.keeps(there) ? Math.max(0, there.getCount() - place.count()) : there.getCount();
    }

    private static Trouble whole(OwnStorage storage) {
        Trouble trouble = Trouble.of(storage.problem());
        return trouble == Trouble.NO_STORAGE && storage.farFromPorts() ? Trouble.FAR_PORTS : trouble;
    }

    /** What is wrong with the storage as a whole, without moving anything. */
    public static Result look(ServerPlayer player) {
        return Result.nothing(whole(OwnStorage.of(player)));
    }

    /**
     * Tidies once. Nothing moves when there is no storage that can be used.
     *
     * @param most how many times something may go to or from the storage. What finds no room does not count, so it never keeps the rest waiting
     */
    public static Result run(ServerPlayer player, TidyRules rules, int most) {
        OwnStorage storage = OwnStorage.of(player);
        Trouble whole = whole(storage);
        if (whole != Trouble.NONE) {
            return Result.nothing(whole);
        }
        InventoryTidy tidy = new InventoryTidy(player, rules, storage, most);
        try {
            tidy.all();
        } finally {
            tidy.bag.setChanged();
            player.inventoryMenu.broadcastChanges();
        }
        List<Went> went = new ArrayList<>();
        storage.moved().forEach((at, both) -> went.add(new Went(Optional.ofNullable(at), at == null ? Component.empty() : storage.name(at), both.stored(), both.fetched(), both.item().isEmpty() ? Component.empty() : both.item().getHoverName())));
        return new Result(tidy.stored, tidy.fetched, tidy.trouble, tidy.about, List.copyOf(went), List.copyOf(tidy.stays));
    }

    private void all() {
        // What lies in the place of a kept item goes first, so that there is room for it.
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            Place place = rules.place(slot);
            if (place.keeps() && open(bag, rules, slot) && !place.keeps(bag.items.get(slot))) {
                store(slot);
            }
        }
        // What the player already carries fills the kept places before the storage does.
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            for (int from = 0; from < TidyRules.PLACES && missing(slot) > 0; from++) {
                if (from != slot) {
                    shift(from, slot);
                }
            }
        }
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            if (open(bag, rules, slot)) {
                store(slot);
            }
        }
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            fetch(slot);
        }
    }

    /** How many a kept place is short of, or 0 when something else lies there. */
    private int missing(int slot) {
        Place place = rules.place(slot);
        ItemStack there = bag.items.get(slot);
        if (!place.keeps() || !open(bag, rules, slot) || !there.isEmpty() && !place.keeps(there)) {
            return 0;
        }
        return Math.max(0, place.count() - there.getCount());
    }

    private void shift(int from, int to) {
        ItemStack there = bag.items.get(from);
        Place kept = rules.place(to);
        if (!open(bag, rules, from) || !kept.keeps(there)) {
            return;
        }
        int moved = Math.min(extra(rules, rules.place(from), there), missing(to));
        if (moved > 0) {
            add(to, take(from, moved));
        }
    }

    private void store(int slot) {
        ItemStack there = bag.items.get(slot);
        int count = extra(rules, rules.place(slot), there);
        if (count == 0 || most <= 0) {
            return;
        }
        ItemStack left = take(slot, count);
        try {
            left = storage.put(left);
        } finally {
            // Also when another mod's storage fails: what it had not taken is what is left of the stack.
            stored += count - left.getCount();
            most -= left.getCount() < count ? 1 : 0;
            add(slot, left);
        }
        if (!left.isEmpty()) {
            trouble(slot, item(storage.refusal(left)), left);
        }
    }

    private void fetch(int slot) {
        int missing = missing(slot);
        if (missing == 0 || most <= 0) {
            return;
        }
        Place place = rules.place(slot);
        int got = storage.take(place.item(), missing);
        fetched += got;
        most -= got > 0 ? 1 : 0;
        add(slot, place.item().copyWithCount(got));
        if (got < missing) {
            Trouble why = item(storage.shortage(place.item()));
            trouble(slot, why == Trouble.NONE ? Trouble.SHORT : why, place.item());
        }
    }

    /** The storage as a whole can be used, so what is too far away is only the chest for this one. */
    private static Trouble item(Problem problem) {
        return problem == Problem.AWAY ? Trouble.FAR : Trouble.of(problem);
    }

    private void trouble(int slot, Trouble found, ItemStack item) {
        stays.removeIf(stay -> stay.slot() == slot);
        stays.add(new Stay(slot, found));
        if (trouble == Trouble.NONE) {
            trouble = found;
            about = item.copyWithCount(1);
        }
    }

    private ItemStack take(int slot, int count) {
        List<ItemStack> items = bag.items;
        ItemStack there = items.get(slot);
        ItemStack taken = there.copyWithCount(count);
        there.shrink(count);
        if (there.isEmpty()) {
            items.set(slot, ItemStack.EMPTY);
        }
        return taken;
    }

    /** Lays it on the same item, or in the empty place. There is always room, as it was counted or came from there. */
    private void add(int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack there = bag.items.get(slot);
        if (there.isEmpty()) {
            bag.items.set(slot, stack.copy());
        } else {
            there.grow(stack.getCount());
        }
    }
}
