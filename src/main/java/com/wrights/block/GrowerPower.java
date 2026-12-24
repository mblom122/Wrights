package com.wrights.block;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;

import com.wrights.WrightsConfig;

/** The Forge Energy a Crystal Grower holds. Cables fill it from every side; only growing takes it out. */
public final class GrowerPower implements IEnergyStorage {
    private final BlockEntity block;
    private int stored;
    /** The game tick something last came in, and how much came in that tick. */
    private long tick = Long.MIN_VALUE;
    private int taken;
    private boolean unsaved;

    GrowerPower(BlockEntity block) {
        this.block = block;
    }

    /** Uses one tick's worth, or only looks whether it could. Less than a whole tick's worth is left alone. */
    boolean pay(boolean simulate) {
        int need = WrightsConfig.crystalGrowerFePerTick();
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
        if (!canReceive() || block.getLevel() == null) {
            return 0;
        }
        long now = block.getLevel().getGameTime();
        int before = now == tick ? taken : 0;
        int in = Math.max(0, Math.min(toReceive, Math.min(WrightsConfig.crystalGrowerMaxInput() - before, getMaxEnergyStored() - stored)));
        if (!simulate && in > 0) {
            tick = now;
            taken = before + in;
            set(stored + in);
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
    public int getMaxEnergyStored() {
        return WrightsConfig.crystalGrowerCapacity();
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    /** With the power need turned off there is nothing to fill it for. */
    @Override
    public boolean canReceive() {
        return WrightsConfig.crystalGrowerFePerTick() > 0;
    }
}
