package com.wrights.menu;

import com.wrights.WrightsMod;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.item.StackUpgradeItem;
import com.wrights.logistics.ChestSpace;
import com.wrights.research.Research;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * One of the mod's own chests, open: six rows of slots over the player's own, and beside them the slot for a Stack
 * Upgrade. The rows research has not opened take nothing in, here as everywhere else, and the screen is told how
 * many slots are open so that it can show the rest as locked.
 * <p>
 * With an upgrade in the chest a slot holds more than one stack. The game's own clicks would take such a slot's
 * whole content in hand, which nothing outside the chest can hold, so every click that takes from a slot takes at
 * most one ordinary stack: see {@link #clicked}.
 */
public class RoleChestMenu extends AbstractContainerMenu {
    /** Where the slots lie on the screen. The gap between the chest's rows and the player's is 4, not vanilla's 14. */
    public static final int CHEST_Y = 18;
    public static final int INVENTORY_Y = CHEST_Y + ChestSpace.ROWS * 18 + 4;
    public static final int HOTBAR_Y = INVENTORY_Y + 3 * 18 + 4;
    public static final int HEIGHT = HOTBAR_Y + 18 + 6;
    /** The upgrade slot, on a tab to the right of the chest's rows. */
    public static final int UPGRADE_X = 182;
    public static final int UPGRADE_Y = CHEST_Y;
    /** The number of the upgrade slot: after the chest's slots and the player's, which keep the numbers they had. */
    public static final int UPGRADE = ChestSpace.SLOTS + 36;

    private final ChestSlots chest;
    private final Container upgrades;
    private final DataSlot open;
    private final net.minecraft.world.inventory.ContainerData blocked;
    private final Player player;

    /** On the client: the server says what is in the slots and how many are open. */
    public RoleChestMenu(int id, Inventory inventory, FriendlyByteBuf buffer) {
        this(id, inventory, new SimpleContainer(1), DataSlot.standalone(), new net.minecraft.world.inventory.SimpleContainerData(BLOCKED_PARTS));
        open.set(ChestSpace.slots(0));
    }

    private RoleChestMenu(int id, Inventory inventory, Container upgrades, DataSlot open, net.minecraft.world.inventory.ContainerData blocked) {
        this(id, inventory, new ChestSlots(() -> StackUpgradeItem.stacks(upgrades.getItem(0)),
                slot -> slot < Math.clamp(open.get(), 0, ChestSpace.SLOTS) && !blocked(blocked, slot), () -> {
                }, player -> true), upgrades, open, blocked);
    }

    /** The slots that hold something the game cannot read go to the client as four numbers of 14 bits each. */
    private static final int BLOCKED_BITS = 14;
    private static final int BLOCKED_PARTS = 4;

    private static boolean blocked(net.minecraft.world.inventory.ContainerData blocked, int slot) {
        return slot >= 0 && slot < ChestSpace.SLOTS && (blocked.get(slot / BLOCKED_BITS) >> slot % BLOCKED_BITS & 1) != 0;
    }

    /** Whether this slot holds something the game cannot read: it is kept, and nothing goes in or comes out. */
    public boolean blocked(int slot) {
        return blocked(blocked, slot);
    }

    public RoleChestMenu(int id, Inventory inventory, RoleChestBlockEntity chest) {
        this(id, inventory, chest.inside(), chest.upgrades(), new DataSlot() {
            @Override
            public int get() {
                return chest.open();
            }

            @Override
            public void set(int value) {
            }
        }, new net.minecraft.world.inventory.ContainerData() {
            @Override
            public int get(int part) {
                return (int) (chest.unreadable() >>> part * BLOCKED_BITS & (1 << BLOCKED_BITS) - 1);
            }

            @Override
            public void set(int part, int value) {
            }

            @Override
            public int getCount() {
                return BLOCKED_PARTS;
            }
        });
    }

    private RoleChestMenu(int id, Inventory inventory, ChestSlots chest, Container upgrades, DataSlot open, net.minecraft.world.inventory.ContainerData blocked) {
        super(ModMenus.ROLE_CHEST.get(), id);
        this.chest = chest;
        this.upgrades = upgrades;
        this.open = open;
        this.blocked = blocked;
        this.player = inventory.player;
        for (int slot = 0; slot < ChestSpace.SLOTS; slot++) {
            addSlot(new Big(chest, slot, 8 + slot % ChestSpace.COLUMNS * 18, CHEST_Y + slot / ChestSpace.COLUMNS * 18));
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, HOTBAR_Y));
        }
        addSlot(new Slot(upgrades, 0, UPGRADE_X, UPGRADE_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return usable(stack);
            }

            @Override
            public boolean mayPickup(Player player) {
                return chest.fits(1);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        addDataSlot(open);
        addDataSlots(blocked);
    }

    /** A slot of the chest. It holds what the chest lets it hold, and gives at most one ordinary stack at a time. */
    private final class Big extends Slot {
        private Big(Container chest, int slot, int x, int y) {
            super(chest, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return RoleChestMenu.this.open(getContainerSlot()) && !blocked(getContainerSlot()) && !com.wrights.item.RoleChestItem.filled(stack);
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            // Never less than what lies here: the game takes the difference as room, and it must not be below zero.
            ItemStack held = getItem();
            return Math.max(chest.limit(stack), ItemStack.isSameItemSameComponents(held, stack) ? held.getCount() : 0);
        }

        @Override
        public java.util.Optional<ItemStack> tryRemove(int count, int decrement, Player player) {
            return super.tryRemove(Math.min(count, getItem().getMaxStackSize()), decrement, player);
        }
    }

    /** How many of the chest's slots can be used, counted from the first. */
    public int open() {
        return Math.clamp(open.get(), 0, ChestSpace.SLOTS);
    }

    /** Whether anything may be put into that slot of the chest. */
    public boolean open(int slot) {
        return slot >= 0 && slot < open();
    }

    /** How many stacks each slot of the chest holds. */
    public int stacks() {
        return chest.stacks();
    }

    /** The most of this kind of item one slot of the chest holds. */
    public int limit(ItemStack stack) {
        return chest.limit(stack);
    }

    /** Whether the upgrade can be taken out: nothing in the chest is more than a slot holds without one. */
    public boolean upgradeFree() {
        return chest.fits(1);
    }

    /** Whether this is a Stack Upgrade the player of this menu has researched. */
    private boolean usable(ItemStack stack) {
        return stack.getItem() instanceof StackUpgradeItem upgrade && Research.has(player, upgrade.node());
    }

    private boolean big(int index) {
        ItemStack held = slots.get(index).getItem();
        return held.getCount() > held.getMaxStackSize();
    }

    @Override
    public boolean stillValid(Player player) {
        return chest.stillValid(player);
    }

    /**
     * The game's clicks, with two things of the chest's own. The upgrade slot takes and gives one upgrade, and lets a
     * better one be laid over the one in it. A slot that holds more than an ordinary stack gives one such stack to a
     * click, half of one to a right click, and is never swapped with what is in hand or on the hotbar.
     */
    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (index == UPGRADE) {
            if (type == ClickType.PICKUP) {
                upgradeClick();
            } else if (type == ClickType.QUICK_MOVE) {
                quickMoveStack(player, index);
            } else if (type == ClickType.CLONE) {
                super.clicked(index, button, type, player);
            }
        } else if (index >= 0 && index < ChestSpace.SLOTS && big(index)) {
            bigClick(index, button, type, player);
        } else {
            super.clicked(index, button, type, player);
        }
        settle(player);
    }

    private void upgradeClick() {
        Slot slot = slots.get(UPGRADE);
        ItemStack carried = getCarried();
        ItemStack held = slot.getItem();
        if (carried.isEmpty()) {
            if (!held.isEmpty() && chest.fits(1)) {
                setCarried(held.copy());
                slot.setByPlayer(ItemStack.EMPTY);
            }
        } else if (usable(carried)) {
            if (held.isEmpty()) {
                slot.setByPlayer(carried.split(1));
            } else if (carried.getCount() == 1 && chest.fits(StackUpgradeItem.stacks(carried))) {
                // One upgrade for another, as long as the chest holds nothing the new one has no room for.
                slot.setByPlayer(carried);
                setCarried(held);
            }
        }
    }

    private void bigClick(int index, int button, ClickType type, Player player) {
        Slot slot = slots.get(index);
        ItemStack held = slot.getItem();
        int stack = held.getMaxStackSize();
        switch (type) {
            case PICKUP -> {
                ItemStack carried = getCarried();
                if (carried.isEmpty()) {
                    setCarried(slot.safeTake(button == 0 ? stack : (stack + 1) / 2, Integer.MAX_VALUE, player));
                } else if (ItemStack.isSameItemSameComponents(held, carried)) {
                    // More of the same into the slot, or out of a locked slot into the hand: both stay in bounds.
                    super.clicked(index, button, type, player);
                }
            }
            case THROW -> {
                if (getCarried().isEmpty()) {
                    player.drop(slot.safeTake(button == 0 ? 1 : stack, Integer.MAX_VALUE, player), true);
                }
            }
            case SWAP -> {
                if (button >= 0 && button < 9 || button == 40) {
                    Inventory inventory = player.getInventory();
                    ItemStack there = inventory.getItem(button);
                    if (there.isEmpty()) {
                        inventory.setItem(button, slot.safeTake(stack, Integer.MAX_VALUE, player));
                    } else if (open(index)) {
                        there.shrink(chest.put(index, there, true));
                        inventory.setItem(button, there.isEmpty() ? ItemStack.EMPTY : there);
                    }
                }
            }
            // These take or lay at most an ordinary stack as the game does them.
            case QUICK_MOVE, PICKUP_ALL, CLONE, QUICK_CRAFT -> super.clicked(index, button, type, player);
        }
    }

    /** Nothing in hand may be more than a stack. It never should be; if it is, the rest goes back into the chest. */
    private void settle(Player player) {
        ItemStack carried = getCarried();
        if (player.level().isClientSide() || carried.getCount() <= carried.getMaxStackSize()) {
            return;
        }
        WrightsMod.LOGGER.error("A click left {} in hand, more than a stack; the rest goes back into the chest", carried);
        ItemStack rest = carried.split(carried.getCount() - carried.getMaxStackSize());
        rest.shrink(chest.add(rest, 0, open()));
        while (!rest.isEmpty()) {
            player.drop(rest.split(rest.getMaxStackSize()), false);
        }
    }

    @Override
    public boolean canDragTo(Slot slot) {
        // The upgrade slot is never part of a drag. A hand moves a little during most clicks, and the game then
        // counts the click as a drag over the slot under it: that drag did nothing here, so most clicks did nothing.
        // Left out of drags, the same click is an ordinary one.
        if (slots.indexOf(slot) == UPGRADE) {
            return false;
        }
        // Dragging lays out counts of at most a stack. A slot that already holds that much is left alone.
        return !(slot instanceof Big) || slot.getItem().getCount() < slot.getItem().getMaxStackSize() || slot.getItem().isEmpty();
    }

    /**
     * Shift-click. Out of the chest: one ordinary stack for each call, and the game calls again while the slot
     * holds more and it fits. Into the chest: to slots with the same kind first, up to what they hold, then to
     * empty ones, in open rows only. An upgrade goes to the upgrade slot when that is empty.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack held = slot.getItem();
        if (index < ChestSpace.SLOTS || index == UPGRADE) {
            if (index == UPGRADE && !chest.fits(1)) {
                return ItemStack.EMPTY;
            }
            ItemStack part = held.copyWithCount(Math.min(held.getCount(), held.getMaxStackSize()));
            int offered = part.getCount();
            moveItemStackTo(part, ChestSpace.SLOTS, UPGRADE, true);
            int moved = offered - part.getCount();
            if (moved <= 0) {
                return ItemStack.EMPTY;
            }
            ItemStack out = held.copyWithCount(moved);
            slot.remove(moved);
            slot.setChanged();
            return out;
        }
        ItemStack before = held.copy();
        Slot upgrade = slots.get(UPGRADE);
        if (usable(held) && !upgrade.hasItem()) {
            upgrade.setByPlayer(held.split(1));
        } else {
            held.shrink(chest.add(held, 0, open()));
        }
        if (held.getCount() == before.getCount()) {
            return ItemStack.EMPTY;
        }
        if (held.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        // One call moves all that fits. An empty answer keeps the game from calling again for the rest.
        return ItemStack.EMPTY;
    }
}
