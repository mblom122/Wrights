package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
//? if >=26.1 {
/*import net.minecraft.util.RandomSource;
*///?}
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
//? if <26.1 {
import net.minecraft.world.phys.HitResult;
//?}
//? if >=26.1 {
/*import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.redstone.Orientation;
*///?}

import org.jetbrains.annotations.Nullable;

/** A block that remembers something. What the game asks of a block has changed between versions; these methods have not. */
public abstract class OurBlock extends BaseEntityBlock {
    /** Drawn by code. Its model has only the texture of its splinters. */
    //? if >=26.1 {
    /*protected static final RenderShape DRAWN = RenderShape.MODEL;
    *///?} else {
    protected static final RenderShape DRAWN = RenderShape.ENTITYBLOCK_ANIMATED;
    //?}

    protected OurBlock(Properties properties) {
        super(properties);
    }

    /** How it looks after the block on that side has changed. */
    protected BlockState shaped(BlockState state, Direction side, BlockState neighbor, LevelReader level, BlockPos pos) {
        return state;
    }

    /** A block beside it has changed. Newer game versions do not say where: {@code beside} is null there. */
    protected void besideChanged(BlockState state, Level level, BlockPos pos, Block changed, @Nullable BlockPos beside) {
    }

    /** Another block has taken its place, whichever way that was done. What it holds has to come out here, and lists that name it
     * have to forget it. {@code entity} is still there, and is null for a half that has none. Newer versions do not ask that half. */
    protected void gone(BlockState state, Level level, BlockPos pos, @Nullable BlockEntity entity) {
    }

    /** True when it never stops the light of the sky. */
    protected boolean letsSkylightDown() {
        return false;
    }

    /** What a comparator reads, 0 to 15. */
    protected int signal(BlockState state, Level level, BlockPos pos) {
        return 0;
    }

    /** The item a player gets who picks the block. Null for its plain item. */
    @Nullable
    protected ItemStack picked(BlockState state, LevelReader level, BlockPos pos) {
        return null;
    }

    //? if >=26.1 {
    /*@Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos beside, BlockState neighbor, RandomSource random) {
        return shaped(state, side, neighbor, level, pos);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed, @Nullable Orientation orientation, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, changed, orientation, movedByPiston);
        besideChanged(state, level, pos, changed, null);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) { return letsSkylightDown() || super.propagatesSkylightDown(state); }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) { return signal(state, level, pos); }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean withData, Player player) {
        ItemStack picked = picked(state, level, pos);
        return picked != null ? picked : super.getCloneItemStack(level, pos, state, withData, player);
    }
    *///?} else {
    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos beside) {
        return shaped(state, side, neighbor, level, pos);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed, BlockPos beside, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, changed, beside, movedByPiston);
        besideChanged(state, level, pos, changed, beside);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return letsSkylightDown() || super.propagatesSkylightDown(state, level, pos); }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            gone(state, level, pos, level.getBlockEntity(pos));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) { return signal(state, level, pos); }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        ItemStack picked = picked(state, level, pos);
        return picked != null ? picked : super.getCloneItemStack(state, target, level, pos, player);
    }
    //?}
}
