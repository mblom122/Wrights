package com.wrights.power;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import com.wrights.WrightsConfig;

/**
 * The charging slot of a machine that makes power: an item in it is filled from what the machine holds, before the machine hands
 * the rest to its neighbours. It takes every item that can be given Forge Energy, of this mod and of others, and one at a time.
 */
public final class ChargeSlot extends MachineSlot {
    /** Under this name it is saved. {@link com.wrights.util.BlockEntityNbt} keeps it out of copies. */
    static final String KEY = "ChargeItem";

    public ChargeSlot(Runnable changed) {
        super(ChargeSlot::chargeable, changed);
    }

    /** Whether an item can be given Forge Energy. A full one counts too. */
    public static boolean chargeable(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        IEnergyStorage energy = (stack.getCount() == 1 ? stack : stack.copyWithCount(1)).getCapability(Capabilities.EnergyStorage.ITEM);
        return energy != null && energy.canReceive();
    }

    /** One tick: as much as the setting allows goes from the buffer into the item. Says how much that was. */
    public int charge(PowerBuffer from) {
        ItemStack stack = item();
        int offer = Math.min(WrightsConfig.generatorChargePerTick(), from.getEnergyStored());
        if (stack.isEmpty() || offer <= 0) {
            return 0;
        }
        IEnergyStorage energy = stack.getCapability(Capabilities.EnergyStorage.ITEM);
        if (energy == null || !energy.canReceive()) {
            return 0;
        }
        // What the buffer gives up it also saves, and the item stands in the same block.
        return from.take(energy.receiveEnergy(offer, false));
    }
}
