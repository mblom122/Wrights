package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.wrights.WrightsConfig;
import com.wrights.energy.PortEnergy;

/** Raises a personal wrightport one tier. The port keeps its wrights, their parts, its charge and its modules. */
public class PortKitItem extends Item {
    private final int tier;

    public PortKitItem(Properties properties, int tier) {
        super(properties);
        this.tier = tier;
    }

    /** The tier a port has after this kit. It has to be one below that before. */
    public int tier() {
        return tier;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wrights.port_kit.use", PortTier.label(tier - 1), PortTier.label(tier)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(
                "item.wrights.port_kit.gives",
                WrightsConfig.personalBays(tier),
                PortEnergy.fe(WrightsConfig.personalEnergy(tier)),
                WrightsConfig.personalModules(tier)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wrights.port_kit.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
