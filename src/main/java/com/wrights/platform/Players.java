package com.wrights.platform;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class Players {
    private Players() {}

    //? if >=26.1 {
    /*public static ServerLevel level(ServerPlayer player) { return player.level(); }

    public static void tell(Player player, Component message, boolean aboveHotbar) {
        if (aboveHotbar) {
            player.sendOverlayMessage(message);
        } else {
            player.sendSystemMessage(message);
        }
    }

    public static int slot(Inventory inventory) { return inventory.getSelectedSlot(); }
    public static void select(Inventory inventory, int slot) { inventory.setSelectedSlot(slot); }
    public static NonNullList<ItemStack> items(Inventory inventory) { return inventory.getNonEquipmentItems(); }
    public static String name(GameProfile profile) { return profile.name(); }
    public static UUID id(GameProfile profile) { return profile.id(); }

    public static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        player.teleportTo(level, x, y, z, java.util.Set.of(), yaw, pitch, true);
    }
    *///?} else {
    public static ServerLevel level(ServerPlayer player) { return player.serverLevel(); }

    /** Shows a message above the hotbar, or in the chat. */
    public static void tell(Player player, Component message, boolean aboveHotbar) {
        player.displayClientMessage(message, aboveHotbar);
    }

    /** The slot of the hotbar that is in the hand. */
    public static int slot(Inventory inventory) { return inventory.selected; }
    public static void select(Inventory inventory, int slot) { inventory.selected = slot; }
    /** The hotbar and the bag, without what is worn or in the other hand. */
    public static NonNullList<ItemStack> items(Inventory inventory) { return inventory.items; }
    public static String name(GameProfile profile) { return profile.getName(); }
    public static UUID id(GameProfile profile) { return profile.getId(); }

    public static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        player.teleportTo(level, x, y, z, yaw, pitch);
    }
    //?}
}
