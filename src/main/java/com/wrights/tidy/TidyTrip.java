package com.wrights.tidy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import com.wrights.logistics.OwnStorage;
import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;

/** One wright that carries things between a player's inventory and their storage. What it holds is saved with the world. */
final class TidyTrip {
    /**
     * Some of one item.
     *
     * @param slot   the place it leaves, or the one it is for
     * @param picked the player picked an item for that place
     */
    record Load(int slot, ItemStack stack, boolean picked) {
        Load with(ItemStack stack) {
            return new Load(slot, stack, picked);
        }
    }

    /** What it does next. */
    enum Step {
        /** Takes things from the player. */
        TAKE,
        /** Puts them in the storage. */
        STORE,
        /** Takes things out of the storage. */
        FETCH,
        /** Gives them to the player. */
        HAND, DONE
    }

    final UUID owner;
    final UUID unit;
    /** The port it lives in, or null for the one the player wears. */
    @Nullable
    final BlockPos home;
    final ResourceKey<Level> dimension;
    /** The player asked for it. Else it is done by itself. */
    final boolean asked;
    /** To be taken from the player. They still have it. */
    final List<Load> takes = new ArrayList<>();
    /** It holds this, for the storage. */
    final List<Load> away = new ArrayList<>();
    /** To be fetched. It is still in the storage. */
    final List<Load> brings = new ArrayList<>();
    /** It holds this, for the player. */
    final List<Load> got = new ArrayList<>();
    /** It holds this, which the storage did not take, for the place it came from. */
    final List<Load> back = new ArrayList<>();

    // Not saved: after a stop the wright leaves its port again.
    @Nullable
    UUID entity;
    /** The place in the storage it is on its way to. */
    @Nullable
    OwnStorage.Stop stop;
    /** Those that did nothing for the first of its loads. */
    final Set<OwnStorage.Stop> tried = new HashSet<>();
    int pause;
    /** When it last got something done, in game time, or -1. */
    long since = -1;
    /** When it counts as there, for a place it cannot fly to. */
    long until;

    TidyTrip(UUID owner, UUID unit, @Nullable BlockPos home, ResourceKey<Level> dimension, boolean asked) {
        this.owner = owner;
        this.unit = unit;
        this.home = home;
        this.dimension = dimension;
        this.asked = asked;
    }

    TidyTrip load(InventoryTidy.Plan plan) {
        plan.takes().forEach(load -> takes.add(load.with(load.stack().copy())));
        plan.brings().forEach(load -> brings.add(load.with(load.stack().copy())));
        return this;
    }

    Step step() {
        return !takes.isEmpty() ? Step.TAKE : !away.isEmpty() ? Step.STORE : !brings.isEmpty() ? Step.FETCH : !got.isEmpty() || !back.isEmpty() ? Step.HAND : Step.DONE;
    }

    /** What it holds, to show under it. */
    ItemStack shown() {
        List<Load> held = new ArrayList<>(away);
        held.addAll(got);
        held.addAll(back);
        return held.isEmpty() ? ItemStack.EMPTY : held.getFirst().stack().copyWithCount(Math.max(1, held.stream().mapToInt(load -> load.stack().getCount()).sum()));
    }

    // ------------------------------------------------------------------ saved

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "owner", owner);
        Nbt.putUUID(tag, "unit", unit);
        if (home != null) {
            tag.put("home", Nbt.writeBlockPos(home));
        }
        tag.putString("dimension", Ids.of(dimension).toString());
        tag.putBoolean("asked", asked);
        tag.put("takes", save(takes, registries));
        tag.put("away", save(away, registries));
        tag.put("brings", save(brings, registries));
        tag.put("got", save(got, registries));
        tag.put("back", save(back, registries));
        return tag;
    }

    private static ListTag save(List<Load> loads, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Load load : loads) {
            // A stack is saved with no more than the game lets one hold.
            for (int left = load.stack.getCount(); left > 0; left -= Item.ABSOLUTE_MAX_STACK_SIZE) {
                CompoundTag one = new CompoundTag();
                one.putInt("slot", load.slot);
                one.putBoolean("picked", load.picked);
                one.put("item", Stacks.save(load.stack.copyWithCount(Math.min(left, Item.ABSOLUTE_MAX_STACK_SIZE)), registries));
                list.add(one);
            }
        }
        return list;
    }

    /** Null when it is not whole. */
    @Nullable
    static TidyTrip load(CompoundTag tag, HolderLookup.Provider registries) {
        ResourceLocation level = ResourceLocation.tryParse(Nbt.getString(tag, "dimension"));
        if (!Nbt.hasUUID(tag, "owner") || !Nbt.hasUUID(tag, "unit") || level == null) {
            return null;
        }
        TidyTrip trip = new TidyTrip(Nbt.getUUID(tag, "owner"), Nbt.getUUID(tag, "unit"), Nbt.readBlockPos(tag, "home").orElse(null), ResourceKey.create(Registries.DIMENSION, level), Nbt.getBoolean(tag, "asked"));
        load(trip.takes, Nbt.getList(tag, "takes", Tag.TAG_COMPOUND), registries);
        load(trip.away, Nbt.getList(tag, "away", Tag.TAG_COMPOUND), registries);
        load(trip.brings, Nbt.getList(tag, "brings", Tag.TAG_COMPOUND), registries);
        load(trip.got, Nbt.getList(tag, "got", Tag.TAG_COMPOUND), registries);
        load(trip.back, Nbt.getList(tag, "back", Tag.TAG_COMPOUND), registries);
        return trip;
    }

    private static void load(List<Load> loads, ListTag list, HolderLookup.Provider registries) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = Nbt.getCompound(list, i);
            ItemStack stack = Stacks.parseOptional(registries, Nbt.getCompound(one, "item"));
            if (!stack.isEmpty()) {
                loads.add(new Load(Math.clamp(Nbt.getInt(one, "slot"), 0, TidyRules.PLACES - 1), stack, Nbt.getBoolean(one, "picked")));
            }
        }
    }
}
