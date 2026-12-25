package com.wrights.power;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.block.CrystalGrowerBlock;
import com.wrights.block.WrightportBlock;

/**
 * The sides of the mod's own blocks where power can go in or out. Everything that moves power asks here: cables, Beam Links, blocks
 * that touch each other, and other mods through the block's socket.
 */
public final class PowerFaces {
    private PowerFaces() {
    }

    /**
     * Whether that side is open. Without a side the question is only whether the block has power at all, as Jade asks it.
     * <p>
     * The upper half of a Wrightport is the hatch and the air above it, so it is closed all round. The upper half of a Crystal
     * Generator is open air round the ring, but its lid has a seat for a Beam Link. A Crystal Grower has all its joints underneath.
     */
    public static boolean open(BlockState state, @Nullable Direction side) {
        if (side == null) {
            return true;
        }
        if (state.getBlock() instanceof WrightportBlock) {
            return !WrightportBlock.isUpper(state) && side != Direction.UP;
        }
        if (state.getBlock() instanceof CrystalGeneratorBlock) {
            return CrystalGeneratorBlock.isUpper(state) ? side == Direction.UP : side != Direction.UP;
        }
        return !(state.getBlock() instanceof CrystalGrowerBlock) || side == Direction.DOWN;
    }

    /** Whether power can go between two blocks that touch. {@code side}: from the first to the second. */
    public static boolean meet(BlockState first, Direction side, BlockState second) {
        return open(first, side) && open(second, side.getOpposite());
    }
}
