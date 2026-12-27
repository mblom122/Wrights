package com.wrights.client;

import java.util.function.IntFunction;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Mode;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyRules.Switch;

/** The Tidy page of the Personal Wrightport: the player's places at the left, and what the picked one is for at the right. */
final class TidyView {
    /** Free of the energy and the chest in the corner of the port. */
    static final Area AREA = new Area(104, 78, 364, 190);
    private static final int GRID_X = AREA.x() + 12;
    private static final int BAG_Y = AREA.y() + 43;
    private static final int HOTBAR_Y = AREA.y() + 117;
    private static final int RIGHT = AREA.x() + 188;
    private static final int WIDE = AREA.w() - 188 - 10;
    private static final int STEP = 18;
    private static final int FREE_EDGE = 0xFF17606C;
    private static final int SHADE = 0xB00A0C14;

    interface Does {
        /** The page opens. */
        void opened();

        void place(int slot, Place place);

        void turn(Switch which, boolean on);

        void now();
    }

    /**
     * @param rules    how the places are kept, or null until the server has told
     * @param item     what lies in a place now
     * @param selected the place in the player's hand
     * @param done     what came of tidying just now, or null
     * @param storage  how the storage is
     */
    record Look(@Nullable TidyRules rules, IntFunction<ItemStack> item, int selected, @Nullable Result done, Result storage) {
    }

    private final Does does;
    /** The place that shows at the right, or -1. */
    private int picked = -1;
    /** The next click on an item says what the picked place keeps. */
    private boolean choosing;

    TidyView(Does does) {
        this.does = does;
    }

    void open() {
        picked = -1;
        choosing = false;
        does.opened();
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.tidy_" + key, values);
    }

    /** Where a place has its frame. */
    static Area place(int slot) {
        int column = slot % 9;
        return slot < TidyRules.HOTBAR ? new Area(GRID_X + column * STEP, HOTBAR_Y, STEP, STEP) : new Area(GRID_X + column * STEP, BAG_Y + (slot / 9 - 1) * STEP, STEP, STEP);
    }

    private static Component name(int slot) {
        return slot < TidyRules.HOTBAR ? text("hotbar_place", slot + 1) : text("bag_place", slot - TidyRules.HOTBAR + 1);
    }

    private static Component mode(Mode mode) {
        return text("mode_" + mode.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static Component about(Mode mode) {
        return text("about_" + mode.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** What the line under the places says. */
    static Component line(Look look) {
        Result said = look.done() == null ? look.storage() : look.done();
        if (said.trouble() != Trouble.NONE) {
            Component trouble = said.trouble().names() ? text("trouble_" + said.trouble().id(), said.about().getHoverName()) : text("trouble_" + said.trouble().id());
            return moved(said) ? text("moved_but", said.stored(), said.fetched(), trouble) : trouble;
        }
        return look.done() == null ? text("ready") : moved(said) ? text("moved", said.stored(), said.fetched()) : text("nothing");
    }

    private static boolean moved(Result said) {
        return said.stored() + said.fetched() > 0;
    }

    static boolean warns(Look look) {
        return (look.done() == null ? look.storage() : look.done()).trouble() != Trouble.NONE;
    }

    void parts(MenuParts parts, Look look, Runnable close) {
        parts.panel(AREA, HoloStyle.CYAN);
        parts.text(new Area(AREA.x() + 10, AREA.y() + 8, 240, 10), text("title"), 1.25F, HoloStyle.TEXT);
        parts.button("close", new Area(AREA.x() + AREA.w() - 26, AREA.y() + 5, 20, 20), Component.literal("x"), false, close);
        TidyRules rules = look.rules();
        if (rules == null) {
            parts.text(new Area(GRID_X, BAG_Y, 160, 10), text("wait"), 1F, HoloStyle.MUTED);
            return;
        }
        toggle(parts, rules, Switch.INVENTORY, new Area(GRID_X, BAG_Y - 15, 160, 13));
        toggle(parts, rules, Switch.HOTBAR, new Area(GRID_X, HOTBAR_Y - 15, 160, 13));
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            slot(parts, look, rules, slot);
        }
        boolean warns = warns(look);
        parts.wrapped(new Area(GRID_X, AREA.y() + 140, 166, 20), line(look), 1F, warns ? HangarView.AMBER : HoloStyle.LIGHT_CYAN).tip(warns ? line(look) : null);
        parts.button("tidy_now", new Area(GRID_X, AREA.y() + 163, 100, 20), text("now"), true, does::now).tip(text("now_tip"))
                .lock(rules.inventory() || rules.hotbar() ? null : text("nothing_on"));
        toggle(parts, rules, Switch.TOOLS, new Area(RIGHT, AREA.y() + 154, WIDE, 13));
        toggle(parts, rules, Switch.AUTO, new Area(RIGHT, AREA.y() + 170, WIDE, 13));
        if (picked < 0) {
            help(parts);
        } else {
            picked(parts, look, rules);
        }
    }

    private void toggle(MenuParts parts, TidyRules rules, Switch which, Area area) {
        String id = which.name().toLowerCase(java.util.Locale.ROOT);
        parts.toggle("tidy_" + id, area, text("switch_" + id), rules.on(which), () -> does.turn(which, !rules.on(which))).tip(text("switch_" + id + "_tip"));
    }

    // ------------------------------------------------------------------ the places

    private void slot(MenuParts parts, Look look, TidyRules rules, int slot) {
        Place place = rules.place(slot);
        ItemStack there = look.item().apply(slot);
        boolean held = slot == look.selected();
        boolean off = !rules.covers(slot) || held;
        var tip = name(slot).copy().append(": ").append(mode(place.mode())).append("\n").append(held ? text("held") : !rules.covers(slot) ? text("part_off") : about(place.mode()));
        if (place.keeps()) {
            tip.append("\n").append(text("keeps", place.count(), place.item().getHoverName()));
        }
        if (!there.isEmpty() && place.mode() == Mode.FREE && rules.stays(there)) {
            tip.append("\n").append(text("stays"));
        }
        parts.add("place_" + slot, place(slot), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_SOLID,
                    slot == picked ? HoloStyle.TEXT : hover ? HoloStyle.LIGHT_CYAN : edge(place.mode()));
            ItemStack shown = there.isEmpty() ? place.item() : there;
            if (!shown.isEmpty()) {
                draw.item(shown, at.x() + 9, at.y() + 9, 16);
            }
            MenuParts.overItems(draw, () -> {
                if (off || there.isEmpty() && place.keeps()) {
                    draw.rect(at.x() + 1, at.y() + 1, 16, 16, SHADE);
                }
                if (there.getCount() > 1) {
                    Component count = Component.literal(Integer.toString(there.getCount()));
                    float wide = draw.font.width(count) * 0.75F;
                    draw.text(count, at.x() + 17 - wide, at.y() + 11, wide, 0.75F, off ? HoloStyle.MUTED : HoloStyle.TEXT);
                }
                if (place.mode() == Mode.LOCKED) {
                    draw.rect(at.x() + 1, at.y() + 1, 9, 11, SHADE);
                    draw.lock(at.x() + 2, at.y() + 3, HoloStyle.LIGHT_CYAN);
                } else if (place.keeps()) {
                    Component count = Component.literal(Integer.toString(place.count()));
                    float wide = draw.font.width(count) * 0.75F;
                    draw.rect(at.x() + 1, at.y() + 1, wide + 2, 7, SHADE);
                    draw.text(count, at.x() + 2, at.y() + 2, wide, 0.75F, HoloStyle.CYAN);
                }
            });
        }).click(() -> pick(slot, there)).tip(tip.append("\n").append(text("place_tip")));
    }

    private static int edge(Mode mode) {
        return switch (mode) {
            case FREE -> FREE_EDGE;
            case LOCKED -> HoloStyle.EDGE;
            case KEEP -> HoloStyle.CYAN;
        };
    }

    private void pick(int slot, ItemStack there) {
        if (choosing && !there.isEmpty()) {
            does.place(picked, Place.keep(there, slot == picked ? there.getCount() : there.getMaxStackSize()));
        } else {
            picked = slot;
        }
        choosing = false;
    }

    /** A right-click locks a place, or frees it. True when it was on one. */
    boolean rightClicked(double x, double y, Look look) {
        for (int slot = 0; look.rules() != null && slot < TidyRules.PLACES; slot++) {
            if (place(slot).has(x, y)) {
                Mode mode = look.rules().place(slot).mode();
                if (mode == Mode.KEEP) {
                    // What it keeps is not thrown away by a slip of the mouse.
                    picked = slot;
                } else {
                    does.place(slot, mode == Mode.LOCKED ? Place.FREE : Place.LOCKED);
                }
                choosing = false;
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ the picked place

    /** What the marks mean, and that some places start locked. */
    private static void help(MenuParts parts) {
        int y = AREA.y() + 30;
        parts.wrapped(new Area(RIGHT, y, WIDE, 20), text("help"), 1F, HoloStyle.TEXT);
        for (Mode mode : Mode.values()) {
            int top = y + 24 + mode.ordinal() * 15;
            parts.add("sign", new Area(RIGHT, top, 11, 11), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_SOLID, edge(mode));
                if (mode == Mode.LOCKED) {
                    draw.lock(at.x() + 2, at.y() + 2, HoloStyle.LIGHT_CYAN);
                } else if (mode == Mode.KEEP) {
                    draw.centered(Component.literal("8"), at.x() + 5.5F, at.y() + 2, 8, 0.9F, HoloStyle.CYAN);
                }
            });
            parts.text(new Area(RIGHT + 16, top + 2, WIDE - 16, 9), text("sign_" + mode.name().toLowerCase(java.util.Locale.ROOT)), 1F, HoloStyle.LIGHT_CYAN);
        }
        parts.wrapped(new Area(RIGHT, y + 74, WIDE, 40), text("start"), 1F, HoloStyle.MUTED);
    }

    private void picked(MenuParts parts, Look look, TidyRules rules) {
        Place place = rules.place(picked);
        ItemStack there = look.item().apply(picked);
        int y = AREA.y() + 30;
        parts.text(new Area(RIGHT, y, WIDE - 24, 10), name(picked), 1.1F, HoloStyle.TEXT);
        Component[] names = {mode(Mode.FREE), mode(Mode.LOCKED), mode(Mode.KEEP)};
        parts.choice("mode", new Area(RIGHT, y + 14, WIDE, 20), choosing ? Mode.KEEP.ordinal() : place.mode().ordinal(), index -> choose(Mode.values()[index], place, there), names);
        int under = y + 40;
        if (choosing) {
            parts.wrapped(new Area(RIGHT, under, WIDE, 40), text("choose"), 1F, HangarView.AMBER);
        } else if (place.keeps()) {
            kept(parts, place, under);
        } else {
            parts.wrapped(new Area(RIGHT, under, WIDE, 30), about(place.mode()), 1F, HoloStyle.LIGHT_CYAN);
            if (place.mode() == Mode.FREE && rules.stays(there) && !there.isEmpty()) {
                parts.wrapped(new Area(RIGHT, under + 30, WIDE, 20), text("stays"), 1F, HoloStyle.MUTED);
            }
        }
        if (picked == look.selected() || !rules.covers(picked)) {
            parts.wrapped(new Area(RIGHT, AREA.y() + 134, WIDE, 20), text(picked == look.selected() ? "held" : "part_off"), 1F, HangarView.AMBER);
        }
    }

    private void choose(Mode mode, Place place, ItemStack there) {
        choosing = mode == Mode.KEEP && !place.keeps() && there.isEmpty();
        if (!choosing && mode != place.mode()) {
            does.place(picked, Place.of(mode, there, there.getCount()));
        }
    }

    private void kept(MenuParts parts, Place place, int y) {
        int slot = picked;
        parts.add("kept", new Area(RIGHT, y, WIDE, 18), (draw, at, hover) -> {
            draw.item(place.item(), at.x() + 9, at.y() + 9, 16);
            draw.text(draw.cut(place.item().getHoverName().getString(), at.w() - 24, 1F), at.x() + 24, at.y() + 5, at.w() - 24, 1F, HoloStyle.TEXT);
        }).tip(place.item().getHoverName());
        int most = place.item().getMaxStackSize();
        int row = y + 20;
        amount(parts, "less", new Area(RIGHT, row, 20, 20), Component.literal("-"), slot, place, () -> place.count() - WrightsUi.nudgeStep());
        parts.add("amount", new Area(RIGHT + 22, row, 36, 20), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, HoloStyle.EDGE);
            draw.centered(Component.literal(Integer.toString(place.count())), at.x() + at.w() / 2F, at.y() + 6, at.w() - 4, 1F, HoloStyle.TEXT);
        });
        amount(parts, "more", new Area(RIGHT + 60, row, 20, 20), Component.literal("+"), slot, place, () -> place.count() + WrightsUi.nudgeStep());
        amount(parts, "stack", new Area(RIGHT + 86, row, WIDE - 86, 20), text("stack"), slot, place, () -> most).tip(text("stack_tip", most));
        parts.button("other", new Area(RIGHT, row + 22, WIDE, 20), text("other"), false, () -> choosing = true).tip(text("choose"));
    }

    private MenuParts.Part amount(MenuParts parts, String id, Area area, Component label, int slot, Place place, java.util.function.IntSupplier count) {
        return parts.button(id, area, label, false, () -> does.place(slot, Place.keep(place.item(), count.getAsInt()))).tip(text("step_tip"));
    }
}
