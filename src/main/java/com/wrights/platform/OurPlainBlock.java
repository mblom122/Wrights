package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
//? if >=26.1 {
/*import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
*///?}
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
//? if >=26.1 {
/*import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.redstone.Orientation;
*///?}

import org.jetbrains.annotations.Nullable;

/** As {@link OurBlock}, for a block that remembers nothing. */
public abstract class OurPlainBlock extends Block {
    protected OurPlainBlock(Properties properties) {
        super(properties);
    }

    /** How it looks after the block on that side has changed. */
    protected BlockState shaped(BlockState state, Direction side, BlockState neighbor, LevelReader level, BlockPos pos) {
        return state;
    }

    /** A block beside it has changed. Newer game versions do not say where: {@code beside} is null there. */
    protected void besideChanged(BlockState state, Level level, BlockPos pos, Block changed, @Nullable BlockPos beside) {
    }

    /** Another block has taken its place. Newer versions leave this out when the blocks beside it are not told either. */
    protected void gone(BlockState state, Level level, BlockPos pos) {
    }

    /** True when it never stops the light of the sky. */
    protected boolean letsSkylightDown() {
        return false;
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
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        if (!level.getBlockState(pos).is(this)) {
            gone(state, level, pos);
        }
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
            gone(state, level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
    //?}
}
