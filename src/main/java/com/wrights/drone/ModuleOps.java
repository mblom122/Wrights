package com.wrights.drone;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import com.wrights.item.WrightModuleItem;
import com.wrights.research.Research;
import com.wrights.util.Messages;

/** A module into a wright that is at home, and out again. Each gives the same swarm back, and tells the player, when it cannot be done. */
final class ModuleOps {
    private static final int WARN = 0xFFFF5555;

    private ModuleOps() {
    }

    /**
     * Takes one item from there and puts it in the slot. What was in the slot goes to the player.
     *
     * @param from a slot of the player's inventory, or {@link WrightActions#CURSOR}
     */
    static Swarm put(ServerPlayer player, Swarm swarm, int bay, ModuleSlot slot, int from) {
        if (away(player, swarm, bay)) {
            return swarm;
        }
        Inventory inventory = player.getInventory();
        boolean cursor = from == WrightActions.CURSOR;
        if (!cursor && (from < 0 || from >= inventory.getContainerSize())) {
            return swarm;
        }
        ItemStack source = cursor ? player.containerMenu.getCarried() : inventory.getItem(from);
        if (!may(player, slot, source)) {
            return swarm;
        }
        WrightModules now = WrightModules.of(swarm.units().get(bay));
        ItemStack old = now.in(slot).copy();
        if (ItemStack.isSameItemSameComponents(old, source)) {
            return swarm;
        }
        // The last one of its stack leaves its own place free for the old module.
        boolean swap = source.getCount() == 1;
        if (!old.isEmpty() && !swap && !fits(inventory, old)) {
            return refuse(player, swarm, "message.wrights.inv_no_space");
        }
        ItemStack put = source.split(1);
        if (swap) {
            if (cursor) {
                player.containerMenu.setCarried(old);
            } else {
                inventory.setItem(from, old);
            }
        } else if (!old.isEmpty()) {
            inventory.add(old);
        }
        inventory.setChanged();
        return swarm.withModules(bay, now.with(slot, put));
    }

    /** Whether this may go in that slot. Tells the player when it may not. */
    private static boolean may(ServerPlayer player, ModuleSlot slot, ItemStack source) {
        if (!slot.accepts(source)) {
            Messages.actionBar(player, WARN, "message.wrights.module_wrong");
            return false;
        }
        if (source.getItem() instanceof WrightModuleItem module && Research.refuse(player, module.kind().research())) {
            return false;
        }
        if (!slot.open(player)) {
            Messages.actionBar(player, WARN, "message.wrights.module_off");
            return false;
        }
        return true;
    }

    /** Puts in one like {@code wanted} from a chest or the network. What was there goes to the player, or with no room to where the new one came from. */
    static Swarm fetch(ServerPlayer player, Swarm swarm, int bay, ModuleSlot slot, ItemStack wanted, ModuleStore.Source source) {
        if (away(player, swarm, bay) || !may(player, slot, wanted)) {
            return swarm;
        }
        WrightModules now = WrightModules.of(swarm.units().get(bay));
        ItemStack old = now.in(slot).copy();
        if (ItemStack.isSameItemSameComponents(old, wanted)) {
            return swarm;
        }
        ItemStack put = source.take(wanted);
        if (put.isEmpty()) {
            return refuse(player, swarm, "message.wrights.module_gone");
        }
        if (!old.isEmpty()) {
            if (fits(player.getInventory(), old)) {
                player.getInventory().add(old);
            } else if (!source.store(old)) {
                source.undo(put);
                return refuse(player, swarm, "message.wrights.inv_no_space");
            }
        }
        return swarm.withModules(bay, now.with(slot, put));
    }

    static Swarm take(ServerPlayer player, Swarm swarm, int bay, ModuleSlot slot) {
        if (away(player, swarm, bay)) {
            return swarm;
        }
        WrightModules now = WrightModules.of(swarm.units().get(bay));
        if (!now.has(slot)) {
            return swarm;
        }
        ItemStack old = now.in(slot).copy();
        if (!fits(player.getInventory(), old)) {
            return refuse(player, swarm, "message.wrights.inv_no_space");
        }
        player.getInventory().add(old);
        return swarm.withModules(bay, now.with(slot, ItemStack.EMPTY));
    }

    private static boolean away(ServerPlayer player, Swarm swarm, int bay) {
        if (!ManageLock.away(player, swarm.units().get(bay).id())) {
            return false;
        }
        refuse(player, swarm, "message.wrights.wright_away");
        return true;
    }

    /** Asked in creative mode too, where the game would let what finds no room vanish. */
    private static boolean fits(Inventory inventory, ItemStack one) {
        return inventory.getFreeSlot() >= 0 || inventory.getSlotWithRemainingSpace(one) >= 0;
    }

    private static Swarm refuse(ServerPlayer player, Swarm swarm, String key) {
        Messages.actionBar(player, WARN, key);
        return swarm;
    }
}
