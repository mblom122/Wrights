package com.wrights.power;

import com.wrights.platform.Chunks;
import com.wrights.platform.Rollback;
import java.util.function.IntSupplier;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** The Forge Energy a power source holds until it is handed on. Cables and machines may take from it; only its own block fills it. */
public final class PowerBuffer implements IEnergyStorage {
    private final BlockEntity block;
    private final IntSupplier capacity;
    private int stored;
    private final Rollback<Integer> rollback = new Rollback<>(() -> stored, before -> stored = before);

    public PowerBuffer(BlockEntity block, IntSupplier capacity) {
        this.block = block;
        this.capacity = capacity;
    }

    public int room() {
        return Math.max(0, getMaxEnergyStored() - stored);
    }

    /** Puts in what fits and says how much that was. */
    public int add(int energy) {
        int in = Math.clamp(energy, 0, room());
        if (in > 0) {
            rollback.before();
            stored += in;
            markChanged(block);
        }
        return in;
    }

    /** Takes out what is there and says how much that was. */
    public int take(int energy) {
        int out = Math.clamp(energy, 0, stored);
        if (out > 0) {
            rollback.before();
            stored -= out;
            markChanged(block);
        }
        return out;
    }

    /** For loading. */
    public void set(int energy) {
        stored = Math.max(0, energy);
    }

    /** A save can start between two transfers, even within one tick. Only flag an already loaded chunk. */
    public static void markChanged(BlockEntity block) {
        if (block.getLevel() instanceof ServerLevel level) {
            BeamNet.saveLater(level, Chunks.key(block.getBlockPos()));
        }
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        return 0;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        int out = Math.clamp(toExtract, 0, stored);
        return simulate ? out : take(out);
    }

    @Override
    public int getEnergyStored() {
        return stored;
    }

    @Override
    public int getMaxEnergyStored() {
        return Math.max(1, capacity.getAsInt());
    }

    @Override
    public boolean canExtract() {
        return true;
    }

    @Override
    public boolean canReceive() {
        return false;
    }
}
