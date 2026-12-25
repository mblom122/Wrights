package com.wrights.item;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import com.wrights.util.EarlierMode;

/**
 * Whether wright work costs this player anything. It is free in creative mode, and for anyone
 * carrying a Creative Controller: no Forge Energy is spent and no blocks are taken. A spectator's
 * jobs go on as in the game mode they came from.
 */
public final class FreeWork {
    private FreeWork() {
    }

    public static boolean of(Player player) {
        if (player == null) {
            return false;
        }
        return EarlierMode.creative(player) || carriesCreativeController(player);
    }

    /**
     * Anywhere in the inventory counts, not only the hands. A job keeps running after the
     * controller is put away, and it should not start charging halfway through.
     */
    public static boolean carriesCreativeController(Player player) {
        if (player == null) {
            return false;
        }
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).getItem() instanceof CreativeControllerItem) {
                return true;
            }
        }
        return false;
    }
}
