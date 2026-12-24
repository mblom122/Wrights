package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.energy.PortEnergy;
import com.wrights.item.PortUpgrades;

/**
 * The two upgrade places of a port, Energy and Wright Bay Upgrades: how many fit, and the tooltip. Shared by the
 * Wright Hangar and the Personal Wrightport.
 */
final class UpgradeWells {
    private UpgradeWells() {
    }

    /** How many of a kind this player may fit in one port, creative and research off included. */
    static int limit(PortUpgrades.Kind kind) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? PortUpgrades.limit(mc.player, kind) : PortUpgrades.clientLimit(kind);
    }

    static int count(ItemStack stack, PortUpgrades.Kind kind) {
        return PortUpgrades.kindOf(stack) == kind ? stack.getCount() : 0;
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
