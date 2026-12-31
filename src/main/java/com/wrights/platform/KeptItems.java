package com.wrights.platform;

//? if >=26.1 {
/*import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
*///?}
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

/** The item slots of a block. Pipes may call off what they did to it, and it is saved alike in every game version. */
public class KeptItems extends ItemStackHandler {
    private final Rollback<List<ItemStack>> rollback = new Rollback<>(this::copies, this::putBack);

    public KeptItems() { }

    public KeptItems(int slots) {
        super(slots);
    }

    @Override
    public void setStackInSlot(int slot, ItemStack stack) {
        rollback.before();
        super.setStackInSlot(slot, stack);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (!simulate) {
            rollback.before();
        }
        return super.insertItem(slot, stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (!simulate) {
            rollback.before();
        }
        return super.extractItem(slot, amount, simulate);
    }

    private List<ItemStack> copies() {
        List<ItemStack> all = new ArrayList<>(stacks.size());
        stacks.forEach(stack -> all.add(stack.copy()));
        return all;
    }

    private void putBack(List<ItemStack> before) {
        for (int slot = 0; slot < stacks.size() && slot < before.size(); slot++) {
            if (!ItemStack.matches(stacks.get(slot), before.get(slot))) {
                stacks.set(slot, before.get(slot));
                onContentsChanged(slot);
            }
        }
    }

    //? if >=26.1 {
    /*public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        ListTag items = new ListTag();
        for (int slot = 0; slot < stacks.size(); slot++) {
            if (!stacks.get(slot).isEmpty()) {
                CompoundTag item = new CompoundTag();
                item.putInt("Slot", slot);
                items.add(Stacks.save(stacks.get(slot), registries, item));
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.put("Items", items);
        tag.putInt("Size", stacks.size());
        return tag;
    }

    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        setSize(Nbt.contains(tag, "Size", Tag.TAG_INT) ? Nbt.getInt(tag, "Size") : stacks.size());
        for (Tag each : Nbt.getList(tag, "Items", Tag.TAG_COMPOUND)) {
            CompoundTag item = (CompoundTag) each;
            int slot = Nbt.getInt(item, "Slot");
            if (slot >= 0 && slot < stacks.size()) {
                Stacks.parse(registries, item).ifPresent(stack -> stacks.set(slot, stack));
            }
        }
        onLoad();
    }
    *///?}
}
