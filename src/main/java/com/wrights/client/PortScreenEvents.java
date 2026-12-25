package com.wrights.client;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

import com.wrights.WrightsMod;

/** What is around the player while a port's screen is open: what the server says is written on the screen, as it is in the menu, and nothing shows through the personal port's. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class PortScreenEvents {
    private static final long READ = 3500L;

    private PortScreenEvents() {
    }

    /** The line over the hotbar is behind the screen. */
    @SubscribeEvent
    public static void onMessage(ClientChatReceivedEvent.System event) {
        if (event.isOverlay() && (Minecraft.getInstance().screen instanceof PortScreen<?> || Minecraft.getInstance().screen instanceof MenuFrame)) {
            WrightsClientState.showNotice(event.getMessage());
            WrightsClientState.noticeUntil = System.currentTimeMillis() + READ;
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Pre event) {
        event.setCanceled(event.isCanceled() || Minecraft.getInstance().screen instanceof PersonalHangarScreen);
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        event.setCanceled(event.isCanceled() || Minecraft.getInstance().screen instanceof PersonalHangarScreen);
    }
}
