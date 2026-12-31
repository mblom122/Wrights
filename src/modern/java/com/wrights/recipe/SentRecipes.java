package com.wrights.recipe;

import com.wrights.WrightsMod;

import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;

/**
 * Asks the server to send the kinds of recipes that the screens and tooltips look in: what the assemblers make, whether a
 * crafting grid makes it too, and what a furnace can use.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class SentRecipes {
    private SentRecipes() {
    }

    @SubscribeEvent
    public static void onSync(OnDatapackSyncEvent event) {
        event.sendRecipes(ModRecipes.ASSEMBLER.get(), RecipeType.CRAFTING, RecipeType.SMELTING, RecipeType.BLASTING, RecipeType.SMOKING);
    }
}
