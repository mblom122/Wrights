package com.wrights.util;

import java.util.function.IntSupplier;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Players;

public final class Messages {
    /** Only the server thread sends messages. */
    private static boolean quiet;

    private Messages() {
    }

    /** Does something without a word to anybody, because no player asked for it just now. */
    public static int quietly(IntSupplier work) {
        boolean before = quiet;
        quiet = true;
        try {
            return work.getAsInt();
        } finally {
            quiet = before;
        }
    }

    public static boolean quiet() {
        return quiet;
    }

    public static void actionBar(ServerPlayer player, String key, Object... args) {
        actionBar(player, Component.translatable(key, args));
    }

    /** Hangar tip color; 0 keeps the client's default tip color. */
    public static void actionBar(ServerPlayer player, int color, String key, Object... args) {
        actionBar(player, color, Component.translatable(key, args));
    }

    public static void actionBar(ServerPlayer player, Component text) {
        actionBar(player, 0, text);
    }

    public static void actionBar(ServerPlayer player, int color, Component text) {
        if (quiet || player == null || text == null) {
            return;
        }
        Players.tell(player, text, true);
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.Notice(text, false, color));
    }

    /** Short white mid-screen tip for no-op / nothing-to-do feedback — not a job toast. */
    public static void centerTip(ServerPlayer player, String key, Object... args) {
        centerTip(player, Component.translatable(key, args));
    }

    public static void centerTip(ServerPlayer player, Component text) {
        if (quiet || player == null || text == null) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.Notice(text, true));
    }
}
