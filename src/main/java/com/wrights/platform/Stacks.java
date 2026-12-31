package com.wrights.platform;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/** Saves and loads items. The saved form must stay readable by every supported game version. */
public final class Stacks {
    private Stacks() {}

    public static Optional<ItemStack> parse(HolderLookup.Provider registries, Tag tag) { return ItemStack.parse(registries, tag); }

    /** An empty tag gives an empty stack. */
    public static ItemStack parseOptional(HolderLookup.Provider registries, CompoundTag tag) { return ItemStack.parseOptional(registries, tag); }

    /** Fails for an empty stack. */
    public static Tag save(ItemStack stack, HolderLookup.Provider registries) { return stack.save(registries); }
    public static Tag save(ItemStack stack, HolderLookup.Provider registries, Tag into) { return stack.save(registries, into); }
}
