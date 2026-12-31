package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.SideClicks;
import com.wrights.logistics.SideTag;
import com.wrights.network.LogisticsPayloads;
import com.wrights.platform.Ids;

/** The player's chests in the network, to choose the blocks on one end of a route from. A machine can be used by some of its sides only. */
final class RouteChestPage implements MenuPage {
    private static final Area VIEW = new Area(24, 50, 284, 172);
    private static final Area PANEL = new Area(320, 50, 136, 172);
    private static final int ROW = 26;
    private static final int CELL = 30;

    private final RoutineWorld world;
    private final RouteDraft draft;
    private final boolean first;
    /** The block whose sides are shown. */
    @Nullable
    private GlobalPos shown;
    private int scroll;

    /** @param first the end it goes from, and not the one it goes to */
    RouteChestPage(RoutineWorld world, RouteDraft draft, boolean first) {
        this.world = world;
        this.draft = draft;
        this.first = first;
        List<HaulRoute.End> ends = draft.ends(first);
        shown = ends.isEmpty() ? null : ends.getFirst().pos();
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("menu.wrights.route_" + key, values);
    }

    @Override
    public Component title() {
        return text(first ? "from_title" : "to_title");
    }

    @Override
    public Component backLabel() {
        return Component.translatable("menu.wrights.storage_pick_done");
    }

    @Override
    public Component foot() {
        int many = draft.ends(first).size();
        return first && draft.any ? text("any") : many == 0 ? text("chosen_none") : text(many == 1 ? "chosen_one" : "chosen", many);
    }

    private void take(GlobalPos at) {
        draft.add(first, at);
        shown = at;
    }

    private void drop(GlobalPos at) {
        draft.drop(first, at);
        shown = at.equals(shown) ? null : shown;
    }

    @Override
    public void parts(MenuParts parts) {
        parts.text(new Area(24, 37, first ? 332 : 430, 9), text(first ? "from_about" : "to_about"), 0.9F, HoloStyle.LIGHT_CYAN);
        LogisticsPayloads.View view = LogisticsPage.heard();
        List<LogisticsPayloads.Chest> chests = view == null ? List.of() : view.chests().stream().filter(chest -> draft.end(!first, chest.pos()) == null).toList();
        if (first) {
            parts.button("any", new Area(364, 27, 92, 20), text("any"), draft.any, () -> {
                draft.any();
                shown = null;
            }).tip(text("any_tip"));
        }
        if (chests.isEmpty()) {
            parts.wrapped(new Area(100, 116, 280, 40), Component.translatable(view == null ? "menu.wrights.storage_asking" : "menu.wrights.logistics_few"), 1F, HoloStyle.MUTED);
            return;
        }
        int content = chests.size() * ROW - 2;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - VIEW.h()));
        parts.scroll(VIEW, content, scroll, ROW, value -> scroll = value);
        for (int i = scroll / ROW; i < chests.size() && i * ROW - scroll < VIEW.h(); i++) {
            row(parts, chests.get(i), VIEW.y() + i * ROW - scroll);
        }
        parts.clip(null);
        sides(parts);
    }

    private void row(MenuParts parts, LogisticsPayloads.Chest chest, int y) {
        GlobalPos at = chest.pos();
        HaulRoute.End end = draft.end(first, at);
        Component role = Component.translatable(StorageTool.nameKey(chest.role()));
        Component block = Component.translatable(net.minecraft.Util.makeDescriptionId("block", chest.block()));
        Component name = chest.name().isBlank() ? block : Component.literal(chest.name());
        Component under = world.place(at.pos(), Ids.of(at.dimension()).toString());
        Component sides = end == null || !end.chosen() ? null : names(at, end.sides());
        String spot = at.pos().toShortString();
        parts.add("chest/" + spot, new Area(VIEW.x(), y, VIEW.w() - (end == null ? 2 : 26), ROW - 2), (draw, box, hover) -> {
            draw.button(box.x(), box.y(), box.w(), box.h(), end != null, hover);
            draw.rect(box.x() + 2, box.y() + 3, 3, box.h() - 6, StorageTool.color(chest.role()));
            draw.item(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(chest.block())), box.x() + 16, box.y() + 12, 16);
            draw.text(draw.cut(name.getString(), 130, 1F), box.x() + 28, box.y() + 4, 130, 1F, HoloStyle.TEXT);
            draw.text(role, box.x() + 164, box.y() + 4, box.w() - 168, 0.9F, StorageTool.color(chest.role()));
            draw.text(under, box.x() + 28, box.y() + 15, sides == null ? box.w() - 34 : 130, 0.8F, HoloStyle.LIGHT_CYAN);
            if (sides != null) {
                draw.text(draw.cut(sides.getString(), box.w() - 168, 0.8F), box.x() + 164, box.y() + 15, box.w() - 168, 0.8F, HoloStyle.CYAN);
            }
        }).click(() -> take(at)).tip(end == null ? null : text("show_sides_tip")).lock(end == null && draft.full(first) ? text("ends_full", HaulRoute.MAX_ENDS) : null);
        if (end != null) {
            parts.button("drop/" + spot, new Area(VIEW.x() + VIEW.w() - 22, y + 2, 20, 20), Component.literal("x"), false, () -> drop(at)).tip(text("drop_tip"));
        }
    }

    private Component names(GlobalPos at, int sides) {
        SidePicture.Block block = world.block(at);
        return (block == null ? new SidePicture.Block(null, null, true) : block).names(sides);
    }

    /** The block that was clicked last, folded out, to choose the sides it is used by. */
    private void sides(MenuParts parts) {
        parts.panel(PANEL, HoloStyle.INNER_EDGE);
        int x = PANEL.x() + 6;
        int w = PANEL.w() - 12;
        HaulRoute.End end = shown == null ? null : draft.end(first, shown);
        if (end == null) {
            parts.wrapped(new Area(x, PANEL.y() + 8, w, 150), text("choose_help"), 0.9F, HoloStyle.MUTED);
            return;
        }
        SidePicture.Block block = world.block(end.pos());
        parts.name(new Area(x, PANEL.y() + 6, w, 9), LogisticsPage.name(end.pos()), 1F, HoloStyle.TEXT).tip(LogisticsPage.name(end.pos()));
        if (block == null || !block.sided()) {
            parts.wrapped(new Area(x, PANEL.y() + 24, w, 140), text(block == null ? "sides_far" : "sides_none"), 0.9F, HoloStyle.MUTED);
            return;
        }
        parts.wrapped(new Area(x, PANEL.y() + 18, w, 20), text(first ? "sides_from" : "sides_to", names(end.pos(), end.sides())), 0.9F, HoloStyle.LIGHT_CYAN);
        Component word = Component.translatable(first ? "menu.wrights.side_out" : "menu.wrights.side_in");
        SidePicture.add(parts, PANEL.x() + (PANEL.w() - SidePicture.width(CELL)) / 2, PANEL.y() + 42, CELL, block, side -> {
            boolean on = end.chosen() && (end.sides() & SideTag.bit(side)) != 0;
            return new SidePicture.Face(on || !end.chosen(), List.of(), on ? word : null, text(!end.chosen() ? "side_only" : on ? "side_less" : "side_more", block.name(side)));
        }, side -> draft.sides(first, end.pos(), SideClicks.pick(end.sides(), side)));
        parts.button("sides/all", new Area(x, PANEL.y() + PANEL.h() - 26, w, 20), Component.translatable("menu.wrights.side_face_all"), !end.chosen(), () -> draft.sides(first, end.pos(), SideTag.ALL))
                .tip(text("sides_all_order"));
    }
}
