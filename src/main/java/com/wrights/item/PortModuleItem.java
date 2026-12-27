package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.wrights.WrightsConfig;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;
import com.wrights.research.ResearchNode;

/** A module for a wrightport. The generators charge the port's own buffer; the Fusion Core makes the work free. */
public class PortModuleItem extends Item {
    public enum Kind {
        /** Daylight under open sky. */
        SOLAR,
        /** Burns furnace fuel from the port's fuel slot. */
        FUEL,
        /** Every block the player moves. */
        KINETIC,
        /** The Fusion Core: makes no energy, but lets the port's wrights work for free. See {@link FusionCore}. */
        FUSION;

        /** Whether it only works in a port someone carries, so a placed port does not take it. */
        public boolean carriedOnly() {
            return this == KINETIC || this == FUSION;
        }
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
            case FUSION -> ResearchNode.FUSION_CORE;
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
            case FUSION -> {
                tooltip.add(Component.translatable("item.wrights.fusion_core_module.start", PortEnergy.fe(WrightsConfig.fusionCoreStart())).withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("item.wrights.fusion_core_module.use").withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("item.wrights.fusion_core_module.only").withStyle(ChatFormatting.GRAY));
                if (!WrightsConfig.fusionCore()) {
                    tooltip.add(FusionCore.line(FusionCore.State.OFF, 0));
                }
                tooltip.add(Component.translatable("item.wrights.fusion_core_module.hint").withStyle(ChatFormatting.DARK_GRAY));
                com.wrights.recipe.AssemblerRecipe.hint(this, context.level(), tooltip);
                return;
            }
        }
        tooltip.add(Component.translatable("item.wrights.port_module.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
