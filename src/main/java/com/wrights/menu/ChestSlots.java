package com.wrights.menu;

import java.util.function.IntPredicate;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.wrights.logistics.ChestSpace;
import com.wrights.logistics.StackUpgrades;
import com.wrights.platform.Rollback;

/**
 * The slots of one of the mod's own chests, as its menu sees them. A slot can hold more than one stack of its item
 * when the chest has a Stack Upgrade, so the stack lying in a slot can have a larger count than the game lets a
 * stack have anywhere else: such a stack cannot be saved, dropped or carried.
 * <p>
 * For that reason the chest itself is no container to the world. Only the menu and the chest's own code hold this,
 * and nothing ever leaves it as more than one ordinary stack: {@link #removeItem} and {@link #removeItemNoUpdate}
 * hand out at most that.
 */
public final class ChestSlots implements Container {
    private final NonNullList<ItemStack> items = NonNullList.withSize(ChestSpace.SLOTS, ItemStack.EMPTY);
    private final Rollback<java.util.List<ItemStack>> rollback = new Rollback<>(this::copies, this::putBack);
    private final IntSupplier stacks;
    private final IntPredicate open;
    private final Runnable changed;
    private final Predicate<Player> valid;

    /**
     * @param stacks  how many stacks a slot holds now
     * @param open    whether a slot takes anything in
     * @param changed told after every change
     * @param valid   whether a player may still have the menu open
     */
    public ChestSlots(IntSupplier stacks, IntPredicate open, Runnable changed, Predicate<Player> valid) {
        this.stacks = stacks;
        this.open = open;
        this.changed = changed;
        this.valid = valid;
    }

    private java.util.List<ItemStack> copies() {
        return items.stream().map(ItemStack::copy).toList();
    }

    private void putBack(java.util.List<ItemStack> before) {
        for (int slot = 0; slot < items.size(); slot++) {
            items.set(slot, before.get(slot));
        }
        setChanged();
    }

    /** How many stacks every slot holds: 1, or what the Stack Upgrade in the chest gives. */
    public int stacks() {
        return Math.max(1, stacks.getAsInt());
    }

    /** The most of this kind of item one slot holds. */
    public int limit(ItemStack stack) {
        return StackUpgrades.limit(stack.getMaxStackSize(), stacks());
    }

    /** Whether the slot takes anything in: false for a row that research has not opened. */
    public boolean open(int slot) {
        return slot >= 0 && slot < items.size() && open.test(slot);
    }

    /** Whether nothing in the chest is more than a slot would hold with that many stacks in a slot. */
    public boolean fits(int stacks) {
        for (ItemStack stack : items) {
            if (!stack.isEmpty() && stack.getCount() > StackUpgrades.limit(stack.getMaxStackSize(), stacks)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Puts as much of the stack as the slot has room for into it and returns how many went in. Nothing goes into a
     * slot that holds another kind of item. A locked slot is not asked about here: see {@link #open(int)}.
     */
    public int put(int slot, ItemStack stack, boolean really) {
        if (slot < 0 || slot >= items.size() || stack.isEmpty() || com.wrights.item.RoleChestItem.filled(stack)) {
            // A chest that carries its contents goes into no chest: one inside another would grow without end.
            return 0;
        }
        ItemStack held = items.get(slot);
        if (!held.isEmpty() && !ItemStack.isSameItemSameComponents(held, stack)) {
            return 0;
        }
        int move = Math.min(stack.getCount(), limit(stack) - held.getCount());
        if (move <= 0) {
            return 0;
        }
        if (really) {
            rollback.before();
            if (held.isEmpty()) {
                items.set(slot, stack.copyWithCount(move));
            } else {
                held.grow(move);
            }
            setChanged();
        }
        return move;
    }

    /** Adds to slots that hold the same kind first, then to empty ones, in open slots only. Returns how many went in. */
    public int add(ItemStack stack, int from, int to) {
        int left = stack.getCount();
        for (int slot = from; slot < to && left > 0; slot++) {
            if (!items.get(slot).isEmpty() && open(slot)) {
                left -= put(slot, stack.copyWithCount(left), true);
            }
        }
        for (int slot = from; slot < to && left > 0; slot++) {
            if (items.get(slot).isEmpty() && open(slot)) {
                left -= put(slot, stack.copyWithCount(left), true);
            }
        }
        return stack.getCount() - left;
    }

    /** Takes up to {@code count} out of a slot, and never more than one ordinary stack of its item. */
    public ItemStack take(int slot, int count, boolean really) {
        if (slot < 0 || slot >= items.size() || count <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack held = items.get(slot);
        if (held.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int move = Math.min(Math.min(count, held.getCount()), held.getMaxStackSize());
        ItemStack out = held.copyWithCount(move);
        if (really) {
            rollback.before();
            held.shrink(move);
            if (held.isEmpty()) {
                items.set(slot, ItemStack.EMPTY);
            }
            setChanged();
        }
        return out;
    }

    /** Lays what a saved chest held into the slots, without telling anyone: loading is no change. */
    public void load(ItemStack[] loaded) {
        for (int slot = 0; slot < items.size(); slot++) {
            items.set(slot, slot < loaded.length && loaded[slot] != null ? loaded[slot] : ItemStack.EMPTY);
        }
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** The stack lying in the slot, whose count can be more than a stack of that item. Read it; never hand it on. */
    @Override
    public ItemStack getItem(int slot) {
        return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        return take(slot, count, true);
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return take(slot, Integer.MAX_VALUE, true);
    }

    /** Lays this stack in the slot as it is. For the menu, which puts back a stack it took from here, and for loading. */
    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        setChanged();
    }

    @Override
    public int getMaxStackSize() {
        // The size of an ordinary full stack, not the 99 the game allows a container to say.
        return StackUpgrades.limit(net.minecraft.world.item.Item.DEFAULT_MAX_STACK_SIZE, stacks());
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        return limit(stack);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return open(slot) && !com.wrights.item.RoleChestItem.filled(stack);
    }

    @Override
    public void setChanged() {
        changed.run();
    }

    @Override
    public boolean stillValid(Player player) {
        return valid.test(player);
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }
}
