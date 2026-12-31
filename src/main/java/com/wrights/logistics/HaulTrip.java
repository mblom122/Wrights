package com.wrights.logistics;

import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import com.wrights.platform.Ids;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * One wright carrying one kind of item from one tagged chest to another.
 * The trip owns what is carried. The flying wright only shows it, so nothing is lost when the wright is
 * unloaded, the server stops, or a build takes the wright away.
 */
public final class HaulTrip {
    public enum Phase {
        /** On the way to pick up. The items are still in the source chest, reserved. */
        TO_SOURCE,
        /** Carrying the items to the target. */
        TO_TARGET,
        /** No target would take them. Carrying them back to where they came from. */
        BACK
    }

    private final UUID id;
    private final GlobalPos port;
    private final UUID unit;
    private final GlobalPos source;
    private GlobalPos target;
    private final Item item;
    private final int count;
    private Phase phase = Phase.TO_SOURCE;
    private final List<ItemStack> cargo = new ArrayList<>();
    /** Chests this trip has already tried to deliver to. */
    private final Set<GlobalPos> tried = new HashSet<>();
    private final long started;
    /** The player's own route it is for, or null for what goes on by itself. */
    private final UUID route;
    /** The flying wright. Not saved: after a restart the wright leaves the port again. */
    private UUID entityId;
    /** When it is back from a chest in a chunk where nothing runs, or 0. Not saved: after a restart it goes there again. */
    long farUntil;

    public HaulTrip(UUID id, GlobalPos port, UUID unit, GlobalPos source, GlobalPos target, Item item, int count, long started) {
        this(id, port, unit, source, target, item, count, started, null);
    }

    public HaulTrip(UUID id, GlobalPos port, UUID unit, GlobalPos source, GlobalPos target, Item item, int count, long started, UUID route) {
        this.route = route;
        this.id = id;
        this.port = port;
        this.unit = unit;
        this.source = source;
        this.target = target;
        this.item = item;
        this.count = count;
        this.started = started;
    }

    public UUID id() {
        return id;
    }

    /** The placed port the wright comes from. Its net is the one the trip works in. */
    public GlobalPos port() {
        return port;
    }

    public UUID unit() {
        return unit;
    }

    public GlobalPos source() {
        return source;
    }

    public GlobalPos target() {
        return target;
    }

    void retarget(GlobalPos next) {
        this.farUntil = 0;
        this.target = next;
    }

    public Item item() {
        return item;
    }

    /** How many items the trip set out to move. */
    public int count() {
        return count;
    }

    public Phase phase() {
        return phase;
    }

    public void phase(Phase next) {
        this.phase = next;
    }

    /** What the wright carries right now. Change it only through the fleet. */
    public List<ItemStack> cargo() {
        return cargo;
    }

    public int carried() {
        int total = 0;
        for (ItemStack stack : cargo) {
            total += stack.getCount();
        }
        return total;
    }

    public Set<GlobalPos> tried() {
        return tried;
    }

    public long started() {
        return started;
    }

    /** The player's own route it is for, or null. */
    public UUID route() {
        return route;
    }

    public UUID entityId() {
        return entityId;
    }

    void entityId(UUID entity) {
        this.entityId = entity;
    }

    /** Adds to what is carried, joining stacks of the same item and components. */
    public void load(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        for (ItemStack carried : cargo) {
            if (ItemStack.isSameItemSameComponents(carried, stack)) {
                carried.grow(stack.getCount());
                return;
            }
        }
        cargo.add(stack.copy());
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "id", id);
        ChestTag.writePos(tag, "port", port);
        Nbt.putUUID(tag, "unit", unit);
        ChestTag.writePos(tag, "source", source);
        ChestTag.writePos(tag, "target", target);
        tag.putString("item", BuiltInRegistries.ITEM.getKey(item).toString());
        tag.putInt("count", count);
        tag.putString("phase", phase.name());
        tag.putLong("started", started);
        if (route != null) {
            Nbt.putUUID(tag, "route", route);
        }
        ListTag stacks = new ListTag();
        for (ItemStack stack : cargo) {
            if (!stack.isEmpty()) {
                // A wright can carry more of an item than fits in one stack.
                CompoundTag entry = new CompoundTag();
                entry.put("stack", Stacks.save(stack.copyWithCount(1), registries));
                entry.putInt("count", stack.getCount());
                stacks.add(entry);
            }
        }
        tag.put("cargo", stacks);
        ListTag visited = new ListTag();
        for (GlobalPos pos : tried) {
            CompoundTag entry = new CompoundTag();
            ChestTag.writePos(entry, "", pos);
            visited.add(entry);
        }
        tag.put("tried", visited);
        return tag;
    }

    /** Null when the entry cannot be read. What it carried is then lost with it, so every field is written whole. */
    public static HaulTrip load(CompoundTag tag, HolderLookup.Provider registries) {
        GlobalPos port = ChestTag.readPos(tag, "port");
        GlobalPos source = ChestTag.readPos(tag, "source");
        GlobalPos target = ChestTag.readPos(tag, "target");
        ResourceLocation itemId = ResourceLocation.tryParse(Nbt.getString(tag, "item"));
        if (!Nbt.hasUUID(tag, "id") || !Nbt.hasUUID(tag, "unit") || port == null || source == null || target == null || itemId == null) {
            return null;
        }
        HaulTrip trip = new HaulTrip(Nbt.getUUID(tag, "id"), port, Nbt.getUUID(tag, "unit"), source, target,
                Ids.item(itemId), Nbt.getInt(tag, "count"), Nbt.getLong(tag, "started"), Nbt.hasUUID(tag, "route") ? Nbt.getUUID(tag, "route") : null);
        try {
            trip.phase = Phase.valueOf(Nbt.getString(tag, "phase"));
        } catch (IllegalArgumentException unknown) {
            trip.phase = Phase.TO_SOURCE;
        }
        ListTag stacks = Nbt.getList(tag, "cargo", Tag.TAG_COMPOUND);
        for (int i = 0; i < stacks.size(); i++) {
            CompoundTag entry = Nbt.getCompound(stacks, i);
            ItemStack stack = Stacks.parseOptional(registries, Nbt.getCompound(entry, "stack"));
            if (!stack.isEmpty()) {
                trip.cargo.add(stack.copyWithCount(Math.max(1, Nbt.getInt(entry, "count"))));
            }
        }
        if (!trip.cargo.isEmpty() && trip.phase == Phase.TO_SOURCE) {
            trip.phase = Phase.TO_TARGET;
        }
        ListTag visited = Nbt.getList(tag, "tried", Tag.TAG_COMPOUND);
        for (int i = 0; i < visited.size(); i++) {
            GlobalPos pos = ChestTag.readPos(Nbt.getCompound(visited, i), "");
            if (pos != null) {
                trip.tried.add(pos);
            }
        }
        return trip;
    }
}
