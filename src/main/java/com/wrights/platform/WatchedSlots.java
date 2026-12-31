package com.wrights.platform;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

/** Slots that say when they change. They are saved as the game itself saves such slots, in every version. */
public class WatchedSlots extends SimpleContainer {
    private Runnable changed = () -> { };

    public WatchedSlots(int slots) {
        super(slots);
    }

    public void whenChanged(Runnable changed) {
        this.changed = changed;
    }

    @Override
    public void setChanged() {
        super.setChanged();
        changed.run();
    }

    /** What lies in them, without where. */
    public ListTag save(HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (ItemStack stack : getItems()) {
            if (!stack.isEmpty()) {
                list.add(Stacks.save(stack, registries));
            }
        }
        return list;
    }

    public void load(ListTag list, HolderLookup.Provider registries) {
        clearContent();
        for (Tag each : list) {
            if (each instanceof CompoundTag saved) {
                Stacks.parse(registries, saved).ifPresent(this::addItem);
            }
        }
    }
}
