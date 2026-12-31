package com.wrights.platform;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
//? if >=26.1 {
/*import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.ArrayList;
import java.util.function.Consumer;
*///?} else {
import net.minecraft.world.level.Level;
//?}
import net.minecraft.world.level.block.Block;

import java.util.List;

/** As {@link OurItem}, for the item of a block. */
public class OurBlockItem extends BlockItem {
    public OurBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** Adds the lines under its name. */
    public void describe(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
    }

    /** Each tick that somebody carries it. Only on the server. */
    protected void carried(ItemStack stack, ServerLevel level, Entity carrier) {
    }

    //? if >=26.1 {
    /*@Override
    public final void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, out, flag);
        List<Component> lines = new ArrayList<>();
        describe(stack, context, lines, flag);
        lines.forEach(out);
    }

    @Override
    public final void inventoryTick(ItemStack stack, ServerLevel level, Entity carrier, EquipmentSlot slot) { carried(stack, level, carrier); }
    *///?} else {
    @Override
    public final void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        describe(stack, context, lines, flag);
    }

    @Override
    public final void inventoryTick(ItemStack stack, Level level, Entity carrier, int slot, boolean selected) {
        if (level instanceof ServerLevel server) {
            carried(stack, server, carrier);
        }
    }
    //?}
}
