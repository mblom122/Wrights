package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;

import com.wrights.item.ControllerItem;
import com.wrights.platform.Players;

/** The controller for what is chosen in a menu: a hand or any place on the hotbar will do. Clicks in the world need it in the hand. */
final class ControllerHand {
    private ControllerHand() {
    }

    /** Why a menu cannot give the player a tool now, or null. */
    @Nullable
    static Component lock() {
        return ready() ? null : Component.translatable("menu.wrights.controller_needed");
    }

    static boolean ready() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && ControllerItem.isReady(player);
    }

    /**
     * Puts the controller in the hand by choosing its place on the hotbar, as the number keys do. No item is moved.
     * Called before a tool is set, so that the server knows of it first. False, and says why, when there is none to take.
     */
    static boolean take() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        if (ControllerItem.isHeld(player)) {
            return true;
        }
        int slot = ControllerItem.hotbarSlot(player);
        if (slot < 0) {
            Players.tell(player, Component.translatable("menu.wrights.controller_needed"), true);
            return false;
        }
        Players.select(player.getInventory(), slot);
        player.connection.send(new ServerboundSetCarriedItemPacket(slot));
        return true;
    }
}
