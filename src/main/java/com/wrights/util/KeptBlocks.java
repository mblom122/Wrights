package com.wrights.util;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirtPathBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** How many blocks that break this follows from one block. With more than that nobody knows what is at the end, and the block stays. */
    private static final int MAX_ATTACHED = 256;

    private KeptBlocks() {
    }

    public static boolean special(BlockState state) {
        return state.is(NEVER_DIG);
    }

    /** Digging also leaves every block that can store something, empty or not. */
    public static boolean fromDigging(BlockState state) {
        return special(state) || !sign(state) && (state.hasBlockEntity() || state.getBlock() instanceof EntityBlock);
    }

    /** Signs and hanging signs are taken like any other block, with words or without. */
    public static boolean sign(BlockState state) {
        return state.getBlock() instanceof SignBlock;
    }

    /** Whether it can store something that has to be looked after. */
    public static boolean stores(BlockState state) {
        return state.hasBlockEntity() && !sign(state);
    }

    /**
     * Whether something may be stored in it, as far as a player can tell by the block. A bed and a bell only have their looks
     * there. Those are known by their very own class: a block of another mod that builds on them may store more.
     */
    public static boolean mayHoldThings(BlockState state) {
        Class<?> kind = state.getBlock().getClass();
        return stores(state) && kind != BedBlock.class && kind != BellBlock.class;
    }

    /** Whether it is an ordinary block but for the tag: it stores nothing, and a pack may have put a whole floor of it there. */
    public static boolean onlyNeverDug(BlockState state) {
        return special(state) && !stores(state);
    }

    /** Digging leaves what {@link #fromDigging(BlockState)} says, and what something with contents hangs on. */
    public static boolean fromDigging(Level level, BlockPos pos) {
        return fromDigging(level.getBlockState(pos)) || holdsUp(level, pos, AIR, AIR, there -> false);
    }

    /**
     * Whether something with contents would be lost with this block: a named banner that stands on it, or suspicious
     * sand above it, which falls. Signs do not count. What breaks or falls can take the next one with it, so this goes on from block to block.
     *
     * @param now    what stands here right after, when the blocks beside it look
     * @param after  what stands here in the end, when the blocks above it fall
     * @param goesToo what the same job is to take away itself, and so needs no support
     */
    public static boolean holdsUp(Level level, BlockPos pos, BlockState now, BlockState after, Predicate<BlockPos> goesToo) {
        return walk(level, pos, now, after, goesToo, new ArrayList<>());
    }

    /** The signs that fall off when {@code after} stands here: those on this block, and those on what falls or breaks with it. */
    public static List<BlockPos> signsOn(Level level, BlockPos pos, BlockState after) {
        return attachedTo(level, pos, after).stream().filter(there -> sign(level.getBlockState(there))).toList();
    }

    /** Everything that breaks when {@code after} stands here, such as a torch when it is leaves. The nearest comes first. */
    public static List<BlockPos> attachedTo(Level level, BlockPos pos, BlockState after) {
        List<BlockPos> broken = new ArrayList<>();
        walk(level, pos, after, after, there -> true, broken);
        return broken;
    }

    private static boolean walk(Level level, BlockPos pos, BlockState now, BlockState after, Predicate<BlockPos> goesToo, List<BlockPos> broken) {
        Map<BlockPos, BlockState> gone = new HashMap<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        pos = pos.immutable();
        gone.put(pos, now);
        next.add(pos);
        WithoutBlock without = new WithoutBlock(level, gone);
        int attached = 0;
        while (!next.isEmpty()) {
            BlockPos from = next.poll();
            for (Direction side : Direction.values()) {
                BlockPos there = from.relative(side);
                if (gone.containsKey(there) || !level.isLoaded(there)) {
                    continue;
                }
                BlockState state = level.getBlockState(there);
                if (state.isAir() || !otherHalf(level.getBlockState(from), side, state) && !breaks(level, without, there, state)) {
                    continue;
                }
                if (!goesToo.test(there) && holdsData(level, there, state)) {
                    return true;
                }
                broken.add(there);
                if (++attached > MAX_ATTACHED) {
                    return true;
                }
                gone.put(there, AIR);
                next.add(there);
            }
            if (from.equals(pos) && !FallingBlock.isFree(after)) {
                continue;
            }
            // Only air is over the top of the world, so a column always ends.
            BlockPos above = from.above();
            BlockState state = level.getBlockState(above);
            if (state.getBlock() instanceof Fallable && !gone.containsKey(above)) {
                if (fromDigging(state) && !goesToo.test(above)) {
                    return true;
                }
                gone.put(above, AIR);
                next.add(above);
            }
        }
        return false;
    }

    /** A door or a tall flower: one half never stays without the other. */
    private static boolean otherHalf(BlockState from, Direction side, BlockState there) {
        var half = BlockStateProperties.DOUBLE_BLOCK_HALF;
        return from.hasProperty(half) && there.is(from.getBlock()) && side == (from.getValue(half) == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN)
                && there.getValue(half) != from.getValue(half);
    }

    /** Whether a block that stands now would not without the ones that are gone. One that can't tell counts only when it can store something. */
    private static boolean breaks(Level level, WithoutBlock without, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof FarmBlock || state.getBlock() instanceof DirtPathBlock) {
            // Turns into dirt.
            return false;
        }
        try {
            return !state.canSurvive(without, pos) && state.canSurvive(level, pos);
        } catch (RuntimeException | LinkageError unreadable) {
            return state.hasBlockEntity();
        }
    }

    /**
     * Whether a block holds anything a fresh one of its kind does not: items, fluid, energy or settings. A sign never does.
     * One that can't be read counts as holding something.
     */
    public static boolean holdsData(Level level, BlockPos pos, BlockState state) {
        if (!stores(state)) {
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
