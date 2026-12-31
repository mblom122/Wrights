package com.wrights.client;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.item.ModItems;
import com.wrights.menu.CoalGeneratorMenu;
import com.wrights.menu.CrystalGeneratorMenu;
import com.wrights.platform.client.Draw;
import com.wrights.power.CrystalFuel;
import com.wrights.power.CrystalGeneratorBlockEntity;
import com.wrights.power.CrystalLevels;
import com.wrights.power.CrystalText;
import com.wrights.power.StatusRoom;

/** The window of a Crystal Generator. */
public class CrystalGeneratorScreen extends GeneratorScreen<CrystalGeneratorMenu> {
    private static final int FIRE = 0xFFC79BFF;

    public CrystalGeneratorScreen(CrystalGeneratorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, CoalGeneratorMenu.HEIGHT);
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.crystal_generator_" + key, values);
    }

    /** The slot of the core calls for one while that is all that is missing. */
    @Override
    int edge(Slot slot) {
        return slot == menu.coreSlot() && menu.coreMissing() ? WARNING : super.edge(slot);
    }

    @Override
    Component emptyTip(Slot slot) {
        return slot == menu.fuelSlot() ? text("tip_fuel") : slot == menu.coreSlot() ? text("tip_core") : super.emptyTip(slot);
    }

    @Override
    void machine(HoloDraw draw) {
        hint(draw, menu.fuelSlot(), new ItemStack(Items.AMETHYST_SHARD));
        hint(draw, menu.coreSlot(), new ItemStack(ModItems.OVERDRIVE_CORE.get()));
        fire(draw);
        power(draw);
    }

    /** The fuel the numbers are about: the one that burns, else the one in the slot, else amethyst. */
    private CrystalFuel.Kind fuel() {
        CrystalFuel.Kind burning = menu.burning();
        if (burning != null) {
            return burning;
        }
        CrystalFuel.Kind next = CrystalFuel.kind(menu.fuelSlot().getItem());
        return next != null ? next : CrystalFuel.Kind.SHARD;
    }

    /** The fuel that burns now, what it makes, how long it has left and what the generator waits for. */
    private void fire(HoloDraw draw) {
        CrystalGeneratorBlockEntity.State state = menu.state();
        boolean burning = state == CrystalGeneratorBlockEntity.State.BURNING;
        float from = leftPos + CoalGeneratorMenu.FUEL_X + 24;
        float room = menu.coreSlot().x - 6 - (from - leftPos);
        float y = topPos + CoalGeneratorMenu.FUEL_Y;
        CrystalFuel.Kind fuel = fuel();
        Component makes = text("makes", number(CrystalLevels.perTick(fuel, menu.level())));
        draw.text(makes, from, y, room, 1F, burning ? HoloStyle.TEXT : HoloStyle.MUTED);
        draw.bar(from, y + 10, room, 6, 10, menu.burn(), burning ? FIRE : WARNING);
        Draw.flush(draw.graphics);
        float lineY = y + StatusRoom.FIRST_LINE;
        Component says = switch (state) {
            case BURNING -> text("burning", Component.translatable(fuel.nameKey()), CrystalText.time(menu.seconds()));
            case FULL -> text("full");
            case OFF -> text("off");
            case NO_FUEL -> text("no_fuel");
        };
        status(draw, says, lineY, burning ? HoloStyle.LIGHT_CYAN : WARNING);
    }

    /** What it holds until something takes it, and under it its level: or that Resonance Overdrive III waits for an Overdrive Core. */
    private void power(HoloDraw draw) {
        float y = topPos + CoalGeneratorMenu.POWER_Y;
        int capacity = CrystalLevels.capacity(menu.level());
        int stored = Math.min(capacity, menu.energy());
        boolean missing = menu.coreMissing();
        stored(draw, text("stored", CrystalText.compact(stored), CrystalText.compact(capacity)), stored, capacity, y);
        draw.text(text(missing ? "core_missing" : "level_" + menu.level()), leftPos + 9, y + StatusRoom.UNDER_BAR, StatusRoom.BESIDE_SLOT, StatusRoom.SCALE,
                missing ? WARNING : HoloStyle.MUTED);
    }
}
