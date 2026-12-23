package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.wrights.research.Ages;

/** A Research Sample. A Research Lab works through them one at a time. It works for projects of its own age and every earlier one. */
public class ResearchSampleItem extends Item {
    private final int age;

    public ResearchSampleItem(Properties properties, int age) {
        super(properties);
        this.age = age;
    }

    public int age() {
        return age;
    }

    /** The age of these samples, or 0 for anything else. */
    public static int ageOf(ItemStack stack) {
        return stack.getItem() instanceof ResearchSampleItem sample ? sample.age : 0;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wrights.research_sample.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(age == Ages.FIRST ? "item.wrights.research_sample.age_first" : age == Ages.LAST
                ? "item.wrights.research_sample.age_all" : "item.wrights.research_sample.age", Component.translatable(Ages.nameKey(age)))
                .withStyle(style -> style.withColor(Ages.color(age) & 0xFFFFFF)));
    }
}
