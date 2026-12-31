package com.wrights.schematic;

import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/** What jobs that are over still held, for each player. It is kept until the player is there to take it. */
public final class HeldBack {
    private final Map<UUID, List<ItemStack>> kept = new HashMap<>();

    void add(UUID player, List<ItemStack> stacks) {
        List<ItemStack> more = stacks.stream().filter(stack -> !stack.isEmpty()).toList();
        if (!more.isEmpty()) {
            kept.computeIfAbsent(player, id -> new ArrayList<>()).addAll(more);
        }
    }

    /** All that is kept for that player. It is theirs now. */
    List<ItemStack> take(UUID player) {
        List<ItemStack> stacks = kept.remove(player);
        return stacks == null ? List.of() : stacks;
    }

    ListTag save(HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        kept.forEach((player, stacks) -> {
            CompoundTag entry = new CompoundTag();
            Nbt.putUUID(entry, "player", player);
            entry.put("items", save(stacks, registries));
            list.add(entry);
        });
        return list;
    }

    void read(ListTag list, HolderLookup.Provider registries) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = Nbt.getCompound(list, i);
            if (Nbt.hasUUID(entry, "player")) {
                add(Nbt.getUUID(entry, "player"), load(Nbt.getList(entry, "items", Tag.TAG_COMPOUND), registries));
            }
        }
    }

    public static ListTag save(List<ItemStack> stacks, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        stacks.stream().filter(stack -> !stack.isEmpty()).forEach(stack -> list.add(Stacks.save(stack, registries)));
        return list;
    }

    public static List<ItemStack> load(ListTag list, HolderLookup.Provider registries) {
        List<ItemStack> stacks = new ArrayList<>();
        list.forEach(tag -> Stacks.parse(registries, tag).ifPresent(stacks::add));
        return stacks;
    }
}
