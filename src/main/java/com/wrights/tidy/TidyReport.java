package com.wrights.tidy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.logistics.OwnStorage;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Stay;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.InventoryTidy.Went;

/** What has come so far of one thing the player asked for, over all the flights it takes. */
final class TidyReport {
    private record Block(Trouble why, ItemStack item) {
    }

    private Trouble whole = Trouble.NONE;
    private int stored;
    private int fetched;
    private final Map<Optional<GlobalPos>, Went> went = new LinkedHashMap<>();
    /** By place, the first thing in the way first. */
    private final Map<Integer, Block> stays = new LinkedHashMap<>();
    /** Places a wright has tried in vain. They are not tried again for the same wish. */
    private final Set<Integer> gaveUp = new HashSet<>();

    /** Nothing can be done with the storage at all. */
    void whole(Trouble trouble) {
        whole = trouble;
    }

    void trouble(int slot, Trouble why, ItemStack item) {
        stays.putIfAbsent(slot, new Block(why, item.copyWithCount(1)));
    }

    /** A wright was there, and it did not work out. */
    void gaveUp(int slot, Trouble why, ItemStack item) {
        trouble(slot, why, item);
        gaveUp.add(slot);
    }

    /** The player wants something else in that place, so it is tried again. */
    void again(int slot) {
        stays.remove(slot);
        gaveUp.remove(slot);
    }

    boolean gaveUp(int slot) {
        return gaveUp.contains(slot);
    }

    boolean gaveUp() {
        return !gaveUp.isEmpty();
    }

    /** Adds what went into the storage and came out of it. */
    void moved(OwnStorage storage) {
        storage.moved().forEach((at, both) -> {
            stored += both.stored();
            fetched += both.fetched();
            Component what = both.item().isEmpty() ? Component.empty() : both.item().getHoverName();
            went.merge(Optional.ofNullable(at), new Went(Optional.ofNullable(at), at == null ? Component.empty() : storage.name(at), both.stored(), both.fetched(), what),
                    (old, now) -> new Went(old.at(), now.name(), old.stored() + now.stored(), old.fetched() + now.fetched(), old.what().equals(now.what()) ? old.what() : Component.empty()));
        });
    }

    Result result() {
        Block first = stays.isEmpty() ? null : stays.values().iterator().next();
        List<Stay> list = new ArrayList<>();
        stays.forEach((slot, block) -> list.add(new Stay(slot, block.why())));
        return new Result(stored, fetched, whole != Trouble.NONE || first == null ? whole : first.why(), whole != Trouble.NONE || first == null ? ItemStack.EMPTY : first.item(),
                List.copyOf(went.values()), List.copyOf(list));
    }
}
