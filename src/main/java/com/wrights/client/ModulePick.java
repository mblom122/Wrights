package com.wrights.client;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.ModuleSlot;

/** The window where a module is chosen for one place of a wright: what fits, how many the player has and where they lie. Both ports show it. */
final class ModulePick {
    static final int W = AddWrights.W;
    static final int H = AddWrights.H;
    private static final int ROW = 23;

    /** Modules of one kind that the player has. @param one what is asked for, @param bag in the inventory, @param chest in the port's chests, @param net in the digital storage */
    record Have(Component name, HangarView.Sign picture, @Nullable ItemStack one, int bag, int chest, int net) {
        long total() {
            return (long) bag + chest + net;
        }

        /** "2 in your bag, 12 in storage" */
        Component where() {
            return ModulePick.where(bag, chest, net);
        }
    }

    static Component where(int bag, int chest, int net) {
        MutableComponent out = Component.empty();
        int[] counts = {bag, chest, net};
        String[] keys = {"bag", "chest", "storage"};
        boolean first = true;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0) {
                out.append(first ? "" : ", ").append(Component.translatable("screen.wrights.module_in_" + keys[i], brief(counts[i])));
                first = false;
            }
        }
        return out;
    }

    @Nullable
    private UUID wright;
    @Nullable
    private ModuleSlot slot;
    private int scroll;

    /** 1234 as "1.2k", so that it always has room. */
    static String brief(long count) {
        return count < 1000 ? Long.toString(count) : count < 1_000_000 ? tenths(count / 100) + "k" : tenths(Math.min(count, 999_900_000L) / 100_000) + "M";
    }

    private static String tenths(long value) {
        return value >= 100 || value % 10 == 0 ? Long.toString(value / 10) : value / 10 + "." + value % 10;
    }

    boolean isOpen() {
        return slot != null;
    }

    void open(UUID wright, ModuleSlot slot) {
        this.wright = wright;
        this.slot = slot;
        scroll = 0;
    }

    void close() {
        wright = null;
        slot = null;
    }

    /** Closes it when the wright it is for is not the one that shows, or cannot be changed any more. */
    void follow(@Nullable HangarView.Wright shown) {
        if (isOpen() && (shown == null || !shown.id().equals(wright) || shown.away() != null || place(shown) == null)) {
            close();
        }
    }

    @Nullable
    private WrightModuleRow.Place place(HangarView.Wright shown) {
        return shown.modules().stream().filter(one -> one.slot() == slot).findFirst().orElse(null);
    }

    /** Lists the window with its corner at {@code x, y}. */
    void parts(MenuParts parts, int x, int y, HangarView.Wright shown, HangarView.Does does) {
        WrightModuleRow.Place place = place(shown);
        if (place == null) {
            return;
        }
        ModuleSlot into = place.slot();
        UUID id = shown.id();
        parts.panel(new Area(x, y, W, H), HoloStyle.CYAN);
        parts.text(new Area(x + 10, y + 9, W - 44, 10), Component.translatable(into.nameKey()), 1.25F, HoloStyle.TEXT);
        parts.button("close", new Area(x + W - 26, y + 6, 20, 20), Component.literal("x"), false, this::close);
        int top = y + 30;
        if (place.name() != null) {
            parts.name(new Area(x + 10, top + 6, W - 110, 9), Component.translatable("screen.wrights.module_now", place.name()), 1F, HoloStyle.LIGHT_CYAN);
            parts.button("take_module", new Area(x + W - 94, top, 84, 20), Component.translatable("screen.wrights.module_take"), false, () -> {
                close();
                does.module(id, into, null);
            });
            top += 24;
        }
        List<Have> have = place.have() == null ? List.of() : place.have();
        Area view = new Area(x + 10, top, W - 26, y + H - 6 - top);
        if (have.isEmpty()) {
            parts.wrapped(view, Component.translatable("screen.wrights.module_none"), 1F, HoloStyle.MUTED);
            return;
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, have.size() * ROW - view.h()));
        parts.scroll(view, have.size() * ROW, scroll, ROW, at -> scroll = at);
        for (int i = 0; i < have.size(); i++) {
            Have one = have.get(i);
            parts.add("choose_" + i, new Area(view.x(), view.y() + i * ROW - scroll, view.w(), ROW - 2), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
                one.picture().paint(draw, new Area(at.x() + 2, at.y(), at.h(), at.h()));
                draw.text(one.name(), at.x() + 28, at.y() + 2, at.w() - 34, 1F, HoloStyle.TEXT);
                draw.text(one.where(), at.x() + 28, at.y() + 11, at.w() - 34, 0.9F, HoloStyle.LIGHT_CYAN);
            }).click(() -> {
                close();
                does.module(id, into, one);
            }).tip(Component.empty().append(one.name()).append("\n").append(one.where()));
        }
        parts.clip(null);
    }
}
