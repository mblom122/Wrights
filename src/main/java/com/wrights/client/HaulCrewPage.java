package com.wrights.client;

import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.CrewChoice;

/** Who carries, for one kind of carrying or for one route. The wrights that carry at all are chosen under Who does what. */
final class HaulCrewPage implements MenuPage {
    private static final Area PICKER = new Area(24, 50, 426, 170);

    private final Component of;
    private final Supplier<CrewChoice> now;
    private final Consumer<CrewChoice> set;
    private final Supplier<Component> lock;
    private final CrewPicker picker = new CrewPicker();

    /** @param of what they carry for @param lock why nothing can be changed now, or null */
    HaulCrewPage(Component of, Supplier<CrewChoice> now, Consumer<CrewChoice> set, Supplier<Component> lock) {
        this.of = of;
        this.now = now;
        this.set = set;
        this.lock = lock;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.logistics_who_title");
    }

    @Override
    public void parts(MenuParts parts) {
        parts.text(new Area(24, 37, 426, 9), Component.translatable("menu.wrights.logistics_who_for", of), 0.9F, HoloStyle.LIGHT_CYAN);
        picker.parts(parts, PICKER, now.get(), set, lock.get());
    }
}
