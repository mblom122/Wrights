package com.wrights.platform;

import org.jetbrains.annotations.Nullable;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
//? if >=26.1 {
/*import net.minecraft.nbt.NbtOps;
*///?}
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/** Saves and loads items. The saved form must stay readable by every supported game version. */
public final class Stacks {
    //? if >=26.1 {
    /*private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    *///?}

    private Stacks() {}

    //? if >=26.1 {
    /*public static Optional<ItemStack> parse(HolderLookup.Provider registries, Tag tag) {
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).resultOrPartial(wrong -> LOGGER.error("Tried to load invalid item: '{}'", wrong));
    }

    public static ItemStack parseOptional(HolderLookup.Provider registries, CompoundTag tag) { return tag.isEmpty() ? ItemStack.EMPTY : parse(registries, tag).orElse(ItemStack.EMPTY); }

    public static Tag save(ItemStack stack, HolderLookup.Provider registries) { return save(stack, registries, new CompoundTag()); }

    public static Tag save(ItemStack stack, HolderLookup.Provider registries, Tag into) {
        if (stack.isEmpty()) {
            throw new IllegalStateException("Cannot save an empty stack");
        }
        return ItemStack.CODEC.encode(stack, registries.createSerializationContext(NbtOps.INSTANCE), into).getOrThrow();
    }

    public static ItemStack leftover(ItemStack stack) {
        var left = stack.getItem().getCraftingRemainder(stack);
        return left == null ? ItemStack.EMPTY : left.create();
    }

    public static int burnTime(ItemStack stack, @Nullable RecipeType<?> type) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        var fuels = server != null ? server.fuelValues() : Game.dist() == net.neoforged.api.distmarker.Dist.CLIENT ? com.wrights.platform.client.ClientFuel.values() : null;
        return fuels == null ? 0 : stack.getBurnTime(type, fuels);
    }
    *///?} else {
    public static Optional<ItemStack> parse(HolderLookup.Provider registries, Tag tag) { return ItemStack.parse(registries, tag); }

    /** An empty tag gives an empty stack. */
    public static ItemStack parseOptional(HolderLookup.Provider registries, CompoundTag tag) { return ItemStack.parseOptional(registries, tag); }

    /** Fails for an empty stack. */
    public static Tag save(ItemStack stack, HolderLookup.Provider registries) { return stack.save(registries); }
    public static Tag save(ItemStack stack, HolderLookup.Provider registries, Tag into) { return stack.save(registries, into); }

    /** What is left of it when it is used up, such as the bucket. Empty when nothing is. */
    public static ItemStack leftover(ItemStack stack) { return stack.hasCraftingRemainingItem() ? stack.getCraftingRemainingItem() : ItemStack.EMPTY; }
    /** Ticks it burns in a furnace. */
    public static int burnTime(ItemStack stack, @Nullable RecipeType<?> type) { return stack.getBurnTime(type); }
    //?}
}
