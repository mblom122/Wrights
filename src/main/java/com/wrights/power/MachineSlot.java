package com.wrights.power;

import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import java.util.function.Predicate;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/** A place for one single item in a machine, such as a part or an item that is charged. Only players reach it, no hopper or pipe. */
public class MachineSlot extends ItemStackHandler {
    private final Predicate<ItemStack> takes;
    private final Runnable changed;

    public MachineSlot(Predicate<ItemStack> takes, Runnable changed) {
        super(1);
        this.takes = takes;
        this.changed = changed;
    }

    public ItemStack item() {
        return getStackInSlot(0);
    }

    @Override
    public int getSlotLimit(int slot) {
        return 1;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return takes.test(stack);
    }

    @Override
    protected void onContentsChanged(int slot) {
        changed.run();
    }

    /** For loading: nobody is told that it changed. */
    void put(ItemStack stack) {
        stacks.set(0, stack);
    }

    void save(CompoundTag tag, String key, HolderLookup.Provider registries) {
        if (!item().isEmpty()) {
            tag.put(key, Stacks.save(item(), registries));
        }
    }

    /** Empty when nothing was saved, as in a world from before there was such a slot. */
    void load(CompoundTag tag, String key, HolderLookup.Provider registries) {
        put(Stacks.parseOptional(registries, Nbt.getCompound(tag, key)));
    }
}
