package com.wrights.platform.client;

import com.wrights.WrightsMod;
import com.wrights.platform.Recipes;

import net.minecraft.world.item.crafting.RecipeMap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesReceivedEvent;

/** Keeps the recipes the server has sent. The game itself throws them away. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class ClientRecipes {
    private ClientRecipes() {
    }

    @SubscribeEvent
    public static void onReceived(RecipesReceivedEvent event) {
        Recipes.received(event.getRecipeMap());
    }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        Recipes.received(RecipeMap.EMPTY);
    }
}
