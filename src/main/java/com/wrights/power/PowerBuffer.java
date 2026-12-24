package com.wrights.power;

import java.util.function.IntSupplier;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** The Forge Energy a power source holds until it is handed on. Cables and machines may take from it; only its own block fills it. */
public final class PowerBuffer implements IEnergyStorage {
    private final BlockEntity block;
    private final IntSupplier capacity;
    private int stored;
    private boolean unsaved;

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
            stored += in;
            unsaved = true;
        }
        return in;
    }

    /** Takes out what is there and says how much that was. */
    public int take(int energy) {
        int out = Math.clamp(energy, 0, stored);
        if (out > 0) {
            stored -= out;
            unsaved = true;
        }
        return out;
    }

    /** For loading. */
    public void set(int energy) {
        stored = Math.max(0, energy);
    }

    /** Now and then, so a charge that changes every tick does not mark the chunk every tick. */
    public void saveSoon() {
        if (unsaved && block.getLevel() != null && block.getLevel().getGameTime() % 20 == 0) {
            unsaved = false;
            block.getLevel().blockEntityChanged(block.getBlockPos());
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
