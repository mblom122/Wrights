package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Something wright parts are made of: a plating, Lift Coil, Swarm Thread or Resonance Crystal. */
public class PartMaterialItem extends Item {
    public PartMaterialItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".use").withStyle(ChatFormatting.GRAY));
        com.wrights.recipe.AssemblerRecipe.hint(this, context.level(), tooltip);
    }
}
