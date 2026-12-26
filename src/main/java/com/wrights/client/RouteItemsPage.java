package com.wrights.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.TagChoices;
import com.wrights.network.StoragePayloads;

/** What a route carries: items and item tags are picked in the grid, those the chests hold first, and what is picked stands beside it. */
final class RouteItemsPage implements MenuPage {
    private static final Area SEARCH = new Area(24, 34, 150, 18);
    private static final int CELL = 21;
    private static final Area GRID = new Area(24, 56, 13 * CELL, 8 * CELL);
    private static final Area PICKED = new Area(310, 56, 140, 166);
    private static final int ROW = 22;

    private final RoutineWorld world;
    private final RouteDraft draft;
    private final boolean tags;
    @Nullable
    private MenuFrame frame;
    /** The item whose tags are offered. */
    @Nullable
    private ResourceLocation tagOf;
    private String query = "";
    private int page;
    private int scroll;
    private boolean asked;
    /** The kinds shown, for that search and that many known to lie in chests. */
    private List<ResourceLocation> shown = List.of();
    private String shownFor = "\0";
    private int shownWith = -1;
    private Map<ResourceLocation, Long> counts = Map.of();
    private final Map<ResourceLocation, String> names = new java.util.HashMap<>();

    /** @param tags an item is clicked to choose one of its item tags */
    RouteItemsPage(RoutineWorld world, RouteDraft draft, boolean tags) {
        this.world = world;
        this.draft = draft;
        this.tags = tags;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.route_what_title");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        EditBox search = frame.field(SEARCH, Component.translatable("menu.wrights.search"), 32);
        search.setValue(query);
        search.setResponder(typed -> {
            if (!typed.equals(query)) {
                query = typed;
                page = 0;
            }
        });
    }

    @Override
    public void tick() {
        if (!asked) {
            // What the chests hold comes first in the grid.
            asked = true;
            world.send(new StoragePayloads.PageAsk(Optional.of(draft.home), false, 0));
        }
    }

    @Override
    public Component backLabel() {
        return Component.translatable("menu.wrights.storage_pick_done");
    }

    private List<ResourceLocation> kinds() {
        Map<ResourceLocation, Long> held = StoragePage.totals();
        String wanted = query.strip().toLowerCase(Locale.ROOT);
        if (wanted.equals(shownFor) && held.size() == shownWith) {
            return shown;
        }
        Map<ResourceLocation, Boolean> found = new LinkedHashMap<>();
        held.keySet().forEach(item -> add(found, item, wanted));
        BuiltInRegistries.ITEM.keySet().forEach(item -> add(found, item, wanted));
        shown = new ArrayList<>(found.keySet());
        shownFor = wanted;
        shownWith = held.size();
        counts = held;
        return shown;
    }

    private void add(Map<ResourceLocation, Boolean> found, ResourceLocation item, String wanted) {
        if (BuiltInRegistries.ITEM.get(item) != Items.AIR
                && (wanted.isEmpty() || item.getPath().contains(wanted) || names.computeIfAbsent(item, id -> StorageTool.itemName(id).toLowerCase(Locale.ROOT)).contains(wanted))) {
            found.put(item, true);
        }
    }

    @Override
    public void parts(MenuParts parts) {
        picked(parts);
        if (tagOf != null) {
            tagsOf(parts, tagOf);
            return;
        }
        List<ResourceLocation> kinds = kinds();
        int columns = GRID.w() / CELL;
        int each = columns * (GRID.h() / CELL);
        int pages = Math.max(1, Math.ceilDiv(kinds.size(), each));
        page = Mth.clamp(page, 0, pages - 1);
        parts.button("page/back", new Area(204, 33, 20, 20), Component.literal("<"), false, () -> page--).lock(page == 0 ? Component.translatable("menu.wrights.storage_first_page") : null);
        parts.centered(new Area(226, 39, 48, 9), Component.translatable("menu.wrights.storage_page", page + 1, pages), 0.9F, HoloStyle.TEXT);
        parts.button("page/next", new Area(276, 33, 20, 20), Component.literal(">"), false, () -> page++).lock(page == pages - 1 ? Component.translatable("menu.wrights.storage_last_page") : null);
        if (kinds.isEmpty()) {
            parts.centered(new Area(GRID.x(), GRID.y() + 60, GRID.w(), 10), Component.translatable("menu.wrights.storage_no_match"), 0.9F, HoloStyle.MUTED);
            return;
        }
        parts.scroll(GRID, pages * GRID.h(), page * GRID.h(), GRID.h(), value -> page = Math.round(value / (float) GRID.h()));
        for (int i = 0; i < each && page * each + i < kinds.size(); i++) {
            item(parts, kinds.get(page * each + i), new Area(GRID.x() + i % columns * CELL, GRID.y() + i / columns * CELL, CELL - 1, CELL - 1));
        }
        parts.clip(null);
    }

    private void item(MenuParts parts, ResourceLocation item, Area cell) {
        ChestFilter.Rule rule = ChestFilter.Rule.take(item);
        boolean on = !tags && draft.has(rule);
        long count = counts.getOrDefault(item, 0L);
        String name = StorageTool.itemName(item);
        Component tip = Component.translatable(tags ? "menu.wrights.storage_item_tags" : on ? "menu.wrights.route_item_drop" : "menu.wrights.route_item_add", name);
        parts.add("item/" + item, cell, (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM,
                    on ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
            draw.item(new ItemStack(BuiltInRegistries.ITEM.get(item)), at.x() + at.w() / 2F, at.y() + (count > 0 ? 8 : 10), 13);
            if (count > 0) {
                Component many = Component.literal(StoragePage.shortCount(count));
                MenuParts.overItems(draw, () -> {
                    float wide = Math.min(at.w() - 2, draw.font.width(many) * 0.6F);
                    draw.text(many, at.x() + at.w() - 1 - wide, at.y() + at.h() - 6, wide, 0.6F, HoloStyle.TEXT);
                });
            }
        }).click(() -> {
            if (tags) {
                tagOf = item;
            } else {
                draft.toggle(rule);
            }
        }).tip(tip).lock(!tags && !on && draft.what.size() >= HaulRoute.MAX_WHAT ? full() : null);
    }

    private static Component full() {
        return Component.translatable("menu.wrights.route_what_full", HaulRoute.MAX_WHAT);
    }

    /** The item tags of the item that was clicked. */
    private void tagsOf(MenuParts parts, ResourceLocation item) {
        parts.button("tags/back", new Area(204, 33, 92, 20), Component.translatable("menu.wrights.route_other_item"), false, () -> tagOf = null);
        List<TagChoices.Choice> offered = StorageTool.tagsOf(item);
        if (offered.isEmpty()) {
            parts.wrapped(new Area(34, 110, 240, 40), Component.translatable("menu.wrights.storage_no_tags", StorageTool.itemName(item)), 0.9F, HoloStyle.MUTED);
            return;
        }
        for (int i = 0; i < offered.size() && i < TagChoices.MOST; i++) {
            TagChoices.Choice choice = offered.get(i);
            ChestFilter.Rule rule = ChestFilter.Rule.takeTag(choice.tag());
            parts.button("tag/" + choice.tag(), new Area(GRID.x(), GRID.y() + i * 24, GRID.w(), 20), Component.translatable("menu.wrights.rule_all_count", StorageTool.tagName(choice.tag()), choice.count()),
                    draft.has(rule), () -> draft.toggle(rule)).lock(!draft.has(rule) && draft.what.size() >= HaulRoute.MAX_WHAT ? full() : null);
        }
    }

    /** What is picked so far. A click on x takes it away. */
    private void picked(MenuParts parts) {
        parts.text(new Area(PICKED.x(), 39, PICKED.w(), 9), Component.translatable(draft.what.isEmpty() ? "menu.wrights.route_picked_none" : "menu.wrights.route_picked", draft.what.size(), HaulRoute.MAX_WHAT),
                0.9F, HoloStyle.LIGHT_CYAN);
        if (draft.what.isEmpty()) {
            return;
        }
        List<ChestFilter.Rule> rules = List.copyOf(draft.what);
        int content = rules.size() * ROW - 2;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - PICKED.h()));
        parts.scroll(PICKED, content, scroll, ROW, value -> scroll = value);
        for (int i = 0; i < rules.size(); i++) {
            ChestFilter.Rule rule = rules.get(i);
            int y = PICKED.y() + i * ROW - scroll;
            Component name = rule.tag() ? Component.translatable("menu.wrights.rule_all", StorageTool.tagName(rule.id())) : Component.literal(StorageTool.itemName(rule.id()));
            parts.add("line/" + i, new Area(PICKED.x(), y, PICKED.w() - 24, 20), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
                draw.item(StorageTool.ruleIcon(rule), at.x() + 10, at.y() + 10, 14);
                draw.text(draw.cut(name.getString(), at.w() - 24, 0.9F), at.x() + 20, at.y() + 6, at.w() - 24, 0.9F, HoloStyle.TEXT);
            }).tip(name);
            parts.button("drop/" + i, new Area(PICKED.x() + PICKED.w() - 22, y, 20, 20), Component.literal("x"), false, () -> draft.toggle(rule)).tip(Component.translatable("menu.wrights.rule_drop_tip", name));
        }
        parts.clip(null);
    }
}
