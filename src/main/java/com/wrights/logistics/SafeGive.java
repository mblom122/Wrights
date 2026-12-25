package com.wrights.logistics;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsMod;

/**
 * The one way to hand a player items without losing any. The game's own {@code Inventory.add} throws away what
 * does not fit when the player is in Creative, so it is never asked: the room is counted slot by slot, only what
 * fits is moved, and what the bag holds is counted before and after.
 *
 * <p>The same in Survival, Creative and Adventure. Only the 36 slots of the bag and hotbar are used, never the
 * armour or the off hand, and nothing is ever dropped on the ground: what did not fit comes back to the caller,
 * who keeps it where it was.
 */
public final class SafeGive {
    private SafeGive() {
    }

    /**
     * Moves as much of {@code stack} into the player's bag as there is room for: first onto stacks of the same
     * item with the same components that are not full, then into empty slots, a stack to a slot.
     *
     * @param stack what to hand over, any count; it is used up, so give a copy to keep the original
     * @return what did not fit, with every component it had; empty when all of it went over
     */
    public static ItemStack give(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Inventory bag = player.getInventory();
        ItemStack like = stack.copyWithCount(1);
        ItemStack rest = stack.copy();
        stack.setCount(0);
        int asked = rest.getCount();
        long had = count(bag, like);
        int limit = Math.min(like.getMaxStackSize(), bag.getMaxStackSize());
        for (int slot = 0; slot < bag.items.size() && !rest.isEmpty() && limit > 1; slot++) {
            ItemStack there = bag.items.get(slot);
            if (!there.isEmpty() && there.getCount() < limit && ItemStack.isSameItemSameComponents(there, like)) {
                int moved = Math.min(rest.getCount(), limit - there.getCount());
                there.grow(moved);
                rest.shrink(moved);
            }
        }
        for (int slot = 0; slot < bag.items.size() && !rest.isEmpty(); slot++) {
            if (bag.items.get(slot).isEmpty()) {
                bag.items.set(slot, rest.split(Math.min(rest.getCount(), limit)));
            }
        }
        int moved = asked - rest.getCount();
        long has = count(bag, like);
        if (has - had != moved) {
            WrightsMod.LOGGER.error("Handing {} of {} to {}: the bag went from {} to {}", moved, like, player.getGameProfile().getName(), had, has);
        }
        if (moved > 0) {
            bag.setChanged();
            player.inventoryMenu.broadcastChanges();
        }
        return rest;
    }

    /** How many of this item, with these components, the player's bag has room for now. Changes nothing. */
    public static int room(ServerPlayer player, ItemStack like) {
        Inventory bag = player.getInventory();
        int limit = Math.min(like.getMaxStackSize(), bag.getMaxStackSize());
        long room = 0;
        for (ItemStack there : bag.items) {
            if (there.isEmpty()) {
                room += limit;
            } else if (limit > 1 && ItemStack.isSameItemSameComponents(there, like)) {
                room += Math.max(0, limit - there.getCount());
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, room);
    }

    private static long count(Inventory bag, ItemStack like) {
        long count = 0;
        for (ItemStack there : bag.items) {
            count += ItemStack.isSameItemSameComponents(there, like) ? there.getCount() : 0;
        }
        return count;
    }
}
