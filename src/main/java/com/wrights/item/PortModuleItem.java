package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.wrights.WrightsConfig;
import com.wrights.energy.PortEnergy;
import com.wrights.research.ResearchNode;

/** A generator module for a personal wrightport. It charges the port's own buffer while the port is carried. */
public class PortModuleItem extends Item {
    public enum Kind {
        /** Daylight under open sky. */
        SOLAR,
        /** Burns furnace fuel from the port's fuel slot. */
        FUEL,
        /** Every block the player moves. */
        KINETIC
    }

    private final Kind kind;

    public PortModuleItem(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    /** The research a player needs before this module can be fitted or does anything; null for the Fuel Generator, known from the start. */
    @org.jetbrains.annotations.Nullable
    public static ResearchNode research(Kind kind) {
        return switch (kind) {
            case SOLAR -> ResearchNode.SOLAR;
            case FUEL -> null;
            case KINETIC -> ResearchNode.KINETIC;
        };
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        switch (kind) {
            case SOLAR -> {
                tooltip.add(Component.translatable("item.wrights.solar_module.use").withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("item.wrights.port_module.per_tick", PortEnergy.fe(WrightsConfig.solarEnergy())).withStyle(ChatFormatting.GRAY));
            }
            case FUEL -> {
                tooltip.add(Component.translatable("item.wrights.fuel_module.use").withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("item.wrights.port_module.per_tick", PortEnergy.fe(WrightsConfig.fuelEnergy())).withStyle(ChatFormatting.GRAY));
            }
            case KINETIC -> {
                tooltip.add(Component.translatable("item.wrights.kinetic_module.use").withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("item.wrights.port_module.per_block", PortEnergy.fe(WrightsConfig.kineticEnergy())).withStyle(ChatFormatting.GRAY));
            }
        }
        tooltip.add(Component.translatable("item.wrights.port_module.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
