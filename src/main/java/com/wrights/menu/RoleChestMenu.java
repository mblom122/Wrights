package com.wrights.menu;

import com.wrights.block.RoleChestBlockEntity;
import com.wrights.logistics.ChestSpace;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * One of the mod's own chests, open: six rows of slots over the player's own. The rows research has not opened take
 * nothing in, here as everywhere else, and the screen is told how many slots are open so that it can show the rest
 * as locked.
 */
public class RoleChestMenu extends AbstractContainerMenu {
    /** Where the slots lie on the screen. The gap between the chest's rows and the player's is 4, not vanilla's 14. */
    public static final int CHEST_Y = 18;
    public static final int INVENTORY_Y = CHEST_Y + ChestSpace.ROWS * 18 + 4;
    public static final int HOTBAR_Y = INVENTORY_Y + 3 * 18 + 4;
    public static final int HEIGHT = HOTBAR_Y + 18 + 6;

    private final Container chest;
    private final DataSlot open;

    /** On the client: the server says what is in the slots and how many are open. */
    public RoleChestMenu(int id, Inventory inventory, FriendlyByteBuf buffer) {
        this(id, inventory, new SimpleContainer(ChestSpace.SLOTS), DataSlot.standalone());
        open.set(ChestSpace.slots(0));
    }

    public RoleChestMenu(int id, Inventory inventory, RoleChestBlockEntity chest) {
        this(id, inventory, chest, new DataSlot() {
            @Override
            public int get() {
                return chest.open();
            }

            @Override
            public void set(int value) {
            }
        });
    }

    private RoleChestMenu(int id, Inventory inventory, Container chest, DataSlot open) {
        super(ModMenus.ROLE_CHEST.get(), id);
        checkContainerSize(chest, ChestSpace.SLOTS);
        this.chest = chest;
        this.open = open;
        chest.startOpen(inventory.player);
        for (int slot = 0; slot < ChestSpace.SLOTS; slot++) {
            addSlot(new Slot(chest, slot, 8 + slot % ChestSpace.COLUMNS * 18, CHEST_Y + slot / ChestSpace.COLUMNS * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return RoleChestMenu.this.open(getContainerSlot());
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, HOTBAR_Y));
        }
        addDataSlot(open);
    }

    /** How many of the chest's slots can be used, counted from the first. */
    public int open() {
        return Math.clamp(open.get(), 0, ChestSpace.SLOTS);
    }

    /** Whether anything may be put into that slot of the chest. */
    public boolean open(int slot) {
        return slot >= 0 && slot < open();
    }

    @Override
    public boolean stillValid(Player player) {
        return chest.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (index < ChestSpace.SLOTS) {
            // Out of the chest, also out of a row that is locked now.
            if (!moveItemStackTo(stack, ChestSpace.SLOTS, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, open(), false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        chest.stopOpen(player);
    }
}
