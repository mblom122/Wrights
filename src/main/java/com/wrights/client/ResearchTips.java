package com.wrights.client;

import net.minecraft.ChatFormatting;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import com.wrights.WrightsMod;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchNode;

/** A red line on every item the viewer has not researched yet, so a locked recipe explains itself. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class ResearchTips {
    private ResearchTips() {
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        if (event.getEntity() == null) {
            return;
        }
        ResearchNode node = ResearchCrafting.nodeFor(event.getItemStack());
        if (node != null && !Research.has(event.getEntity(), node)) {
            event.getToolTip().add(Research.needs(node).copy().withStyle(ChatFormatting.RED));
        }
    }
}
