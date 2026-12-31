package com.wrights.block;

import com.wrights.platform.Nbt;
import com.wrights.platform.KeptItems;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * What was in the crystal slots of a Research Lab from when labs still grew crystals. The lab keeps it, as it was saved,
 * until its owner opens it or it is broken. A crystal that was still growing had all its ingredients left in the slots.
 */
final class OldLabCrystal {
    private static final String TAG = "Crystal";

    private ItemStackHandler items = new KeptItems();

    /** Hands everything over. After this it has nothing, so nobody can get it twice. */
    List<ItemStack> take() {
        List<ItemStack> things = things();
        items = new KeptItems();
        return things;
    }

    private List<ItemStack> things() {
        List<ItemStack> things = new ArrayList<>();
        for (int slot = 0; slot < items.getSlots(); slot++) {
            if (!items.getStackInSlot(slot).isEmpty()) {
                things.add(items.getStackInSlot(slot));
            }
        }
        return things;
    }

    void load(CompoundTag tag, HolderLookup.Provider registries) {
        items = new KeptItems();
        items.deserializeNBT(registries, Nbt.getCompound(Nbt.getCompound(tag, TAG), "Items"));
    }

    /** The way it came, each thing in its own slot. */
    void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!things().isEmpty()) {
            CompoundTag own = new CompoundTag();
            own.put("Items", items.serializeNBT(registries));
            tag.put(TAG, own);
        }
    }
}
