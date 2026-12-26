package com.wrights.block;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** The Forge Energy a machine holds. Cables fill it from every side; only the machine's own work takes it out. */
public abstract class MachinePower implements IEnergyStorage {
    private final BlockEntity block;
    private int stored;
    /** The game tick something last came in, and how much came in that tick. */
    private long tick = Long.MIN_VALUE;
    private int taken;
    private boolean unsaved;

    MachinePower(BlockEntity block) {
        this.block = block;
    }

    /** The most it can use in a tick. 0 when it never needs power on this server. */
    abstract int most();

    /** What it can take in each tick. */
    abstract int input();

    /** Uses that much, or only looks whether it could. When there is less, it is left alone. */
    boolean pay(int need, boolean simulate) {
        if (stored < need) {
            return false;
        }
        if (!simulate && need > 0) {
            set(stored - need);
        }
        return true;
    }

    public void set(int energy) {
        stored = Math.clamp(energy, 0, getMaxEnergyStored());
        unsaved = true;
    }

    /** Now and then, so a charge that changes every tick does not mark the chunk every tick. */
    void saveSoon() {
        if (unsaved && block.getLevel() != null && block.getLevel().getGameTime() % 20 == 0) {
            unsaved = false;
            block.getLevel().blockEntityChanged(block.getBlockPos());
        }
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        if (block.getLevel() == null || !canReceive()) {
            return 0;
        }
        long now = block.getLevel().getGameTime();
        int before = now == tick ? taken : 0;
        int in = Math.max(0, Math.min(toReceive, Math.min(input() - before, getMaxEnergyStored() - stored)));
        if (!simulate && in > 0) {
            tick = now;
            taken = before + in;
            // Never over what it can store: that was looked at above.
            stored += in;
            unsaved = true;
        }
        return in;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        return 0;
    }

    @Override
    public int getEnergyStored() {
        return stored;
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    /** With the power need turned off there is nothing to fill it for. */
    @Override
    public boolean canReceive() {
        return most() > 0;
    }
}
