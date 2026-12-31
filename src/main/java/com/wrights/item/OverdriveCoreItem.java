package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.wrights.platform.OurItem;

/**
 * The Overdrive Core: the part a Crystal Generator needs for Resonance Overdrive III. Made in the Advanced Assembler and fitted
 * with a right-click on the generator ({@code CrystalGeneratorBlock}); or put in
 * the core slot of its window, where it also comes out again.
 */
public class OverdriveCoreItem extends OurItem {
    public OverdriveCoreItem(Properties properties) {
        super(properties);
    }

    @Override
    public void describe(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(getDescriptionId() + ".needs").withStyle(ChatFormatting.GRAY));
        com.wrights.recipe.AssemblerRecipe.hint(this, context.level(), tooltip);
    }
}
