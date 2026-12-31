package com.wrights.client;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.WrightsConfig;
import com.wrights.menu.CoalGeneratorMenu;
import com.wrights.platform.client.Draw;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.power.StatusRoom;

/** The window of a Coal Generator. */
public class CoalGeneratorScreen extends GeneratorScreen<CoalGeneratorMenu> {
    private static final int FIRE = 0xFFFF8A2B;

    public CoalGeneratorScreen(CoalGeneratorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, CoalGeneratorMenu.HEIGHT);
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.coal_generator_" + key, values);
    }

    @Override
    Component emptyTip(Slot slot) {
        return slot == menu.fuelSlot() ? text("tip_fuel") : super.emptyTip(slot);
    }

    @Override
    void machine(HoloDraw draw) {
        hint(draw, menu.fuelSlot(), new ItemStack(Items.COAL));
        fire(draw);
        power(draw);
    }

    /** The fuel that burns now, what it makes and what it waits for. */
    private void fire(HoloDraw draw) {
        CoalGeneratorBlockEntity.State state = menu.state();
        boolean burning = state == CoalGeneratorBlockEntity.State.BURNING;
        float from = leftPos + CoalGeneratorMenu.FUEL_X + 24;
        float room = imageWidth - 9 - (from - leftPos);
        float y = topPos + CoalGeneratorMenu.FUEL_Y;
        int level = menu.level();
        Component makes = text("makes", number(WrightsConfig.coalGeneratorPerTick(level)));
        draw.text(makes, from, y, room, 1F, burning ? HoloStyle.TEXT : HoloStyle.MUTED);
        draw.bar(from, y + 10, room, 6, 10, menu.burn(), burning ? FIRE : WARNING);
        Draw.flush(draw.graphics);
        float lineY = y + StatusRoom.FIRST_LINE;
        Component says = switch (state) {
            case BURNING -> text("burning", number(WrightsConfig.coalGeneratorPerCoal(level)));
            case FULL -> text("full");
            case OFF -> text("off");
            case NO_FUEL -> text("no_fuel");
        };
        status(draw, says, lineY, burning ? HoloStyle.LIGHT_CYAN : WARNING);
    }

    /** What it holds until something takes it, and under it the owner's research. */
    private void power(HoloDraw draw) {
        float y = topPos + CoalGeneratorMenu.POWER_Y;
        int capacity = WrightsConfig.coalGeneratorCapacity();
        int stored = Math.min(capacity, menu.energy());
        int level = menu.level();
        stored(draw, text("stored", number(stored), number(capacity)), stored, capacity, y);
        draw.text(level > 0 ? Component.translatable("research.wrights.hotter_burn_" + level) : text("level_none"), leftPos + 9, y + StatusRoom.UNDER_BAR,
                StatusRoom.BESIDE_SLOT, StatusRoom.SCALE, HoloStyle.MUTED);
    }
}
