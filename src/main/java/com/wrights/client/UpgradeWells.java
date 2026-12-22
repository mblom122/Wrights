package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.energy.PortEnergy;
import com.wrights.item.PortUpgrades;

/**
 * The two upgrade wells of a hangar screen, Energy and Wright Bay Upgrades: the faint sign in an
 * empty well, the "fitted / allowed" count under it and the tooltip. Shared by the Wright Hangar and
 * the Personal Wrightport.
 */
final class UpgradeWells {
    private UpgradeWells() {
    }

    static String icon(PortUpgrades.Kind kind) {
        return kind == PortUpgrades.Kind.ENERGY ? "battery" : "drone";
    }

    static int color(PortUpgrades.Kind kind) {
        return kind == PortUpgrades.Kind.ENERGY ? PixelUi.YELLOW : PixelUi.CYAN;
    }

    /** How many of a kind this player may fit in one port, creative and research off included. */
    static int limit(PortUpgrades.Kind kind) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? PortUpgrades.limit(mc.player, kind) : PortUpgrades.clientLimit(kind);
    }

    static int count(ItemStack stack, PortUpgrades.Kind kind) {
        return PortUpgrades.kindOf(stack) == kind ? stack.getCount() : 0;
    }

    /**
     * Draws the sign in an empty well and the count under it. {@code x, y} is the well's top-left,
     * {@code size} its width; the count goes {@code below} pixels under the well's top.
     */
    static void draw(GuiGraphics graphics, int x, int y, int size, int below, PortUpgrades.Kind kind, ItemStack stack) {
        int limit = limit(kind);
        int have = count(stack, kind);
        int cx = x + size / 2;
        if (stack.isEmpty()) {
            PixelUi.icon(graphics, limit > 0 ? icon(kind) : "lock", cx, y + size / 2, PixelUi.dim(PixelUi.TEXT_D, 55));
        }
        int textColor = limit == 0 ? PixelUi.TEXT_D : have >= limit ? PixelUi.GREEN : have > 0 ? color(kind) : PixelUi.TEXT;
        PixelUi.centered(graphics, cx, y + below, limit == 0 ? "--" : have + "/" + limit, textColor, 0);
    }

    static List<Component> tooltip(PortUpgrades.Kind kind, ItemStack stack) {
        int limit = limit(kind);
        int have = count(stack, kind);
        List<Component> lines = new ArrayList<>();
        if (kind == PortUpgrades.Kind.ENERGY) {
            lines.add(Component.translatable("screen.wrights.port_upgrade_energy").withStyle(ChatFormatting.YELLOW));
            int step = PortUpgrades.energy(1) - PortUpgrades.energy(0);
            lines.add(Component.translatable("screen.wrights.port_upgrade_energy_tip", PortEnergy.fe(step)).withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.translatable("screen.wrights.port_upgrade_bays").withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("screen.wrights.port_upgrade_bays_tip").withStyle(ChatFormatting.GRAY));
        }
        if (limit == 0) {
            lines.add(Component.translatable("screen.wrights.port_upgrade_locked",
                    Component.translatable(kind.node(1).nameKey())).withStyle(ChatFormatting.RED));
        } else {
            lines.add(Component.translatable("screen.wrights.port_upgrade_count", have, limit).withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }
}
