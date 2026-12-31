package com.wrights.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.Ids;

/**
 * The list of work that goes on by itself, the same for each kind: a row for each with Edit, Show, Pause and Delete, and three buttons for
 * all of them. A page hands it the rows as they are now and says what each click does. Only the rows in sight are drawn.
 */
final class RoutineList {
    static final int ROW_H = 36;
    static final int STEP = 39;
    private static final int BUTTON = 46;
    private static final int BUTTONS = 4;
    private static final int BUTTON_H = 20;
    /** Buttons for all, between Back and the bright button. */
    private static final int ALL_X = 112;
    private static final int ALL_W = 64;

    /**
     * One row.
     *
     * @param id     what it is known by
     * @param where  its place, which shows itself in the world at a click
     * @param state  what it does or waits for
     * @param paused the player has paused it
     * @param far    why it cannot be shown in the world now, or null
     * @param open   opens the page where it is changed
     * @param fixed  why it cannot be changed though the others can, or null
     */
    record Row(Object id, String name, Component where, Component state, int color, boolean paused, Component tip, @Nullable Component far, @Nullable Component fixed,
            Runnable open, Runnable show, Runnable pause, Runnable delete) {
    }

    /**
     * What the buttons for all do.
     *
     * @param far   why none can be shown now, or null
     * @param pause with false they all go on
     */
    record All(@Nullable Component far, Runnable show, java.util.function.Consumer<Boolean> pause, Runnable delete) {
    }

    private static final Object ALL = new Object();

    private final Area view;
    private final RowClicks clicks;
    private final Supplier<Component> lock;
    private int scroll;

    /** @param lock why nothing can be changed now, or null */
    RoutineList(Area view, LongSupplier clock, Supplier<Component> lock) {
        this.view = view;
        this.clicks = new RowClicks(clock);
        this.lock = lock;
    }

    /** @param none what to say when there are no rows */
    void parts(MenuParts parts, List<Row> rows, All all, Component none) {
        Map<Object, Integer> places = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            places.put(rows.get(i).id(), i);
        }
        clicks.shown(places);
        if (rows.isEmpty()) {
            parts.wrapped(new Area(view.x() + 60, view.y() + Math.min(50, (view.h() - 40) / 2), view.w() - 120, 40), none, 1F, HoloStyle.MUTED);
            return;
        }
        int content = rows.size() * STEP - (STEP - ROW_H);
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - view.h()));
        parts.scroll(view, content, scroll, STEP, value -> scroll = value);
        Component why = lock.get();
        for (int i = scroll / STEP; i < rows.size() && i * STEP - scroll < view.h(); i++) {
            row(parts, rows.get(i), view.y() + i * STEP - scroll, why);
        }
        parts.clip(null);
        parts.button("show_all", all(0), Component.translatable("menu.wrights.list_show_all"), false, all.show()).tip(Component.translatable("menu.wrights.list_show_tip")).lock(all.far());
        boolean paused = rows.stream().allMatch(Row::paused);
        parts.button("pause_all", all(1), Component.translatable(paused ? "menu.wrights.jobs_all_go_on" : "menu.wrights.pause_all"), false, () -> all.pause().accept(!paused)).lock(why);
        boolean asks = clicks.asking(ALL);
        parts.button("delete_all", all(2), asks ? Component.translatable("menu.wrights.list_delete_all_sure", rows.size()) : Component.translatable("menu.wrights.list_delete_all"), asks, () -> {
            if (clicks.sure(ALL)) {
                all.delete().run();
            }
        }).tip(Component.translatable("menu.wrights.list_delete_all_tip")).lock(why);
    }

    private static Area all(int place) {
        return new Area(ALL_X + place * (ALL_W + 2), 228, ALL_W, 22);
    }

    private void row(MenuParts parts, Row row, int y, @Nullable Component why) {
        Object id = row.id();
        int x = view.x();
        int w = view.w() - 2;
        int text = w - BUTTONS * (BUTTON + 2) - 14;
        parts.add("row/" + id, new Area(x, y, w, ROW_H), (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
            draw.text(draw.cut(row.name(), text, 1F), at.x() + 8, at.y() + 4, text, 1F, HoloStyle.TEXT);
            draw.text(draw.cut(row.state().getString(), text, 0.9F), at.x() + 8, at.y() + 25, text, 0.9F, row.color());
        }).click(clicks.steady(id, row.open())).tip(row.tip());
        parts.add("where/" + id, new Area(x + 8, y + 14, text, 10), (draw, at, hover) ->
                draw.text(row.where(), at.x(), at.y() + 1, at.w(), 0.9F, row.far() != null ? HoloStyle.MUTED : hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN))
                .click(clicks.steady(id, row.show())).tip(Component.translatable("menu.wrights.list_show_tip")).lock(row.far()).onTop();
        parts.button("edit/" + id, button(x + w, y, 0), Component.translatable("menu.wrights.list_edit"), false, clicks.steady(id, row.open()))
                .tip(Component.translatable("menu.wrights.list_edit_tip")).lock(why != null ? why : row.fixed()).onTop();
        parts.button("show/" + id, button(x + w, y, 1), Component.translatable("menu.wrights.list_show"), false, clicks.steady(id, row.show()))
                .tip(Component.translatable("menu.wrights.list_show_tip")).lock(row.far()).onTop();
        parts.button("pause/" + id, button(x + w, y, 2), Component.translatable(row.paused() ? "menu.wrights.jobs_go_on" : "menu.wrights.pause"), false, clicks.steady(id, row.pause()))
                .lock(why).onTop();
        boolean asks = clicks.asking(id);
        parts.button("delete/" + id, button(x + w, y, 3), Component.translatable(asks ? "menu.wrights.list_delete_sure" : "menu.wrights.delete"), asks, clicks.steady(id, () -> {
            if (clicks.sure(id)) {
                row.delete().run();
            }
        })).lock(why).onTop();
    }

    private static Area button(int right, int y, int place) {
        return new Area(right - 6 - (BUTTONS - place) * (BUTTON + 2) + 2, y + (ROW_H - BUTTON_H) / 2, BUTTON, BUTTON_H);
    }

    /** "12 blocks away" and which way to go, or null in another world. */
    @Nullable
    static Component away(net.minecraft.core.BlockPos to, String dimension) {
        var game = net.minecraft.client.Minecraft.getInstance();
        if (game == null || game.player == null || !Ids.of(game.player.level().dimension()).toString().equals(dimension)) {
            return null;
        }
        return away(to.getX() - game.player.getBlockX(), to.getY() - game.player.getBlockY(), to.getZ() - game.player.getBlockZ());
    }

    static Component away(int x, int y, int z) {
        long far = Math.round(Math.sqrt((double) x * x + (double) y * y + (double) z * z));
        if (far < 3) {
            return Component.translatable("menu.wrights.list_here");
        }
        int flat = Math.max(Math.abs(x), Math.abs(z));
        String way = flat * 2 < Math.abs(y) ? y > 0 ? "up" : "down"
                : (z * 2 < -flat ? "north" : z * 2 > flat ? "south" : "") + (x * 2 > flat ? "east" : x * 2 < -flat ? "west" : "");
        return Component.translatable("menu.wrights.list_away", far, Component.translatable("menu.wrights.way_" + way));
    }
}
