package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.HaulRoute.Much;
import com.wrights.network.LogisticsPayloads;
import com.wrights.network.LogisticsPayloads.RoutesControl;

/**
 * One route: from where, what, to where, how much, who and its name. For a new one and to change one. Nothing is sent before
 * it is saved, also not its new place among the others.
 */
final class RoutePage implements MenuPage {
    private static final int X = 24;
    private static final int FIELD = 76;
    private static final int STEP = 25;
    private static final int TOP = 36;
    private static final Area NAME = new Area(FIELD, TOP + 6 * STEP, 150, 20);
    private static final Area PREVIEW = new Area(402, TOP, 54, 2 * STEP + 20);

    private final RoutineWorld world;
    private final RouteDraft draft;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private EditBox name;
    private int wait;

    RoutePage(RoutineWorld world, RouteDraft draft) {
        this.world = world;
        this.draft = draft;
    }

    RouteDraft draft() {
        return draft;
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("menu.wrights.route_" + key, values);
    }

    @Override
    public Component title() {
        return text(draft.old == null ? "title_new" : "title_change");
    }

    @Override
    public Component backLabel() {
        return Component.translatable("menu.wrights.edit_cancel");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        wait = 0;
        name = frame.field(NAME, text("name_hint"), ChestTag.MAX_NAME);
        name.setValue(draft.name);
        name.setResponder(typed -> draft.name = typed);
    }

    @Override
    public void tick() {
        if (--wait <= 0) {
            wait = StoragePage.ASK_TICKS;
            world.send(new LogisticsPayloads.Ask(java.util.Optional.of(draft.home)));
        }
    }

    private static int y(int row) {
        return TOP + row * STEP;
    }

    private void open(MenuPage page) {
        if (frame != null) {
            frame.open(page);
        }
    }

    @Override
    public void parts(MenuParts parts) {
        String[] rows = {"from", "what", "to", "much", "", "who", "name"};
        for (int i = 0; i < rows.length; i++) {
            if (!rows[i].isEmpty()) {
                parts.text(new Area(X, y(i) + 6, FIELD - X - 4, 9), text(rows[i]), 0.9F, HoloStyle.LIGHT_CYAN);
            }
        }
        end(parts, true, 0);
        parts.button("any", new Area(320, y(0), 78, 20), text("any"), draft.any, draft::any).tip(text("any_tip"));
        what(parts, y(1));
        end(parts, false, 2);
        preview(parts);
        List<Area> much = QuickEditLayout.split(new Area(FIELD, y(3), 456 - FIELD, 20), Much.values().length, 3);
        for (Much each : Much.values()) {
            parts.button("much/" + each.id(), much.get(each.ordinal()), text("much_" + each.id()), draft.much == each, () -> draft.much = each).tip(text("much_" + each.id() + "_tip"));
        }
        if (draft.much.counts()) {
            parts.count(FIELD, y(4), new MenuNumber("count", "", null, 1, HaulRoute.MAX_COUNT, () -> draft.count, value -> draft.count = step(draft.count, value)), 16);
        }
        boolean each = draft.much.counts() && (draft.what.size() > 1 || draft.what.isEmpty() && draft.said);
        parts.text(new Area(draft.much.counts() ? FIELD + 102 : FIELD, y(4) + 6, draft.much.counts() ? 278 : 380, 9), text("much_" + draft.much.id() + (each ? "_each" : "_about")), 0.9F, HoloStyle.MUTED);
        parts.button("who", new Area(FIELD, y(5), 150, 20), CrewPicker.brief(draft.who), false,
                () -> open(new HaulCrewPage(Component.literal(draft.name), () -> draft.who, next -> draft.who = next, world::lock))).tip(text("who_tip"));
        parts.text(new Area(236, y(5) + 6, 62, 9), text("most"), 0.9F, HoloStyle.LIGHT_CYAN).tip(text("most_tip"));
        parts.button("most/less", new Area(302, y(5), 20, 20), Component.literal("-"), false, () -> draft.most = Math.max(0, draft.most - 1)).tip(text("most_tip"));
        parts.centered(new Area(324, y(5) + 6, 56, 9), draft.most == 0 ? text("most_any") : text(draft.most == 1 ? "most_one" : "most_many", draft.most), 0.9F, HoloStyle.TEXT);
        parts.button("most/more", new Area(382, y(5), 20, 20), Component.literal("+"), false, () -> draft.most = Math.min(HaulRoute.MAX_MOST, draft.most + 1)).tip(text("most_tip"));
        order(parts);
        String lacks = draft.lacks();
        LogisticsPayloads.RouteLine now = line();
        if (now != null) {
            parts.text(new Area(116, 235, 188, 9), now.state(), 0.9F, LogisticsPage.color(now.tone())).tip(now.state());
        } else if (lacks != null) {
            parts.text(new Area(116, 235, 188, 9), text("lacks_" + lacks), 0.9F, JobText.WAITS);
        }
    }

    /** From 1, plus goes to 16 and not to 17. */
    private static int step(int old, int value) {
        return Math.clamp(old == 1 && value == 17 ? 16 : value, 1, HaulRoute.MAX_COUNT);
    }

    /** The route on the server that this page changes, or null. */
    @Nullable
    private LogisticsPayloads.RouteLine line() {
        LogisticsPayloads.View view = LogisticsPage.heard();
        return draft.old == null || view == null ? null : view.routes().stream().filter(line -> line.route().id().equals(draft.old.id())).findFirst().orElse(null);
    }

    /** Its place among the routes, and the way up and down. */
    private void order(MenuParts parts) {
        LogisticsPayloads.RouteLine now = line();
        if (now == null) {
            return;
        }
        List<LogisticsPayloads.RouteLine> all = LogisticsPage.heard().routes();
        int at = place(all, now);
        parts.text(new Area(236, y(6) + 6, 62, 9), text("place", at + 1, all.size()), 0.9F, HoloStyle.LIGHT_CYAN).tip(text("place_tip"));
        parts.button("up", new Area(302, y(6), 48, 20), text("up"), false, () -> draft.shift--).tip(text("place_tip")).lock(world.lock() != null ? world.lock() : at == 0 ? text("first") : null);
        parts.button("down", new Area(354, y(6), 48, 20), text("down"), false, () -> draft.shift++).tip(text("place_tip"))
                .lock(world.lock() != null ? world.lock() : at == all.size() - 1 ? text("last") : null);
    }

    /** The place it will have. The list may have become shorter while the page was open. */
    private int place(List<LogisticsPayloads.RouteLine> all, LogisticsPayloads.RouteLine now) {
        int at = all.indexOf(now);
        int next = Math.clamp(at + draft.shift, 0, all.size() - 1);
        draft.shift = next - at;
        return next;
    }

    private void save() {
        LogisticsPayloads.RouteLine now = line();
        // Whether it is paused is as the server says now, and not as when the page was opened.
        world.send(new LogisticsPayloads.RouteSet(now == null ? draft.route() : draft.route().withPaused(now.route().paused())));
        if (now != null) {
            place(LogisticsPage.heard().routes(), now);
            for (int i = 0; i < Math.abs(draft.shift); i++) {
                world.send(new RoutesControl(List.of(now.route().id()), draft.shift < 0 ? RoutesControl.UP : RoutesControl.DOWN));
            }
            draft.shift = 0;
        }
        if (frame != null) {
            frame.back();
        }
    }

    private void end(MenuParts parts, boolean first, int row) {
        List<HaulRoute.End> ends = draft.ends(first);
        GlobalPos at = ends.isEmpty() ? null : ends.getFirst().pos();
        boolean set = at != null || first && draft.any;
        String id = first ? "from" : "to";
        LogisticsPayloads.Chest chest = LogisticsPage.chest(at);
        Component label = set ? LogisticsPage.names(ends) : text("pick");
        net.minecraft.network.chat.MutableComponent tip = Component.empty();
        for (HaulRoute.End end : ends) {
            tip.append(end == ends.getFirst() ? "" : "\n").append(LogisticsPage.name(end)).append(" - ").append(StoragePage.coords(end.pos()));
        }
        parts.add(id, new Area(FIELD, y(row), 154, 20), (draw, box, hover) -> {
            draw.framed(box.x(), box.y(), box.w(), box.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            draw.rect(box.x() + 1, box.y() + 1, 3, box.h() - 2, chest != null ? StorageTool.color(chest.role()) : first && draft.any ? StorageTool.color(com.wrights.logistics.ChestRole.STORAGE) : HoloStyle.MUTED);
            draw.text(draw.cut(label.getString(), box.w() - 14, 1F), box.x() + 9, box.y() + 6, box.w() - 14, 1F, set ? HoloStyle.TEXT : HoloStyle.MUTED);
        }).click(() -> open(new RouteChestPage(world, draft, first))).tip(at == null ? text(id + "_tip") : tip);
        parts.button(id + "/world", new Area(234, y(row), 82, 20), text("in_world"), false, () -> RouteAim.start(draft, first)).tip(text("in_world_tip")).lock(world.hand());
    }

    private void what(MenuParts parts, int y) {
        boolean everything = draft.said && draft.what.isEmpty();
        Component label = draft.said ? Component.literal(LogisticsPage.what(draft.what)) : text("pick_what");
        parts.add("what", new Area(FIELD, y, 154, 20), (draw, box, hover) -> {
            draw.framed(box.x(), box.y(), box.w(), box.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            int left = 6;
            if (!draft.what.isEmpty()) {
                draw.item(StorageTool.ruleIcon(draft.what.getFirst()), box.x() + 11, box.y() + 10, 14);
                left = 21;
            }
            draw.text(draw.cut(label.getString(), box.w() - left - 5, 1F), box.x() + left, box.y() + 6, box.w() - left - 5, 1F, draft.said ? HoloStyle.TEXT : HoloStyle.MUTED);
        }).click(() -> open(new RouteItemsPage(world, draft, false))).tip(label);
        parts.button("item", new Area(234, y, 46, 20), text("add_item"), false, () -> open(new RouteItemsPage(world, draft, false))).tip(text("add_item_tip"));
        parts.button("tag", new Area(283, y, 48, 20), text("add_tag"), false, () -> open(new RouteItemsPage(world, draft, true))).tip(text("add_tag_tip"));
        parts.button("everything", new Area(334, y, 64, 20), text("all"), everything, draft::everything).tip(text("all_tip"));
    }

    /** The two chests with the way between them. */
    private void preview(MenuParts parts) {
        GlobalPos source = draft.ends(true).isEmpty() ? null : draft.ends(true).getFirst().pos();
        GlobalPos target = draft.ends(false).isEmpty() ? null : draft.ends(false).getFirst().pos();
        Component far = source == null || target == null || !source.dimension().equals(target.dimension()) ? Component.empty()
                : text("far", Math.round(Math.sqrt(source.pos().distSqr(target.pos()))));
        parts.add("preview", PREVIEW, (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
            float middle = at.x() + at.w() / 2F;
            ItemStack from = draft.any ? new ItemStack(Items.CHEST) : block(source);
            ItemStack to = block(target);
            if (!from.isEmpty()) {
                draw.item(from, middle - 11, at.y() + 13, 16);
            }
            draw.line(middle - 1, at.y() + 15, middle + 11, at.y() + 34, 1.2F, HoloStyle.CYAN);
            draw.line(middle + 11, at.y() + 34, middle + 11, at.y() + 27, 1.2F, HoloStyle.CYAN);
            draw.line(middle + 11, at.y() + 34, middle + 5, at.y() + 31, 1.2F, HoloStyle.CYAN);
            if (!to.isEmpty()) {
                draw.item(to, middle + 11, at.y() + 44, 16);
            }
            draw.centered(far, middle, at.y() + 58, at.w() - 6, 0.8F, HoloStyle.MUTED);
        });
    }

    private static ItemStack block(@Nullable GlobalPos at) {
        if (at == null) {
            return ItemStack.EMPTY;
        }
        LogisticsPayloads.Chest chest = LogisticsPage.chest(at);
        ItemStack stack = chest == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.BLOCK.get(chest.block()));
        return stack.isEmpty() ? new ItemStack(Items.CHEST) : stack;
    }

    @Override
    public Action action() {
        String lacks = draft.lacks();
        Component lock = world.lock() != null ? world.lock() : lacks != null ? text("lacks_" + lacks) : null;
        return new Action(text(draft.old == null ? "save_new" : "save"), lock, this::save);
    }
}
