package com.wrights.client;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import com.wrights.menu.SolarPanelMenu;
import com.wrights.power.SolarPanelBlock;
import com.wrights.power.SolarPanelBlock.State;

/** The window of a Solar Panel. */
public class SolarPanelScreen extends GeneratorScreen<SolarPanelMenu> {
    public SolarPanelScreen(SolarPanelMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, SolarPanelMenu.HEIGHT);
    }

    @Override
    void machine(HoloDraw draw) {
        State state = menu.state();
        boolean works = state == State.SUN || state == State.RAIN;
        status(draw, SolarPanelBlock.text(state, menu.tier()), topPos + SolarPanelMenu.STATUS_Y, works ? HoloStyle.LIGHT_CYAN : WARNING);
        int capacity = menu.tier().capacity();
        int stored = Math.min(capacity, menu.energy());
        stored(draw, Component.translatable("screen.wrights.solar_panel_stored", number(stored), number(capacity)), stored, capacity, topPos + SolarPanelMenu.POWER_Y);
    }
}
