package com.wrights.block;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;

import com.wrights.power.PowerFaces;

/**
 * Power for a lab from the Wrightports beside it, without a cable. It takes only from ports of its own owner, and only
 * what they hold above half, so the wrights there always keep the rest.
 */
public final class PortPower {
    /** What the ports beside it do. */
    public enum Ports {
        NONE, LOW, POWERING
    }

    /** Ticks it still counts as powered after the last charge: a port with small generators gives a little now and then. */
    private static final int LASTS = 40;
    private int left;
    /** Whether a port it may use stands beside it. */
    private boolean beside;

    /** What the ports beside it do now. */
    Ports ports() {
        return left > 0 ? Ports.POWERING : beside ? Ports.LOW : Ports.NONE;
    }

    /** One tick. True when {@link #ports} changed. */
    boolean tick(Level level, BlockPos pos, @Nullable UUID owner, MachinePower power) {
        Ports before = ports();
        beside = false;
        left = Math.max(0, left - 1);
        if (owner == null || !power.canReceive()) {
            left = 0;
            return before != ports();
        }
        for (Direction side : Direction.values()) {
            BlockPos at = pos.relative(side);
            if (!level.isLoaded(at)) {
                continue;
            }
            var state = level.getBlockState(at);
            if (!state.is(ModBlocks.WRIGHTPORT.get()) || !(level.getBlockEntity(WrightportBlock.base(state, at)) instanceof WrightportBlockEntity port)
                    || !owner.equals(port.owner()) || !PowerFaces.open(state, side.getOpposite())) {
                continue;
            }
            beside = true;
            int spare = port.energyStored() - port.energyCapacity() / 2;
            var socket = spare > 0 ? level.getCapability(Capabilities.EnergyStorage.BLOCK, at, side.getOpposite()) : null;
            if (socket != null) {
                left = LASTS;
                int room = power.receiveEnergy(spare, true);
                if (room > 0) {
                    power.receiveEnergy(socket.extractEnergy(room, false), false);
                }
            }
        }
        return before != ports();
    }
}
