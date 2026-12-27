package com.wrights.menu;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import com.wrights.power.ChargeSlot;

/**
 * What the windows of all machines that make power share: the machine's own slots first, one of them for charging, then the
 * player's inventory, and where a Shift-click puts things.
 */
public abstract class GeneratorMenu extends AbstractContainerMenu {
    public static final int WIDTH = 178;
    public static final int INV_X = 9;
    /** From the first row of the inventory down to the hotbar. */
    public static final int HOTBAR_DOWN = 58;
    /** The slots on the right side: the one for charging, and in a Crystal Generator the one for the core. */
    public static final int RIGHT_X = 153;

    /** Null on the client, which knows the machine only by what the server sends. */
    @Nullable
    private final BlockEntity machine;
    private int invStart;

    protected GeneratorMenu(MenuType<?> type, int id, @Nullable BlockEntity machine) {
        super(type, id);
        this.machine = machine;
    }

    /** After the machine's own slots. */
    protected void addInventory(Inventory inventory, int y) {
        invStart = slots.size();
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + (row + 1) * 9, INV_X + col * 18, y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INV_X + col * 18, y + HOTBAR_DOWN));
        }
    }

    /** The slot an item is charged in. */
    public abstract Slot chargeSlot();

    /** The Forge Energy the machine holds. */
    public abstract int energy();

    /** The slot of the machine that takes this item, besides the charging slot. Null when none does. */
    @Nullable
    protected Slot slotFor(ItemStack stack) {
        return null;
    }

    /**
     * Where a Shift-click sends an item of the player: what can be charged goes to the charging slot and nowhere else, also when
     * it would burn, so that nobody burns a battery by mistake. Null for what the machine has no use for.
     */
    @Nullable
    public final Slot target(ItemStack stack) {
        return ChargeSlot.chargeable(stack) ? chargeSlot() : slotFor(stack);
    }

    /** Whether it is one of the machine's own slots. */
    public final boolean own(Slot slot) {
        return slot.index < invStart;
    }

    @Override
    public boolean stillValid(Player player) {
        return machine == null || stillValid(ContainerLevelAccess.create(machine.getLevel(), machine.getBlockPos()), player, machine.getBlockState().getBlock());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !slots.get(index).hasItem()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int hotbar = invStart + 27;
        int end = hotbar + 9;
        boolean moved;
        if (index < invStart) {
            moved = moveItemStackTo(stack, invStart, end, true);
        } else {
            Slot target = target(stack);
            if (target != null) {
                // It stays where it is when there is no room.
                moved = moveItemStackTo(stack, target.index, target.index + 1, false);
            } else if (index < hotbar) {
                moved = moveItemStackTo(stack, hotbar, end, false);
            } else {
                moved = moveItemStackTo(stack, invStart, hotbar, false);
            }
        }
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (machine != null) {
            // A Shift-click can grow or shrink a stack in place, which its slot does not see.
            machine.setChanged();
        }
        slot.onTake(player, stack);
        return copy;
    }
}
