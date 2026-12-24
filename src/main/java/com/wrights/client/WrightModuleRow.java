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

    /** One place. @param name what is in it, or null when it is empty, @param picture draws that */
    record Place(ModuleSlot slot, @Nullable Component name, @Nullable HangarView.Sign picture) {
    }

    private WrightModuleRow() {
    }

    /** The places the player sees on a wright with these modules. */
    static List<Place> of(@Nullable Player player, WrightModules modules) {
        return player == null ? List.of() : ModuleSlot.shown(player, modules).stream().map(slot -> {
            ItemStack stack = modules.in(slot);
            return stack.isEmpty() ? new Place(slot, null, null)
                    : new Place(slot, stack.getHoverName(), (draw, at) -> draw.item(stack, at.x() + at.w() / 2F, at.y() + at.h() / 2F, 16));
        }).toList();
    }

    static int wide(int places) {
        return places == 0 ? 0 : (places - 1) * STEP + SIZE;
    }

    /** @param lock why nothing can be changed now, or null */
    static void parts(MenuParts parts, int x, int y, HangarView.Wright wright, @Nullable Component lock, HangarView.Does does) {
        for (int i = 0; i < wright.modules().size(); i++) {
            Place place = wright.modules().get(i);
            MutableComponent tip = Component.translatable(place.slot().nameKey());
            if (place.name() != null) {
                tip.append(": ").append(place.name());
            }
            tip.append("\n").append(Component.translatable(place.name() == null ? "screen.wrights.port_module_put" : "screen.wrights.port_module_take"));
            parts.add("module_" + place.slot().id(), new Area(x + i * STEP, y, SIZE, SIZE), (draw, at, hover) -> {
                boolean over = hover && lock == null;
                draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_SOLID, over ? HoloStyle.LIGHT_CYAN : 0xFF17606C);
                if (place.picture() != null) {
                    place.picture().paint(draw, at);
                } else {
                    int color = over ? HoloStyle.TEXT : lock == null ? HoloStyle.CYAN : HoloStyle.MUTED;
                    draw.rect(at.x() + at.w() / 2F - 4, at.y() + at.h() / 2F - 0.5F, 8, 1, color);
                    draw.rect(at.x() + at.w() / 2F - 0.5F, at.y() + at.h() / 2F - 4, 1, 8, color);
                }
                if (lock != null) {
                    MenuParts.overItems(draw, () -> {
                        draw.rect(at.x() + 2, at.y() + 2, at.w() - 4, at.h() - 4, 0xA00A0C14);
                        draw.lock(at.x() + at.w() - 9, at.y() + 9);
                    });
                }
            }).click(() -> does.module(wright.id(), place.slot())).tip(tip).lock(lock);
        }
    }
}
