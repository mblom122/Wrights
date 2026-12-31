package com.wrights.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsConfig;
import com.wrights.platform.Players;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * Which Build tools this player can pick right now: allowed by the server and researched.
 * Place needs no research. The server checks again when a job is started.
 */
final class BuildModes {
    private BuildModes() {
    }

    static boolean shape() {
        return WrightsConfig.allowShape() && known(ResearchNode.SHAPE);
    }

    static boolean exchange() {
        return WrightsConfig.allowExchange() && known(ResearchNode.EXCHANGE);
    }

    static boolean mirror() {
        return WrightsConfig.allowMirror() && known(ResearchNode.MIRROR);
    }

    static boolean blueprints() {
        return known(ResearchNode.BLUEPRINTS);
    }

    static boolean known(ResearchNode node) {
        return Research.has(Minecraft.getInstance().player, node);
    }

    /** What the Shift list shows beside a tool that is not researched yet, or null when it is. */
    static String lockedKey(ResearchNode node) {
        return known(node) ? null : "hud.wrights.mine_ores_need_research";
    }

    /** True when it is not researched yet; the player is told what to research. */
    static boolean refuse(ResearchNode node) {
        if (known(node)) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            Players.tell(minecraft.player, needs(node), true);
        }
        return true;
    }

    static Component needs(ResearchNode node) {
        return Research.needs(node).copy().withStyle(ChatFormatting.RED);
    }
}
