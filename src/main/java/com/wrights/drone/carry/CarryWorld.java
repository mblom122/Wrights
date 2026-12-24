package com.wrights.drone.carry;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Takes a block out of the world and puts it back, with its data moved once and nothing on the ground. */
final class CarryWorld {
    private CarryWorld() {
    }

    /** The block and its data are noted elsewhere already. */
    static void take(ServerLevel level, BlockPos pos) {
        AABB cell = new AABB(pos).inflate(0.5D);
        Set<ItemEntity> before = new HashSet<>(level.getEntitiesOfClass(ItemEntity.class, cell));
        // First, so a container finds nothing to spill when its block goes.
        level.removeBlockEntity(pos);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        // Some blocks throw something anyway. A torch that stood on it drops in its own cell and stays.
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, cell, item -> item.blockPosition().equals(pos))) {
            if (!before.contains(item)) {
                item.discard();
            }
        }
    }
}
