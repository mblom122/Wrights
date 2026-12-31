package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.IBlockCapabilityProvider;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
//? if >=26.1 {
/*import net.neoforged.neoforge.transfer.access.ItemAccess;
*///?}

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

/** What other blocks and items let in and out: things, power and fluids. Null where there is no way in. */
public final class Sockets {
    private Sockets() {}

    //? if >=26.1 {
    /*@Nullable
    public static IItemHandler items(Level level, BlockPos pos, @Nullable Direction side) {
        return Reached.items(level.getCapability(Capabilities.Item.BLOCK, pos, side), level.getBlockEntity(pos), side);
    }

    @Nullable
    public static IItemHandler items(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        return Reached.items(level.getCapability(Capabilities.Item.BLOCK, pos, state, entity, side), entity, side);
    }

    @Nullable
    public static IEnergyStorage energy(Level level, BlockPos pos, @Nullable Direction side) {
        return as(level.getCapability(Capabilities.Energy.BLOCK, pos, side), Reached::energy);
    }

    @Nullable
    public static IEnergyStorage energy(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        return as(level.getCapability(Capabilities.Energy.BLOCK, pos, state, entity, side), Reached::energy);
    }

    // What goes in or out changes the stack that is given here, not a copy of it.
    @Nullable
    public static IEnergyStorage energy(ItemStack stack) {
        return stack.isEmpty() ? null : as(stack.getCapability(Capabilities.Energy.ITEM, ItemAccess.forStack(stack)), Reached::energy);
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

    public static Supplier<IEnergyStorage> energyCache(ServerLevel level, BlockPos pos, @Nullable Direction side) {
        var cache = BlockCapabilityCache.create(Capabilities.Energy.BLOCK, level, pos, side);
        return () -> as(cache.getCapability(), Reached::energy);
    }

    public static Supplier<IItemHandler> itemsCache(ServerLevel level, BlockPos pos, @Nullable Direction side) {
        var cache = BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, pos, side);
        return () -> Reached.items(cache.getCapability(), level.getBlockEntity(pos), side);
    }

    public static <T extends BlockEntity> void offerItems(RegisterCapabilitiesEvent event, BlockEntityType<T> type, BiFunction<T, Direction, IItemHandler> ours) {
        event.registerBlockEntity(Capabilities.Item.BLOCK, type, (entity, side) -> as(ours.apply(entity, side), OfferedItems::new));
    }

    public static <T extends BlockEntity> void offerEnergy(RegisterCapabilitiesEvent event, BlockEntityType<T> type, BiFunction<T, Direction, IEnergyStorage> ours) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, type, (entity, side) -> as(ours.apply(entity, side), OfferedEnergy::new));
    }

    public static void offerItems(RegisterCapabilitiesEvent event, IBlockCapabilityProvider<IItemHandler, Direction> ours, Block... blocks) {
        event.registerBlock(Capabilities.Item.BLOCK, (level, pos, state, entity, side) -> as(ours.getCapability(level, pos, state, entity, side), OfferedItems::new), blocks);
    }

    public static void offerEnergy(RegisterCapabilitiesEvent event, IBlockCapabilityProvider<IEnergyStorage, Direction> ours, Block... blocks) {
        event.registerBlock(Capabilities.Energy.BLOCK, (level, pos, state, entity, side) -> as(ours.getCapability(level, pos, state, entity, side), OfferedEnergy::new), blocks);
    }

    public static void offerItemEnergy(RegisterCapabilitiesEvent event, Function<ItemStack, IEnergyStorage> ours, ItemLike... items) {
        event.registerItem(Capabilities.Energy.ITEM, (stack, access) -> new OfferedItemEnergy(access, ours), items);
    }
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

    /** As {@link #energy(Level, BlockPos, Direction)}, for one that is asked often: the game keeps the answer until the block changes. */
    public static Supplier<IEnergyStorage> energyCache(ServerLevel level, BlockPos pos, @Nullable Direction side) {
        return BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, level, pos, side)::getCapability;
    }

    public static Supplier<IItemHandler> itemsCache(ServerLevel level, BlockPos pos, @Nullable Direction side) {
        return BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level, pos, side)::getCapability;
    }

    /** Lets hoppers and pipes reach the slots of this kind of block. Each change to them has to go through a {@link Rollback}, also for power. */
    public static <T extends BlockEntity> void offerItems(RegisterCapabilitiesEvent event, BlockEntityType<T> type, BiFunction<T, Direction, IItemHandler> ours) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type, ours::apply);
    }

    public static <T extends BlockEntity> void offerEnergy(RegisterCapabilitiesEvent event, BlockEntityType<T> type, BiFunction<T, Direction, IEnergyStorage> ours) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type, ours::apply);
    }

    public static void offerItems(RegisterCapabilitiesEvent event, IBlockCapabilityProvider<IItemHandler, Direction> ours, Block... blocks) {
        event.registerBlock(Capabilities.ItemHandler.BLOCK, ours, blocks);
    }

    public static void offerEnergy(RegisterCapabilitiesEvent event, IBlockCapabilityProvider<IEnergyStorage, Direction> ours, Block... blocks) {
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, ours, blocks);
    }

    /** Lets other blocks charge these items and take their power. */
    public static void offerItemEnergy(RegisterCapabilitiesEvent event, Function<ItemStack, IEnergyStorage> ours, ItemLike... items) {
        event.registerItem(Capabilities.EnergyStorage.ITEM, (stack, context) -> ours.apply(stack), items);
    }
    //?}
}
