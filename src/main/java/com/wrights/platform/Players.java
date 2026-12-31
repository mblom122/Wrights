package com.wrights.platform;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class Players {
    private Players() {}

    public static ServerLevel level(ServerPlayer player) { return player.serverLevel(); }

    /** Shows a message above the hotbar, or in the chat. */
    public static void tell(Player player, Component message, boolean aboveHotbar) {
        player.displayClientMessage(message, aboveHotbar);
    }
}
