package com.wrights.platform;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Power in an item of ours. A changed copy takes the place of the item, so the place it lies in can take that back. */
@SuppressWarnings("removal")
record OfferedItemEnergy(ItemAccess access, Function<ItemStack, IEnergyStorage> power) implements EnergyHandler {
    private int look(ToIntFunction<IEnergyStorage> what) {
        return access.getAmount() == 0 ? 0 : what.applyAsInt(power.apply(access.getResource().toStack()));
    }

    @Override
    public long getAmountAsLong() {
        return (long) access.getAmount() * look(IEnergyStorage::getEnergyStored);
    }

    @Override
    public long getCapacityAsLong() {
        return (long) access.getAmount() * look(IEnergyStorage::getMaxEnergyStored);
    }

    @Override
    public int insert(int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonNegative(amount);
        return change(store -> store.receiveEnergy(amount, false), transaction);
    }

    @Override
    public int extract(int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonNegative(amount);
        return change(store -> store.extractEnergy(amount, false), transaction);
    }

    private int change(ToIntFunction<IEnergyStorage> what, TransactionContext transaction) {
        if (access.getAmount() == 0) {
            return 0;
        }
        ItemStack one = access.getResource().toStack();
        int moved = what.applyAsInt(power.apply(one));
        return moved > 0 && access.exchange(ItemResource.of(one), 1, transaction) == 1 ? moved : 0;
    }
}
