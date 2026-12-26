package com.wrights.logistics;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import com.wrights.drone.PortWake;

/**
 * A double chest is one chest with two blocks. Its tag is kept on one of them, always the same one,
 * so both halves answer with the same tag.
 */
public final class ChestSpots {
    private ChestSpots() {
    }

    /** The half a tag is kept on: the one with the lower x, then z, then y. */
    public static BlockPos normal(BlockPos pos, @Nullable BlockPos partner) {
        if (partner == null) {
            return pos;
        }
        if (pos.getX() != partner.getX()) {
            return pos.getX() < partner.getX() ? pos : partner;
        }
        if (pos.getZ() != partner.getZ()) {
            return pos.getZ() < partner.getZ() ? pos : partner;
        }
        return pos.getY() <= partner.getY() ? pos : partner;
    }

    /** Where the other half sits, from the facing and the side this half is. Null for a single chest. */
    public static BlockPos partner(BlockPos pos, Direction facing, ChestType type) {
        return switch (type) {
            case SINGLE -> null;
            case LEFT -> pos.relative(facing.getClockWise());
            case RIGHT -> pos.relative(facing.getCounterClockWise());
        };
    }

    /** The other half of the chest at {@code pos}, or null. Only call this for a loaded position. */
    public static BlockPos partner(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock) || !state.hasProperty(ChestBlock.TYPE)
                || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return null;
        }
        BlockPos partner = partner(pos, state.getValue(ChestBlock.FACING), state.getValue(ChestBlock.TYPE));
        if (!level.isLoaded(partner)) {
            return partner;
        }
        BlockState other = level.getBlockState(partner);
        boolean joined = other.is(state.getBlock()) && other.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && other.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING);
        return joined ? partner.immutable() : null;
    }

    /** For the chest at {@code pos}, whose tag is kept at {@code normal}: the half that is not {@code normal}. */
    public static BlockPos partnerOf(ServerLevel level, BlockPos pos, BlockPos normal) {
        if (!normal.equals(pos)) {
            return pos.immutable();
        }
        return level.isLoaded(pos) ? partner(level, pos) : null;
    }

    /** The position a tag for this chest is kept under. */
    public static GlobalPos normal(ServerLevel level, BlockPos pos) {
        return GlobalPos.of(level.dimension(), normal(pos.immutable(), level.isLoaded(pos) ? partner(level, pos) : null));
    }

    /** True for a chest that cannot be opened right now, under a solid block or a cat. It still holds its items. */
    public static boolean blocked(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ChestBlock && ItemAccess.at(level, pos) == null;
    }

    /** True when the chest, and the other half of a double chest, can be read without loading a chunk. */
    public static boolean loaded(ServerLevel level, BlockPos pos) {
        // Not isLoaded: that is also true while a chunk is on its way, and to look in it then would stop the server until it is there.
        if (!PortWake.here(level, pos)) {
            return false;
        }
        BlockPos partner = partner(level, pos);
        return partner == null || PortWake.here(level, partner);
    }
}
