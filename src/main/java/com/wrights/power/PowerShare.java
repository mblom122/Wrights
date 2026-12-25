package com.wrights.power;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * How a power source of Wrights gets rid of what it made. It evens out with the sources that touch it, and hands the rest in equal
 * shares to every other neighbour that takes Forge Energy: a Wrightport, a machine, a cable of Wrights or of another mod. Power only
 * ever moves from one store to another here, so none is made and none is lost.
 */
public final class PowerShare {
    private static final Direction[] SIDES = Direction.values();

    private PowerShare() {
    }

    /** One tick for the source at {@code pos}. */
    public static void tick(Level level, BlockPos pos, PowerBuffer buffer) {
        tick(level, buffer, pos);
    }

    /** One tick for a source that stands in more than one block: all that touches any of them gets its share. */
    public static void tick(Level level, PowerBuffer buffer, BlockPos... blocks) {
        if (buffer.getEnergyStored() <= 0) {
            return;
        }
        List<IEnergyStorage> takers = new ArrayList<>(SIDES.length * blocks.length);
        for (BlockPos pos : blocks) {
            gather(level, pos, buffer, takers, blocks);
        }
        give(buffer, takers);
    }

    private static void gather(Level level, BlockPos pos, PowerBuffer buffer, List<IEnergyStorage> takers, BlockPos[] own) {
        BlockState from = level.getBlockState(pos);
        for (Direction side : SIDES) {
            BlockPos at = pos.relative(side);
            if (!level.isLoaded(at) || java.util.Arrays.asList(own).contains(at) || !PowerFaces.meet(from, side, level.getBlockState(at))) {
                continue;
            }
            if (level.getBlockEntity(at) instanceof PowerSource other) {
                // The fuller one gives half the difference, so power runs down a row to where it is used.
                int more = buffer.getEnergyStored() - other.buffer().getEnergyStored();
                if (more > 1) {
                    buffer.take(other.buffer().add(more / 2));
                }
                continue;
            }
            IEnergyStorage taker = level.getCapability(Capabilities.EnergyStorage.BLOCK, at, side.getOpposite());
            if (taker != null && taker.canReceive()) {
                takers.add(taker);
            }
        }
    }

    /** Equal shares first, then what one would not take to those that take more. */
    private static void give(PowerBuffer buffer, List<IEnergyStorage> takers) {
        for (int i = 0; i < takers.size() && buffer.getEnergyStored() > 0; i++) {
            int left = takers.size() - i;
            // Rounded up, and never past what an int holds.
            int share = (buffer.getEnergyStored() - 1) / left + 1;
            buffer.take(takers.get(i).receiveEnergy(share, false));
        }
        for (int i = 0; i < takers.size() - 1 && buffer.getEnergyStored() > 0; i++) {
            buffer.take(takers.get(i).receiveEnergy(buffer.getEnergyStored(), false));
        }
    }
}
