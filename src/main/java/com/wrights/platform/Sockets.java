package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
//? if >=26.1 {
/*import net.neoforged.neoforge.transfer.access.ItemAccess;

import java.util.function.Function;
*///?}

import org.jetbrains.annotations.Nullable;

/** What other blocks and items let in and out: things, power and fluids. Null where there is no way in. */
public final class Sockets {
    private Sockets() {}

    //? if >=26.1 {
    /*@Nullable
    public static IItemHandler items(Level level, BlockPos pos, @Nullable Direction side) {
        return as(level.getCapability(Capabilities.Item.BLOCK, pos, side), IItemHandler::of);
    }

    @Nullable
    public static IItemHandler items(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        return as(level.getCapability(Capabilities.Item.BLOCK, pos, state, entity, side), IItemHandler::of);
    }

    @Nullable
    public static IEnergyStorage energy(Level level, BlockPos pos, @Nullable Direction side) {
        return as(level.getCapability(Capabilities.Energy.BLOCK, pos, side), IEnergyStorage::of);
    }

    @Nullable
    public static IEnergyStorage energy(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        return as(level.getCapability(Capabilities.Energy.BLOCK, pos, state, entity, side), IEnergyStorage::of);
    }

    // What goes in or out changes the stack that is given here, not a copy of it.
    @Nullable
    public static IEnergyStorage energy(ItemStack stack) {
        return stack.isEmpty() ? null : as(stack.getCapability(Capabilities.Energy.ITEM, ItemAccess.forStack(stack)), IEnergyStorage::of);
    }

    @Nullable
    public static IFluidHandler fluids(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        return as(level.getCapability(Capabilities.Fluid.BLOCK, pos, state, entity, side), IFluidHandler::of);
    }

    public static boolean holdsFluid(ItemStack stack) {
        return !stack.isEmpty() && stack.getCapability(Capabilities.Fluid.ITEM, ItemAccess.forStack(stack)) != null;
    }

    @Nullable
    private static <N, O> O as(@Nullable N handler, Function<N, O> older) { return handler == null ? null : older.apply(handler); }
    *///?} else {
    @Nullable
    public static IItemHandler items(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
    }

    @Nullable
    public static IItemHandler items(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, entity, side);
    }

    @Nullable
    public static IEnergyStorage energy(Level level, BlockPos pos, @Nullable Direction side) {
        return level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side);
    }

    @Nullable
    public static IEnergyStorage energy(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        return level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, state, entity, side);
    }

    /** The power in an item. What goes in or out changes the stack that is given here. */
    @Nullable
    public static IEnergyStorage energy(ItemStack stack) { return stack.getCapability(Capabilities.EnergyStorage.ITEM); }

    @Nullable
    public static IFluidHandler fluids(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        return level.getCapability(Capabilities.FluidHandler.BLOCK, pos, state, entity, side);
    }

    public static boolean holdsFluid(ItemStack stack) { return stack.getCapability(Capabilities.FluidHandler.ITEM) != null; }
    //?}
}
