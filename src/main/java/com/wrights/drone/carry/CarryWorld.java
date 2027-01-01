package com.wrights.drone.carry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import com.wrights.blueprint.FallenItems;

/** Takes a block out of the world and puts it back, with its data moved once and nothing on the ground. */
final class CarryWorld {
    private CarryWorld() {
    }

    /** The block and its data are noted elsewhere already. */
    static void take(ServerLevel level, BlockPos pos) {
        FallenItems fallen = FallenItems.watch(level, pos);
        // First, so a container finds nothing to spill when its block goes.
        level.removeBlockEntity(pos);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        // Some blocks throw something anyway. A torch that stood on it drops in its own cell and stays.
        fallen.take(item -> item.blockPosition().equals(pos));
    }
}
