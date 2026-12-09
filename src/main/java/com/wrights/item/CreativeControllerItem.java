package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A controller for testing and for servers that hand one out. Carrying it makes wright work free,
 * and it does everything a module adds without the module. It has no recipe.
 */
public class CreativeControllerItem extends ControllerItem {
    public CreativeControllerItem(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean modular() {
        return false;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wrights.creative_controller.free").withStyle(ChatFormatting.LIGHT_PURPLE));
        tooltip.add(Component.translatable("item.wrights.creative_controller.modules").withStyle(ChatFormatting.LIGHT_PURPLE));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
