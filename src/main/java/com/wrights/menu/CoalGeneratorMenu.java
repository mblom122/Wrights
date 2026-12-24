package com.wrights.menu;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.item.PortItems;
import com.wrights.power.CoalBurn;
import com.wrights.power.CoalGeneratorBlockEntity;

/** The window of a Coal Generator: one slot for fuel. */
public class CoalGeneratorMenu extends AbstractContainerMenu {
    public static final int WIDTH = 178;
    public static final int HEIGHT = 175;
    public static final int FUEL_X = 9;
    public static final int FUEL_Y = 24;
    public static final int POWER_Y = 66;
    public static final int INV_X = 9;
    public static final int INV_Y = 91;
    public static final int HOTBAR_Y = 149;

    public static final int PLAYER_INV_START = 1;
    public static final int PLAYER_INV_END = PLAYER_INV_START + 27;
    public static final int HOTBAR_END = PLAYER_INV_END + 9;

    private final ContainerLevelAccess access;
    private final CoalGeneratorBlockEntity generator;
    private final ContainerData data;

    /** Client side: it is known only by what the server sends. */
    public CoalGeneratorMenu(int id, Inventory inventory) {
        this(id, inventory, new ItemStackHandler(1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return PortItems.isFuel(stack);
            }
        }, new SimpleContainerData(CoalGeneratorBlockEntity.DATA_COUNT), ContainerLevelAccess.NULL, null);
    }

    /** Server side. */
    public CoalGeneratorMenu(int id, Inventory inventory, CoalGeneratorBlockEntity generator) {
        this(id, inventory, generator.fuel(), generator.data(), ContainerLevelAccess.create(generator.getLevel(), generator.getBlockPos()), generator);
    }

    private CoalGeneratorMenu(int id, Inventory inventory, IItemHandler fuel, ContainerData data, ContainerLevelAccess access, CoalGeneratorBlockEntity generator) {
        super(ModMenus.COAL_GENERATOR.get(), id);
        this.access = access;
        this.generator = generator;
        this.data = data;
        addSlot(new SlotItemHandler(fuel, 0, FUEL_X, FUEL_Y));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + (row + 1) * 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
        addDataSlots(data);
    }

    /** The Forge Energy it holds. */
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
    public boolean stillValid(Player player) {
        return generator == null || stillValid(access, player, generator.getBlockState().getBlock());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !slots.get(index).hasItem()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        boolean moved;
        if (index < PLAYER_INV_START) {
            moved = moveItemStackTo(stack, PLAYER_INV_START, HOTBAR_END, true);
        } else if (PortItems.isFuel(stack)) {
            moved = moveItemStackTo(stack, 0, PLAYER_INV_START, false);
        } else if (index < PLAYER_INV_END) {
            moved = moveItemStackTo(stack, PLAYER_INV_END, HOTBAR_END, false);
        } else {
            moved = moveItemStackTo(stack, PLAYER_INV_START, PLAYER_INV_END, false);
        }
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (generator != null) {
            // A Shift-click can grow or shrink a stack in place, which its slot does not see.
            generator.setChanged();
        }
        slot.onTake(player, stack);
        return copy;
    }
}
