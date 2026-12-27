package com.wrights.menu;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.item.PortItems;
import com.wrights.power.ChargeSlot;
import com.wrights.power.CoalBurn;
import com.wrights.power.CoalGeneratorBlockEntity;

/** The window of a Coal Generator: one slot for fuel and one to charge an item in. */
public class CoalGeneratorMenu extends GeneratorMenu {
    public static final int WIDTH = GeneratorMenu.WIDTH;
    public static final int HEIGHT = 181;
    public static final int FUEL_X = 9;
    public static final int FUEL_Y = 24;
    public static final int POWER_Y = 66;
    public static final int CHARGE_Y = 68;
    public static final int INV_Y = 97;

    public static final int PLAYER_INV_START = 2;

    private final ContainerData data;

    /** Client side: it is known only by what the server sends. */
    public CoalGeneratorMenu(int id, Inventory inventory) {
        this(id, inventory, new ItemStackHandler(1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return PortItems.isFuel(stack);
            }
        }, new ChargeSlot(() -> {
        }), new SimpleContainerData(CoalGeneratorBlockEntity.DATA_COUNT), null);
    }

    /** Server side. */
    public CoalGeneratorMenu(int id, Inventory inventory, CoalGeneratorBlockEntity generator) {
        this(id, inventory, generator.fuel(), generator.charging(), generator.data(), generator);
    }

    private CoalGeneratorMenu(int id, Inventory inventory, IItemHandler fuel, ChargeSlot charging, ContainerData data, @Nullable CoalGeneratorBlockEntity generator) {
        super(ModMenus.COAL_GENERATOR.get(), id, generator);
        this.data = data;
        addSlot(new SlotItemHandler(fuel, 0, FUEL_X, FUEL_Y));
        addSlot(new SlotItemHandler(charging, 0, RIGHT_X, CHARGE_Y));
        addInventory(inventory, INV_Y);
        addDataSlots(data);
    }

    @Override
    public int energy() {
        return (data.get(CoalGeneratorBlockEntity.DATA_ENERGY_HIGH) & 0xFFFF) << 15 | data.get(CoalGeneratorBlockEntity.DATA_ENERGY_LOW) & 0x7FFF;
    }

    /** How much of the burning fuel is left, 0 to 1. */
    public float burn() {
        return Math.clamp(data.get(CoalGeneratorBlockEntity.DATA_BURN), 0, 1000) / 1000.0F;
    }

    /** The owner's Hotter Burn research, 0 to 3. */
    public int level() {
        return CoalBurn.level(data.get(CoalGeneratorBlockEntity.DATA_LEVEL));
    }

    public CoalGeneratorBlockEntity.State state() {
        CoalGeneratorBlockEntity.State[] all = CoalGeneratorBlockEntity.State.values();
        return all[Math.clamp(data.get(CoalGeneratorBlockEntity.DATA_STATE), 0, all.length - 1)];
    }

    public Slot fuelSlot() {
        return slots.get(0);
    }

    @Override
    public Slot chargeSlot() {
        return slots.get(1);
    }

    @Override
    protected Slot slotFor(ItemStack stack) {
        return PortItems.isFuel(stack) ? fuelSlot() : null;
    }
}
