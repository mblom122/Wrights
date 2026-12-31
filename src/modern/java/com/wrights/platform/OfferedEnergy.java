package com.wrights.platform;

import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** Power of ours, as other blocks reach it. The store takes changes back by itself: see {@link Rollback}. */
@SuppressWarnings("removal")
record OfferedEnergy(IEnergyStorage ours) implements EnergyHandler {
    @Override
    public long getAmountAsLong() {
        return ours.getEnergyStored();
    }

    @Override
    public long getCapacityAsLong() {
        return ours.getMaxEnergyStored();
    }

    @Override
    public int insert(int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonNegative(amount);
        return amount > 0 && ours.canReceive() ? ours.receiveEnergy(amount, false) : 0;
    }

    @Override
    public int extract(int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonNegative(amount);
        return amount > 0 && ours.canExtract() ? ours.extractEnergy(amount, false) : 0;
    }
}
