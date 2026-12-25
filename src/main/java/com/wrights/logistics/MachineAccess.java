package com.wrights.logistics;

import java.util.Arrays;

import javax.annotation.Nullable;

import com.wrights.block.RoleChestBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.SidedInvWrapper;

/**
 * A block that things are put into on one side and come out of on another: a furnace, a blast furnace, a smoker,
 * and other mods' machines. Wrights put in through the top, take out through the bottom, and add fuel through a
 * side, each by the block's own rules for that side. They never take from where they put in, and never put in
 * where they take out.
 */
public final class MachineAccess {
    /**
     * The sides of one machine.
     *
     * @param input  what the top side lets in
     * @param fuel   what a side lets in, for a furnace of any kind; null for every other machine
     * @param output what the bottom side gives
     * @param cooks  what a furnace of any kind makes its things by; null for every other machine
     */
    public record Sides(ItemAccess input, @Nullable ItemAccess fuel, ItemAccess output, @Nullable RecipeType<? extends AbstractCookingRecipe> cooks) {
    }

    private MachineAccess() {
    }

    /** Whether the block at {@code pos} is a machine: it has sides of its own for what goes in and what comes out. */
    /** Mods whose blocks are parts of a digital storage network: none of them is offered the Machine role. */
    private static final java.util.Set<String> NOT_MACHINES = java.util.Set.of("ae2", "refinedstorage");

    public static boolean is(Level level, BlockPos pos) {
        return at(level, pos) != null;
    }

    /** The machine at {@code pos}, or null when the block is none: a chest, a barrel, or anything with the same slots on every side. */
    @Nullable
    public static Sides at(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        BlockEntity entity = level.getBlockEntity(pos);
        if (state.isAir() || state.getBlock() instanceof ChestBlock || entity instanceof RoleChestBlockEntity) {
            return null;
        }
        if (NOT_MACHINES.contains(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) {
            // A block of a storage network is no machine here: its sides lead into the network, and what a wright
            // put in on one could come out on another for ever.
            return null;
        }
        if (entity instanceof WorldlyContainer worldly && Arrays.equals(sorted(worldly.getSlotsForFace(Direction.UP)), sorted(worldly.getSlotsForFace(Direction.DOWN)))) {
            // The same slots above and below, as a shulker box has: a container, not a machine.
            return null;
        }
        IItemHandler top = side(level, pos, state, entity, Direction.UP);
        IItemHandler bottom = side(level, pos, state, entity, Direction.DOWN);
        if (top == null || bottom == null || top == bottom || top instanceof InvWrapper || bottom instanceof InvWrapper
                || top.getSlots() <= 0 || bottom.getSlots() <= 0) {
            return null;
        }
        boolean furnace = entity instanceof AbstractFurnaceBlockEntity;
        IItemHandler beside = furnace ? side(level, pos, state, entity, Direction.NORTH) : null;
        return new Sides(ItemAccess.of(top, entity), beside == null ? null : ItemAccess.of(beside, entity), ItemAccess.of(bottom, entity),
                !furnace ? null : entity instanceof BlastFurnaceBlockEntity ? RecipeType.BLASTING : entity instanceof SmokerBlockEntity ? RecipeType.SMOKING : RecipeType.SMELTING);
    }

    /** What a side of the block lets through: the block's own answer, and for a vanilla machine without one, its slots for that face. */
    @Nullable
    private static IItemHandler side(Level level, BlockPos pos, BlockState state, BlockEntity entity, Direction side) {
        IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, entity, side);
        if (handler == null && entity instanceof WorldlyContainer worldly) {
            return new SidedInvWrapper(worldly, side);
        }
        return handler;
    }

    private static int[] sorted(int[] slots) {
        int[] copy = slots.clone();
        Arrays.sort(copy);
        return copy;
    }

    /** Whether a furnace of any kind can make something of this item. True for every other machine: only it knows. */
    public static boolean makes(Level level, Sides sides, ItemStack stack) {
        return sides.cooks() == null || level.getRecipeManager().getRecipeFor(sides.cooks(), new SingleRecipeInput(stack), level).isPresent();
    }

    /** How many of this stack the side would take now. Asked without changing anything. */
    public static int takes(ItemAccess side, ItemStack stack) {
        int room = 0;
        for (int slot = 0; slot < side.slots() && room < stack.getCount(); slot++) {
            ItemStack held = side.stack(slot);
            if (held.isEmpty()) {
                room += side.accepts(slot, stack.copyWithCount(1)) ? side.limit(slot, stack) : 0;
            } else if (ItemStack.isSameItemSameComponents(held, stack) && side.accepts(slot, stack.copyWithCount(1))) {
                room += Math.max(0, side.limit(slot, stack) - held.getCount());
            }
        }
        return Math.min(room, stack.getCount());
    }
}
