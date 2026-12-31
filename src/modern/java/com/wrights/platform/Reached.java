package com.wrights.platform;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import org.jspecify.annotations.Nullable;

/**
 * Other blocks, as this mod reaches them. Our own come back as they are. For the rest, a call joins the transfer that is under
 * way, if any: a cable hands on what is pushed into it before the one who pushes has made up its mind.
 */
@SuppressWarnings("removal")
final class Reached {
    private Reached() {
    }

    static @Nullable IItemHandler items(@Nullable ResourceHandler<ItemResource> there) {
        return there == null ? null : there instanceof OfferedItems own ? own.ours() : new Items(there);
    }

    static @Nullable IEnergyStorage energy(@Nullable EnergyHandler there) {
        return there == null ? null : there instanceof OfferedEnergy own ? own.ours() : new Energy(there);
    }

    @SuppressWarnings("deprecation") // The interfaces that call this do not hand the transfer on.
    private static Transaction open() {
        TransactionContext now = Transaction.getLifecycle() == Transaction.Lifecycle.OPEN ? Transaction.getCurrentOpenedTransaction() : null;
        return Transaction.open(now);
    }

    private record Energy(EnergyHandler there) implements IEnergyStorage {
        @Override
        public int receiveEnergy(int most, boolean simulate) {
            if (most <= 0) {
                return 0;
            }
            try (Transaction transfer = open()) {
                int in = there.insert(most, transfer);
                if (!simulate) {
                    transfer.commit();
                }
                return in;
            }
        }

        @Override
        public int extractEnergy(int most, boolean simulate) {
            if (most <= 0) {
                return 0;
            }
            try (Transaction transfer = open()) {
                int out = there.extract(most, transfer);
                if (!simulate) {
                    transfer.commit();
                }
                return out;
            }
        }

        @Override
        public int getEnergyStored() {
            return there.getAmountAsInt();
        }

        @Override
        public int getMaxEnergyStored() {
            return there.getCapacityAsInt();
        }

        // A block does not say this any more. One with no room at all is not for power.
        @Override
        public boolean canExtract() {
            return there.getCapacityAsLong() > 0;
        }

        @Override
        public boolean canReceive() {
            return there.getCapacityAsLong() > 0;
        }
    }

    private record Items(ResourceHandler<ItemResource> there) implements IItemHandler {
        @Override
        public int getSlots() {
            return there.size();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return ItemUtil.getStack(there, slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
            try (Transaction transfer = open()) {
                int in = there.insert(slot, ItemResource.of(stack), stack.getCount(), transfer);
                if (!simulate) {
                    transfer.commit();
                }
                return stack.copyWithCount(stack.getCount() - in);
            }
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemResource what = there.getResource(slot);
            if (amount <= 0 || what.isEmpty()) {
                return ItemStack.EMPTY;
            }
            try (Transaction transfer = open()) {
                int out = there.extract(slot, what, Math.min(amount, what.getMaxStackSize()), transfer);
                if (!simulate) {
                    transfer.commit();
                }
                return what.toStack(out);
            }
        }

        @Override
        public int getSlotLimit(int slot) {
            return there.getCapacityAsInt(slot, ItemResource.EMPTY);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !stack.isEmpty() && there.isValid(slot, ItemResource.of(stack));
        }
    }
}
