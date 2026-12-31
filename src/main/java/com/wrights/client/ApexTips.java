package com.wrights.client;

import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import com.wrights.WrightsMod;

/** Tooltips a Wrights page shows have its dark frame. Those of other screens, and those another mod draws over a Wrights page, keep their own. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class ApexTips {
    /** One of our pages is drawing itself now. */
    private static boolean drawing;

    private ApexTips() {
    }

    static boolean ours(Class<? extends Screen> screen) {
        return WrightsScaledScreen.class.isAssignableFrom(screen) || screen == MenuFrame.class || HoloContainerScreen.class.isAssignableFrom(screen)
                || PixelContainerScreen.class.isAssignableFrom(screen) && !RoleChestScreen.class.isAssignableFrom(screen);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void before(ScreenEvent.Render.Pre event) {
        drawing = ours(event.getScreen().getClass());
    }

    /** First of all: other mods draw over the page in the same event. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void after(ScreenEvent.Render.Post event) {
        drawing = false;
    }

    @SubscribeEvent
    //? if >=26.1 {
    /*public static void frame(RenderTooltipEvent.Texture event) {
        if (drawing) {
            // Two pictures in the same colours: tooltip/page_background and tooltip/page_frame.
            event.setTexture(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "page"));
        }
    }
    *///?} else {
    public static void frame(RenderTooltipEvent.Color event) {
        if (drawing) {
            event.setBackground(HoloStyle.TIP_FILL);
            event.setBorderStart(HoloStyle.CYAN);
            event.setBorderEnd(HoloStyle.TIP_EDGE_END);
        }
    }
    //?}
}
