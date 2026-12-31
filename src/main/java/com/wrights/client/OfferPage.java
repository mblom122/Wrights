package com.wrights.client;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.client.Draw;

/** The first thing a new player sees in the menu: whether they want to learn how it works. */
final class OfferPage implements MenuPage {
    private final Runnable learn;
    /** The player has answered, or closed the menu, and is not asked again. */
    private final Runnable answered;

    OfferPage(Runnable learn, Runnable answered) {
        this.learn = learn;
        this.answered = answered;
    }

    @Override
    public boolean gone() {
        return true;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.offer_title");
    }

    @Override
    public Component backLabel() {
        return Component.translatable("menu.wrights.offer_later");
    }

    @Override
    public Action action() {
        return new Action(Component.translatable("menu.wrights.offer_start"), null, learn);
    }

    @Override
    public void closed() {
        answered.run();
    }

    @Override
    public void parts(MenuParts parts) {
        parts.add("wright", new Area(30, 50, 180, 160), (draw, at, hover) -> {
            draw.platform(120, 172, 70, false, false);
            Draw.flush(draw.graphics);
            AgePage.wright(draw.graphics, 1, 120, 134, 124, LightTexture.FULL_BRIGHT);
        });
        parts.wrapped(new Area(236, 74, 212, 40), Component.translatable("menu.wrights.offer_question"), 1.5F, HoloStyle.TEXT);
        parts.wrapped(new Area(236, 118, 212, 60), Component.translatable("menu.wrights.offer_text"), 1F, HoloStyle.LIGHT_CYAN);
    }
}
