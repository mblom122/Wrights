package com.wrights.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

import org.jetbrains.annotations.Nullable;

import com.wrights.WrightsMod;

/** The blocks a job leaves standing, whatever its options say. */
public final class KeptBlocks {
    /** Blocks that can't be picked up again, not even with Silk Touch. They are never dug, replaced, copied or placed. Packs can add more. */
    public static final TagKey<Block> NEVER_DIG = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "never_dig"));

    private KeptBlocks() {
    }

    public static boolean special(BlockState state) {
        return state.is(NEVER_DIG);
    }

    /** Digging also leaves every block that can store something, empty or not. */
    public static boolean fromDigging(BlockState state) {
        return special(state) || state.hasBlockEntity() || state.getBlock() instanceof EntityBlock;
    }

    /** Digging leaves what {@link #fromDigging(BlockState)} says, and what something with contents or words hangs on. */
    public static boolean fromDigging(Level level, BlockPos pos) {
        return fromDigging(level.getBlockState(pos)) || holdsUp(level, pos);
    }

    /** Whether a block beside this one would fall without it, and lose what it holds: a sign with words, most often. */
    private static boolean holdsUp(Level level, BlockPos pos) {
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (Direction side : Direction.values()) {
            beside.setWithOffset(pos, side);
            if (!level.isLoaded(beside)) {
                continue;
            }
            BlockState state = level.getBlockState(beside);
            if (!state.hasBlockEntity()) {
                continue;
            }
            BlockPos there = beside.immutable();
            try {
                if (state.canSurvive(level, there) && !state.canSurvive(new WithoutBlock(level, pos), there) && holdsData(level, there, state)) {
                    return true;
                }
            } catch (RuntimeException | LinkageError unreadable) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a block holds anything a fresh one of its kind does not: items, fluid, energy, text or settings.
     * One that can't be read counts as holding something.
     */
    public static boolean holdsData(Level level, BlockPos pos, BlockState state) {
        if (!state.hasBlockEntity()) {
            return false;
        }
        BlockEntity here = level.getBlockEntity(pos);
        if (here == null) {
            return false;
        }
        try {
            BlockEntity fresh = state.getBlock() instanceof EntityBlock block ? block.newBlockEntity(pos, state) : null;
            // What is saved is read first: looking into a dungeon chest would fill it.
            return fresh == null || !saved(level, here).equals(saved(level, fresh)) || filled(level, pos, state, here);
        } catch (RuntimeException | LinkageError unreadable) {
            return true;
        }
    }

    /** A number for all that is saved in the block, to tell later if anything changed. Null when it saves nothing or can't be read. */
    @Nullable
    public static Integer data(Level level, BlockPos pos) {
        BlockEntity here = level.getBlockEntity(pos);
        if (here == null) {
            return null;
        }
        try {
            return saved(level, here).hashCode();
        } catch (RuntimeException | LinkageError unreadable) {
            return null;
        }
    }

    /** Takes the block's contents away with it, so that nothing falls out when it is removed. */
    public static void forget(Level level, BlockPos pos) {
        level.removeBlockEntity(pos);
    }

    private static CompoundTag saved(Level level, BlockEntity entity) {
        return entity.saveWithoutMetadata(level.registryAccess());
    }

    private static boolean filled(Level level, BlockPos pos, BlockState state, BlockEntity entity) {
        if (filled(level, pos, state, entity, null)) {
            return true;
        }
        for (Direction side : Direction.values()) {
            if (filled(level, pos, state, entity, side)) {
                return true;
            }
        }
        return false;
    }

    private static boolean filled(Level level, BlockPos pos, BlockState state, BlockEntity entity, @Nullable Direction side) {
        IItemHandler items = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, entity, side);
        for (int i = 0; items != null && i < items.getSlots(); i++) {
            if (!items.getStackInSlot(i).isEmpty()) {
                return true;
            }
        }
        IFluidHandler fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, state, entity, side);
        for (int i = 0; fluids != null && i < fluids.getTanks(); i++) {
            if (!fluids.getFluidInTank(i).isEmpty()) {
                return true;
            }
        }
        IEnergyStorage energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, entity, side);
        return energy != null && energy.getEnergyStored() > 0;
    }
}
