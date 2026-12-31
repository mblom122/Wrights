package com.wrights.platform;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** Slots of ours, as other blocks reach them. The slots take changes back by themselves: see {@link Rollback}. */
@SuppressWarnings("removal")
record OfferedItems(IItemHandler ours) implements ResourceHandler<ItemResource> {
    @Override
    public int size() {
        return ours.getSlots();
    }

    @Override
    public ItemResource getResource(int index) {
        return ItemResource.of(ours.getStackInSlot(index));
    }

    @Override
    public long getAmountAsLong(int index) {
        return ours.getStackInSlot(index).getCount();
    }

    @Override
    public long getCapacityAsLong(int index, ItemResource resource) {
        int limit = ours.getSlotLimit(index);
        if (resource.isEmpty()) {
            return limit;
        }
        // Only a slot that says it holds more than any stack can does so.
        return !isValid(index, resource) ? 0 : limit > Item.ABSOLUTE_MAX_STACK_SIZE ? limit : Math.min(limit, resource.getMaxStackSize());
    }

    @Override
    public boolean isValid(int index, ItemResource resource) {
        return ours.isItemValid(index, resource.toStack());
    }

    @Override
    public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        return amount == 0 ? 0 : amount - ours.insertItem(index, resource.toStack(amount), false).getCount();
    }

    @Override
    public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        int out = 0;
        // Each time gives one ordinary stack at most.
        while (out < amount && resource.matches(ours.getStackInSlot(index))) {
            ItemStack got = ours.extractItem(index, amount - out, false);
            if (got.isEmpty()) {
                break;
            }
            out += got.getCount();
        }
        return out;
    }
}
