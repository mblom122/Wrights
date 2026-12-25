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

    /**
     * The machines wrights know and may feed, besides every furnace kind. A pack maker adds a block here once they
     * have seen that it only takes what it works on from above and gives what it made below. Nothing is guessed
     * from a block's sides: a bin, a tank or a heater answers for its sides too, and swallows what it is fed.
     */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> MACHINES = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.wrights.WrightsMod.MOD_ID, "machines"));

    /** Blocks that are never a machine, whatever else says they are. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> NOT_MACHINES_TAG = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.wrights.WrightsMod.MOD_ID, "not_machines"));

    /** Set by test builds only: the stand-in machines the game tests place. Null in the released mod. */
    @Nullable
    public static java.util.function.BiPredicate<Level, BlockPos> alsoKnown;

    /** Whether wrights know this block as a machine: a furnace of any kind, or a block on the list. */
    public static boolean known(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(NOT_MACHINES_TAG)) {
            return false;
        }
        return level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity || state.is(MACHINES) || alsoKnown != null && alsoKnown.test(level, pos);
    }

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
        if (state.isAir() || state.getBlock() instanceof ChestBlock || entity instanceof RoleChestBlockEntity || brews(level, pos)) {
            return null;
        }
        if (!known(level, pos)) {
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

    /**
     * A brewing stand is no machine yet, though it has sides. Its top takes only the ingredient: the bottles go in
     * from the side, where wrights put fuel and nothing else, and blaze powder is no furnace fuel. And its bottom
     * gives every bottle at once, brewed or not, so wrights would carry off the water bottles a player has just
     * put in. So the role is not offered on it, and the player is told why.
     */
    public static boolean brews(Level level, BlockPos pos) {
        return level != null && pos != null && level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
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
