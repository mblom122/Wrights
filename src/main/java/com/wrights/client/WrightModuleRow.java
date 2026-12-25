package com.wrights.client;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.WrightModules;

/** The places for modules on the picked wright, on both port screens. A click puts one in from the player's things, or takes it out. */
final class WrightModuleRow {
    static final int SIZE = 20;
    static final int STEP = 23;
    /** Kinds that the tooltip lists at most. */
    private static final int LINES = 4;

    /**
     * One place.
     *
     * @param name what is in it, or null when it is empty
     * @param picture draws that
     * @param have what the player has that can go there, or null until it is known
     */
    record Place(ModuleSlot slot, @Nullable Component name, @Nullable HangarView.Sign picture, @Nullable List<ModulePick.Have> have) {
        Place(ModuleSlot slot, @Nullable Component name, @Nullable HangarView.Sign picture) {
            this(slot, name, picture, null);
        }

        long count() {
            return have == null ? 0 : have.stream().mapToLong(ModulePick.Have::total).sum();
        }
    }

    private WrightModuleRow() {
    }

    static HangarView.Sign picture(ItemStack stack) {
        return (draw, at) -> draw.item(stack, at.x() + at.w() / 2F, at.y() + at.h() / 2F, 16);
    }

    static List<Place> of(@Nullable Player player, WrightModules modules) {
        return of(player, modules, (slot, now) -> null);
    }

    /** The places the player sees on a wright with these modules. @param have what the player has for a place with that in it */
    static List<Place> of(@Nullable Player player, WrightModules modules, java.util.function.BiFunction<ModuleSlot, ItemStack, List<ModulePick.Have>> have) {
        return player == null ? List.of() : ModuleSlot.shown(player, modules).stream().map(slot -> {
            ItemStack stack = modules.in(slot);
            return stack.isEmpty() ? new Place(slot, null, null, have.apply(slot, stack)) : new Place(slot, stack.getHoverName(), picture(stack), have.apply(slot, stack));
        }).toList();
    }

    static int wide(int places) {
        return places == 0 ? 0 : (places - 1) * STEP + SIZE;
    }

    /** What the place is, what is in it, what the player has for it and what a click does. */
    static Component tip(Place place) {
        MutableComponent tip = Component.translatable(place.slot().nameKey());
        if (place.name() != null) {
            tip.append(": ").append(place.name());
        }
        List<ModulePick.Have> have = place.have() == null ? List.of() : place.have();
        for (int i = 0; i < Math.min(LINES, have.size()); i++) {
            tip.append("\n").append(have.get(i).name()).append(": ").append(have.get(i).where());
        }
        if (have.size() > LINES) {
            tip.append("\n").append(Component.translatable("screen.wrights.module_more", have.size() - LINES));
        }
        String does = !have.isEmpty() ? "module_choose" : place.name() != null ? "port_module_take" : place.have() != null ? "module_none" : "port_module_put";
        return tip.append("\n").append(Component.translatable("screen.wrights." + does));
    }

    /** @param lock why nothing can be changed now, or null, @param pick the window a click opens when there is something to choose */
    static void parts(MenuParts parts, int x, int y, HangarView.Wright wright, @Nullable Component lock, HangarView.Does does, ModulePick pick) {
        for (int i = 0; i < wright.modules().size(); i++) {
            Place place = wright.modules().get(i);
            parts.add("module_" + place.slot().id(), new Area(x + i * STEP, y, SIZE, SIZE), (draw, at, hover) -> {
                boolean over = hover && lock == null;
                draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_SOLID, over ? HoloStyle.LIGHT_CYAN : 0xFF17606C);
                if (place.picture() != null) {
                    place.picture().paint(draw, at);
                } else if (place.count() > 0) {
                    // How many the player has for it, under a plus.
                    int color = over ? HoloStyle.TEXT : lock == null ? HoloStyle.CYAN : HoloStyle.MUTED;
                    draw.rect(at.x() + at.w() / 2F - 3, at.y() + 5.5F, 6, 1, color);
                    draw.rect(at.x() + at.w() / 2F - 0.5F, at.y() + 3, 1, 6, color);
                    draw.centered(Component.literal(ModulePick.brief(place.count())), at.x() + at.w() / 2F, at.y() + 10, at.w() - 2, 1F, color);
                }
                if (lock != null) {
                    MenuParts.overItems(draw, () -> {
                        draw.rect(at.x() + 2, at.y() + 2, at.w() - 4, at.h() - 4, 0xA00A0C14);
                        draw.lock(at.x() + at.w() - 9, at.y() + 9);
                    });
                }
            }).click(() -> {
                if (place.have() == null || place.have().isEmpty() || does.holds(place.slot())) {
                    does.module(wright.id(), place.slot(), null);
                } else {
                    pick.open(wright.id(), place.slot());
                }
            }).tip(tip(place)).lock(lock);
        }
    }
}
