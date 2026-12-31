package com.wrights.tidy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import com.wrights.logistics.OwnStorage;
import com.wrights.logistics.OwnStorage.Stop;
import com.wrights.logistics.SafeGive;
import com.wrights.platform.Players;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.TidyTrip.Load;
import com.wrights.tidy.TidyTrip.Step;

/**
 * What a wright does when it is there: at the player, or at a place in the storage. {@link TidyFleet} flies it.
 *
 * <p>Everything is looked at again on the spot, as the player may have moved things since the wright left. An item is in the inventory,
 * with the wright, in the storage, or on the player's pile, and never in two of them.
 */
final class TidyWork {
    private final ServerPlayer player;
    private final TidyRules rules;
    private final TidyTrip trip;
    private final TidyReport report;
    /** Takes what there is no room for. It is given to the player later. */
    private final Consumer<ItemStack> pile;
    private final Inventory bag;

    TidyWork(ServerPlayer player, TidyRules rules, TidyTrip trip, TidyReport report, Consumer<ItemStack> pile) {
        this.player = player;
        this.rules = rules;
        this.trip = trip;
        this.report = report;
        this.pile = pile;
        this.bag = player.getInventory();
    }

    // ------------------------------------------------------------------ at the player

    /** Takes what should still leave. */
    void take() {
        List<Load> takes = List.copyOf(trip.takes);
        trip.takes.clear();
        for (Load load : takes) {
            ItemStack there = Players.items(bag).get(load.slot());
            int count = !ItemStack.isSameItemSameComponents(there, load.stack()) ? 0
                    : Math.min(load.stack().getCount(), InventoryTidy.leaves(bag, rules, load.slot(), load.picked()));
            if (count > 0) {
                trip.away.add(load.with(InventoryTidy.take(Players.items(bag), load.slot(), count)));
            }
        }
        changed();
        // The places that are free now are filled with what the player carries loose, before anything is fetched for them.
        boolean all = takes.stream().anyMatch(load -> !load.picked());
        InventoryTidy.Wish wish = new InventoryTidy.Wish(all, all, takes.stream().filter(Load::picked).map(Load::slot).collect(java.util.stream.Collectors.toSet()));
        InventoryTidy.gather(player, rules, wish);
    }

    /** Gives the player what it holds for them. What no place wants any more goes back to the storage. */
    void hand() {
        List<Load> got = List.copyOf(trip.got);
        trip.got.clear();
        got.forEach(load -> {
            ItemStack rest = fill(load);
            if (!rest.isEmpty()) {
                trip.away.add(load.with(rest));
            }
        });
        returned(trip.back);
        changed();
    }

    /** Lays it where it is kept: in its own place first, then in the others that keep it. Gives what is left. */
    private ItemStack fill(Load load) {
        ItemStack rest = load.stack();
        for (int i = -1; i < TidyRules.PLACES && !rest.isEmpty(); i++) {
            int slot = i < 0 ? load.slot() : i;
            int count = Math.min(rest.getCount(), InventoryTidy.lacks(bag, rules, slot, rest, i < 0 && load.picked()));
            if (count > 0) {
                InventoryTidy.add(Players.items(bag), slot, rest.split(count));
            }
        }
        return rest;
    }

    /** Lays each where it came from, else where there is room, else on the pile. */
    private void returned(List<Load> loads) {
        List<Load> all = List.copyOf(loads);
        loads.clear();
        for (Load load : all) {
            ItemStack rest = load.stack();
            ItemStack there = Players.items(bag).get(load.slot());
            int room = there.isEmpty() ? rest.getMaxStackSize() : ItemStack.isSameItemSameComponents(there, rest) ? Math.max(0, there.getMaxStackSize() - there.getCount()) : 0;
            if (room > 0) {
                InventoryTidy.add(Players.items(bag), load.slot(), rest.split(Math.min(room, rest.getCount())));
            }
            ItemStack left = SafeGive.give(player, rest);
            if (!left.isEmpty()) {
                pile.accept(left);
            }
        }
    }

    private void changed() {
        bag.setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    // ------------------------------------------------------------------ at the storage

    /** Where it goes with the first of its loads. What has no place to go is given up. Null when it has nothing more to do at the storage. */
    @Nullable
    Stop stop() {
        while (trip.stop == null && (trip.step() == Step.STORE || trip.step() == Step.FETCH)) {
            boolean stores = trip.step() == Step.STORE;
            List<Load> loads = stores ? trip.away : trip.brings;
            Load first = loads.getFirst();
            OwnStorage storage = OwnStorage.of(player);
            // What is not wanted any more is not fetched.
            int wanted = stores ? first.stack().getCount() : wanted(first);
            Map<Stop, Integer> places = wanted <= 0 ? Map.of() : stores ? storage.room(first.stack()) : storage.lies(first.stack(), wanted);
            trip.stop = places.keySet().stream().filter(place -> !trip.tried.contains(place)).findFirst().orElse(null);
            if (trip.stop != null) {
                break;
            }
            trip.tried.clear();
            loads.removeFirst();
            Trouble whole = InventoryTidy.whole(storage);
            if (stores) {
                report.gaveUp(first.slot(), whole != Trouble.NONE ? whole : InventoryTidy.item(storage.refusal(first.stack())), first.stack());
                trip.back.add(first);
                // Its place is not free after all.
                trip.brings.removeIf(load -> load.slot() == first.slot());
            } else if (wanted > 0) {
                Trouble why = whole != Trouble.NONE ? whole : InventoryTidy.item(storage.shortage(first.stack()));
                report.gaveUp(first.slot(), why == Trouble.NONE ? Trouble.SHORT : why, first.stack());
            }
        }
        return trip.stop;
    }

    /** How many of what it is to fetch the place lacks now. */
    private int wanted(Load load) {
        return Math.min(load.stack().getCount(), InventoryTidy.lacks(bag, rules, load.slot(), load.stack(), load.picked()));
    }

    /** It is there: everything it can do in that place is done. */
    void arrive() {
        Stop stop = trip.stop;
        trip.stop = null;
        if (stop == null) {
            return;
        }
        OwnStorage storage = OwnStorage.of(player);
        boolean stores = trip.step() == Step.STORE;
        if (!(stores ? store(storage, stop) : fetch(storage, stop))) {
            trip.tried.add(stop);
        }
        report.moved(storage);
    }

    /** True when the first of its loads got any further. The others go along only where they would be put anyway: each has its own best chest. */
    private boolean store(OwnStorage storage, @Nullable Stop stop) {
        boolean moved = false;
        boolean first = true;
        for (int at = 0; at < trip.away.size(); first = false) {
            Load load = trip.away.get(at);
            if (stop != null && !first && !stop.equals(best(storage.room(load.stack())))) {
                at++;
                continue;
            }
            int before = load.stack().getCount();
            ItemStack left = load.stack();
            try {
                left = stop == null ? storage.put(left) : storage.put(left, stop);
            } finally {
                // Also when another mod's storage fails: what it had not taken is what is left of the stack.
                if (left.isEmpty()) {
                    trip.away.remove(at);
                } else {
                    trip.away.set(at++, load.with(left));
                }
            }
            moved |= first && left.getCount() < before;
        }
        return moved;
    }

    @Nullable
    private static Stop best(Map<Stop, Integer> places) {
        return places.keySet().stream().findFirst().orElse(null);
    }

    private boolean fetch(OwnStorage storage, Stop stop) {
        List<Load> loads = List.copyOf(trip.brings);
        List<Load> left = new ArrayList<>();
        boolean moved = false;
        for (int i = 0; i < loads.size(); i++) {
            Load load = loads.get(i);
            int wanted = wanted(load);
            if (i > 0 && wanted > 0 && !stop.equals(best(storage.lies(load.stack(), wanted)))) {
                // It is fetched where it is taken from first.
                left.add(load);
                continue;
            }
            int got = wanted <= 0 ? 0 : Math.max(0, storage.take(load.stack(), wanted, stop));
            if (got > 0) {
                trip.got.add(load.with(load.stack().copyWithCount(got)));
            }
            if (got < wanted) {
                left.add(load.with(load.stack().copyWithCount(wanted - got)));
            }
            moved |= i == 0 && (got > 0 || wanted <= 0);
        }
        trip.brings.clear();
        trip.brings.addAll(left);
        return moved;
    }

    // ------------------------------------------------------------------ without a flight

    /**
     * The wright cannot fly on. What it holds is put where it belongs at once, and nothing more is done.
     *
     * @param here whether the player can be given anything. Else what the storage does not take waits on the pile
     */
    void settle(boolean here) {
        trip.takes.clear();
        trip.brings.clear();
        trip.stop = null;
        List<Load> got = List.copyOf(trip.got);
        trip.got.clear();
        for (Load load : got) {
            ItemStack rest = here ? fill(load) : load.stack();
            if (!rest.isEmpty()) {
                trip.away.add(load.with(rest));
            }
        }
        if (!here) {
            trip.away.addAll(trip.back);
            trip.back.clear();
        }
        if (!trip.away.isEmpty()) {
            OwnStorage storage = OwnStorage.of(player);
            store(storage, null);
            report.moved(storage);
        }
        trip.back.addAll(trip.away);
        trip.away.clear();
        if (here) {
            returned(trip.back);
            changed();
        } else {
            trip.back.forEach(load -> pile.accept(load.stack()));
            trip.back.clear();
        }
    }
}
