package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.item.ControllerItem;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.FilterSummary;
import com.wrights.logistics.StorageBoard;
import com.wrights.network.StoragePayloads;

/**
 * The tagged chests of one storage net and everything in them: a row for each chest on the left, the net's
 * items counted together on the right, and under those the chest that is picked. The server sends the net
 * when the page opens and again every second; every change is asked of the server and shows when it answers.
 */
final class StoragePage implements MenuPage {
    /** What the page needs from the game. A test gives it its own. */
    interface World {
        String itemName(ResourceLocation item);

        String blockName(ResourceLocation block);

        /** Why the Storage tool cannot be taken up now, or null. */
        @Nullable
        Component tagLock();

        /** Closes the menu with the Storage tool in hand. */
        void tagTool();

        /** Lights the chest up in the world and closes the menu. Returns why it cannot, or null. */
        @Nullable
        Component show(GlobalPos chest);

        long now();

        /** How much one click on minus or plus changes a count: more while Shift is held. */
        int step();
    }

    private static final Area LIST = new Area(24, 50, 210, 146);
    private static final Area GRID = new Area(250, 66, 200, 72);
    private static final Area PANEL = new Area(250, 142, 206, 78);
    private static final Area SEARCH = new Area(250, 49, 206, 14);
    private static final Area NAME = new Area(256, 146, 112, 14);
    private static final int ROW = 24;
    private static final int ROW_STEP = 26;
    private static final int CELL_W = 20;
    private static final int CELL_H = 18;
    private static final int COLUMNS = GRID.w() / CELL_W;
    static final int ASK_TICKS = 20;
    /** A second click on Remove tag counts for this long. */
    private static final long CONFIRM_MILLIS = 3000L;
    /** How many a request chest keeps of an item when it is first picked. */
    static final int WANT_START = 64;

    /** The net as the server last sent it, and the pages of its item totals that have come. */
    @Nullable
    private static StoragePayloads.PageView heard;
    private static final TreeMap<Integer, List<StorageBoard.Total>> PAGES = new TreeMap<>();

    private final Consumer<CustomPacketPayload> send;
    private final World world;
    private Optional<GlobalPos> port;
    /** The server picks the net; true until its first answer. */
    private boolean auto;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private EditBox search;
    @Nullable
    private EditBox name;
    @Nullable
    private GlobalPos chosen;
    /** The chest whose name is in the name field. */
    @Nullable
    private GlobalPos named;
    @Nullable
    private GlobalPos removing;
    private long removeUntil;
    /** The line of a request chest that minus and plus change, and the chest it belongs to. */
    @Nullable
    private ResourceLocation wantItem;
    @Nullable
    private GlobalPos wantFor;
    private boolean ordering;
    private String query = "";
    private int scroll;
    private int gridScroll;
    private int wait;

    /** @param port the placed port whose net to show, or null to let the server pick the player's nearest */
    StoragePage(Consumer<CustomPacketPayload> send, World world, @Nullable GlobalPos port) {
        this.send = send;
        this.world = world;
        this.port = Optional.ofNullable(port);
        this.auto = port == null;
    }

    static StoragePage live(@Nullable GlobalPos port) {
        return new StoragePage(PacketDistributor::sendToServer, new Live(), port);
    }

    /** The server's answer. */
    public static void hear(StoragePayloads.PageView view) {
        if (heard == null || !heard.port().equals(view.port())) {
            PAGES.clear();
        }
        heard = view;
        PAGES.put(view.page(), view.totals());
        PAGES.keySet().removeIf(page -> page >= view.pages());
    }

    static void forget() {
        heard = null;
        PAGES.clear();
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.jobs_title");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        forget();
        wait = 0;
        search = frame.field(SEARCH, Component.translatable("menu.wrights.search"), 32);
        search.setValue(query);
        search.setResponder(text -> {
            if (!text.equals(query)) {
                query = text;
                gridScroll = 0;
            }
        });
        name = frame.field(NAME, Component.translatable("menu.wrights.storage_name_hint"), ChestTag.MAX_NAME);
        name.visible = false;
        named = null;
    }

    @Override
    public void tick() {
        if (--wait > 0) {
            return;
        }
        wait = ASK_TICKS;
        send.accept(new StoragePayloads.PageAsk(port, auto, 0));
        StoragePayloads.PageView view = view();
        for (int page = 1; view != null && page < view.pages(); page++) {
            send.accept(new StoragePayloads.PageAsk(port, false, page));
        }
    }

    /** What the server sent of the net this page shows, or null while it has not answered. */
    @Nullable
    private StoragePayloads.PageView view() {
        if (heard != null && auto) {
            port = heard.port();
            auto = false;
        }
        return heard != null && heard.port().equals(port) ? heard : null;
    }

    @Override
    public void entered() {
        rename();
    }

    private void rename() {
        StorageBoard.Row row = row(view(), chosen);
        if (row != null && name != null && !name.getValue().strip().equals(row.name())) {
            send.accept(new StoragePayloads.PageRename(row.pos(), name.getValue().strip()));
        }
    }

    @Nullable
    private static StorageBoard.Row row(@Nullable StoragePayloads.PageView view, @Nullable GlobalPos pos) {
        if (view != null && pos != null) {
            for (StorageBoard.Row row : view.rows()) {
                if (row.pos().equals(pos)) {
                    return row;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        JobsPage.tabs(parts, JobsPage.Tab.STORAGE, frame);
        StoragePayloads.PageView view = view();
        StorageBoard.Row picked = row(view, chosen);
        field(picked);
        if (view == null) {
            parts.centered(new Area(100, 120, 280, 10), Component.translatable("menu.wrights.storage_asking"), 1F, HoloStyle.MUTED);
            return;
        }
        heading(parts, view);
        chests(parts, view, picked);
        under(parts);
        totals(parts, view, picked);
        panel(parts, picked);
        noRoom(parts, view);
    }

    /** Shows the name field for the picked chest, with its name in it when another chest was picked. */
    private void field(@Nullable StorageBoard.Row picked) {
        if (name == null) {
            return;
        }
        name.visible = picked != null;
        name.active = picked != null;
        GlobalPos now = picked == null ? null : picked.pos();
        if (now != null && !now.equals(named)) {
            name.setValue(picked.name());
            name.moveCursorToStart(false);
        }
        named = now;
    }

    private void heading(MenuParts parts, StoragePayloads.PageView view) {
        Component net = view.port().isPresent()
                ? Component.translatable("menu.wrights.storage_net_port", coords(view.port().get()))
                : Component.translatable("menu.wrights.storage_net_personal");
        List<Optional<GlobalPos>> nets = nets(view);
        boolean more = nets.size() > 1;
        parts.text(new Area(24, 38, more ? 168 : 210, 9), Component.translatable("menu.wrights.storage_chests", view.rows().size(), net), 0.9F, HoloStyle.LIGHT_CYAN);
        if (more) {
            parts.button("net", new Area(196, 35, 38, 13), Component.translatable("menu.wrights.storage_next_net"), false, () -> {
                port = nets.get((nets.indexOf(port) + 1) % nets.size());
                chosen = null;
                scroll = 0;
                gridScroll = 0;
                forget();
                wait = 0;
            }).tip(Component.translatable("menu.wrights.storage_next_net_tip", nets.size()));
        }
        parts.text(new Area(250, 38, 100, 9), Component.translatable("menu.wrights.storage_everything"), 0.9F, HoloStyle.LIGHT_CYAN);
        if (view.wrights() > 0) {
            Component carrying = Component.translatable("menu.wrights.storage_carrying", view.carrying(), view.wrights());
            parts.add("text", new Area(354, 38, 102, 9), (draw, at, hover) -> {
                float wide = Math.min(at.w(), draw.font.width(carrying) * 0.9F);
                draw.text(carrying, at.x() + at.w() - wide, at.y(), wide, 0.9F, view.carrying() > 0 ? MenuParts.GOOD : HoloStyle.MUTED);
            });
        }
    }

    /** The nets the player can look at: each port with tagged chests, and the personal net when it has any. */
    private static List<Optional<GlobalPos>> nets(StoragePayloads.PageView view) {
        List<Optional<GlobalPos>> nets = new ArrayList<>();
        view.nets().forEach(at -> nets.add(Optional.of(at)));
        if (view.personal() || nets.isEmpty() || view.port().isEmpty()) {
            nets.add(Optional.empty());
        }
        return nets;
    }

    private void chests(MenuParts parts, StoragePayloads.PageView view, @Nullable StorageBoard.Row picked) {
        List<StorageBoard.Row> rows = view.rows();
        if (rows.isEmpty()) {
            parts.wrapped(new Area(LIST.x() + 10, LIST.y() + 50, LIST.w() - 20, 40), Component.translatable("menu.wrights.storage_none"), 0.9F, HoloStyle.MUTED);
            return;
        }
        int content = rows.size() * ROW_STEP - (ROW_STEP - ROW);
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
        parts.scroll(LIST, content, scroll, ROW_STEP, value -> scroll = value);
        for (int i = scroll / ROW_STEP; i < rows.size() && i * ROW_STEP - scroll < LIST.h(); i++) {
            row(parts, rows.get(i), LIST.y() + i * ROW_STEP - scroll, picked != null && picked.pos().equals(rows.get(i).pos()));
        }
        parts.clip(null);
    }

    private void row(MenuParts parts, StorageBoard.Row row, int y, boolean on) {
        int x = LIST.x();
        int color = StorageTool.color(row.role());
        String id = row.pos().pos().toShortString();
        parts.add("chest/" + id, new Area(x, y, LIST.w() - 2, ROW), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM,
                    on ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
            draw.rect(at.x() + 1, at.y() + 1, 3, at.h() - 2, color);
            draw.icon(StorageTool.icon(row.role()) + "_c", at.x() + 6, at.y() + 3, 22, 18, on ? 1.3F : 1F);
            draw.text(draw.cut(rowName(row), 104, 0.9F), at.x() + 30, at.y() + 3, 104, 0.9F, HoloStyle.TEXT);
            Component role = Component.translatable(StorageTool.nameKey(row.role()));
            float wide = draw.text(role, at.x() + 30, at.y() + 14, 44, 0.75F, color);
            String what = summary(row);
            if (what != null) {
                draw.text(draw.cut(what, 100 - wide, 0.75F), at.x() + 34 + wide, at.y() + 14, 100 - wide, 0.75F, HoloStyle.MUTED);
            }
        }).click(() -> {
            chosen = row.pos();
            removing = null;
        });
        if (ordering) {
            parts.button("lower/" + id, new Area(x + 140, y + 5, 14, 14), Component.literal("-"), false,
                    () -> send.accept(new StoragePayloads.PageSet(row.pos(), StoragePayloads.PageSet.PRIORITY, row.priority() - 1))).onTop()
                    .tip(Component.translatable("menu.wrights.storage_priority_tip"));
            parts.centered(new Area(x + 156, y + 8, 34, 9), Component.literal(Integer.toString(row.priority())), 1F, HoloStyle.TEXT);
            parts.button("higher/" + id, new Area(x + 192, y + 5, 14, 14), Component.literal("+"), false,
                    () -> send.accept(new StoragePayloads.PageSet(row.pos(), StoragePayloads.PageSet.PRIORITY, row.priority() + 1))).onTop()
                    .tip(Component.translatable("menu.wrights.storage_priority_tip"));
            return;
        }
        int fill = !row.reachable() ? HoloStyle.MUTED : row.crowded() ? MenuParts.BAD : color;
        parts.add("fill/" + id, new Area(x + 138, y + 8, 36, 8), (draw, at, hover) -> draw.bar(at.x(), at.y(), at.w(), at.h(), StorageBoard.SEGMENTS,
                row.segments() / (float) StorageBoard.SEGMENTS, fill))
                .tip(Component.translatable(!row.reachable() ? "menu.wrights.storage_far" : row.crowded() ? "menu.wrights.storage_full_tip" : "menu.wrights.storage_fill_tip",
                        row.used(), row.slots()));
        parts.button("show/" + id, new Area(x + 178, y + 5, 28, 14), Component.translatable("menu.wrights.storage_show"), false, () -> show(row.pos())).onTop()
                .tip(Component.translatable("menu.wrights.storage_show_tip", coords(row.pos())));
    }

    private void show(GlobalPos chest) {
        Component why = world.show(chest);
        if (why != null && frame != null) {
            frame.say(why);
        }
    }

    static String coords(GlobalPos at) {
        return at.pos().getX() + ", " + at.pos().getY() + ", " + at.pos().getZ();
    }

    /** The name the player gave the chest, or else the name of its block. */
    String rowName(StorageBoard.Row row) {
        if (!row.name().isEmpty()) {
            return row.name();
        }
        return world.blockName(row.block());
    }

    /** What the chest is for in a few words, or null for a role that needs none. */
    @Nullable
    private String summary(StorageBoard.Row row) {
        FilterSummary.Summary summary = FilterSummary.of(row.role(), row.filter(), world::itemName, tag -> "#" + tag.getPath());
        return summary.kind() == FilterSummary.Kind.NONE ? null
                : summary.text(Component.translatable("hud.wrights.storage_anything").getString(), Component.translatable("hud.wrights.storage_nothing").getString());
    }

    private void under(MenuParts parts) {
        parts.button("tag", new Area(24, 200, 100, 16), Component.translatable("menu.wrights.storage_tag"), false, world::tagTool)
                .lock(world.tagLock()).tip(Component.translatable("menu.wrights.storage_tag_tip"));
        parts.button("priority", new Area(128, 200, 64, 16), Component.translatable("menu.wrights.storage_priority"), ordering, () -> ordering = !ordering)
                .tip(Component.translatable("menu.wrights.storage_priority_tip"));
    }

    // ------------------------------------------------------------------ everything you have

    /** The kinds that have come from the server so far, the most first, that match what is searched for. */
    List<StorageBoard.Total> found() {
        String wanted = query.strip().toLowerCase(Locale.ROOT);
        List<StorageBoard.Total> found = new ArrayList<>();
        for (List<StorageBoard.Total> page : PAGES.values()) {
            for (StorageBoard.Total total : page) {
                if (wanted.isEmpty() || world.itemName(total.item()).toLowerCase(Locale.ROOT).contains(wanted) || total.item().getPath().contains(wanted)) {
                    found.add(total);
                }
            }
        }
        return found;
    }

    private void totals(MenuParts parts, StoragePayloads.PageView view, @Nullable StorageBoard.Row picked) {
        List<StorageBoard.Total> found = found();
        if (found.isEmpty()) {
            parts.centered(new Area(GRID.x(), GRID.y() + 30, GRID.w(), 10),
                    Component.translatable(query.isBlank() ? "menu.wrights.storage_empty" : "menu.wrights.storage_no_match"), 0.9F, HoloStyle.MUTED);
            return;
        }
        boolean picking = picked != null && picked.role() == ChestRole.STORAGE && picked.filter().mode() == ChestFilter.Mode.PICK;
        int lines = (found.size() + COLUMNS - 1) / COLUMNS;
        int content = lines * CELL_H;
        gridScroll = Mth.clamp(gridScroll, 0, Math.max(0, content - GRID.h()));
        parts.scroll(GRID, content, gridScroll, CELL_H, value -> gridScroll = value);
        for (int i = gridScroll / CELL_H * COLUMNS; i < found.size() && i / COLUMNS * CELL_H - gridScroll < GRID.h(); i++) {
            StorageBoard.Total total = found.get(i);
            boolean requesting = picked != null && picked.role() == ChestRole.REQUEST;
            boolean on = picking ? picked.filter().items().contains(total.item()) : requesting && picked.filter().wanted().containsKey(total.item());
            Area cell = new Area(GRID.x() + i % COLUMNS * CELL_W, GRID.y() + i / COLUMNS * CELL_H - gridScroll, CELL_W - 1, CELL_H - 1);
            String itemName = world.itemName(total.item());
            Component tip = picking
                    ? Component.translatable(on ? "menu.wrights.storage_item_drop" : "menu.wrights.storage_item_add", itemName, WrightsUi.count(total.count()), rowName(picked))
                    : requesting ? Component.translatable(on ? "menu.wrights.storage_want_pick" : "menu.wrights.storage_want_add", itemName, WrightsUi.count(total.count()), rowName(picked))
                    : Component.translatable("menu.wrights.storage_item_tip", itemName, WrightsUi.count(total.count()));
            MenuParts.Part part = parts.add("total/" + total.item(), cell, (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM,
                        on ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
                draw.item(new ItemStack(BuiltInRegistries.ITEM.get(total.item())), at.x() + at.w() / 2F, at.y() + 7, 12);
                Component count = Component.literal(shortCount(total.count()));
                MenuParts.overItems(draw, () -> {
                    float wide = Math.min(at.w() - 2, draw.font.width(count) * 0.6F);
                    draw.text(count, at.x() + at.w() - 1 - wide, at.y() + at.h() - 6, wide, 0.6F, HoloStyle.TEXT);
                });
            }).tip(tip);
            if (picking) {
                part.click(() -> send.accept(new StoragePayloads.PageToggle(picked.pos(), total.item())));
            } else if (requesting) {
                part.click(() -> {
                    wantFor = picked.pos();
                    wantItem = total.item();
                    if (!on) {
                        send.accept(new StoragePayloads.PageWant(picked.pos(), total.item(), WANT_START));
                    }
                });
            }
        }
        parts.clip(null);
    }

    /** A count in the little room of a grid cell: 950, 1.2k, 38k, 1.5M. */
    static String shortCount(long count) {
        if (count < 1000) {
            return Long.toString(count);
        }
        if (count < 10_000) {
            return String.format(Locale.ROOT, "%.1fk", Math.floor(count / 100.0) / 10.0);
        }
        if (count < 1_000_000) {
            return count / 1000 + "k";
        }
        return String.format(Locale.ROOT, "%.1fM", Math.floor(count / 100_000.0) / 10.0);
    }

    // ------------------------------------------------------------------ the picked chest

    private void panel(MenuParts parts, @Nullable StorageBoard.Row row) {
        parts.panel(PANEL, HoloStyle.INNER_EDGE);
        if (row == null) {
            parts.wrapped(new Area(PANEL.x() + 16, PANEL.y() + 28, PANEL.w() - 32, 30), Component.translatable("menu.wrights.storage_pick_chest"), 0.9F, HoloStyle.MUTED);
            return;
        }
        int x = PANEL.x() + 6;
        parts.button("rename", new Area(NAME.x() + NAME.w() + 2, NAME.y(), 26, 14), Component.translatable("menu.wrights.storage_rename"), false, this::rename)
                .tip(Component.translatable("menu.wrights.storage_rename_tip"));
        parts.text(new Area(x + 144, NAME.y() + 3, 52, 9), Component.translatable(StorageTool.nameKey(row.role())), 0.9F, StorageTool.color(row.role()));
        if (row.role() == ChestRole.STORAGE) {
            parts.text(new Area(x, PANEL.y() + 25, 36, 9), Component.translatable("menu.wrights.storage_takes"), 0.9F, HoloStyle.LIGHT_CYAN);
            ChestFilter.Mode[] modes = {ChestFilter.Mode.REMEMBER, ChestFilter.Mode.PICK, ChestFilter.Mode.ANY};
            parts.choice("takes", new Area(x + 38, PANEL.y() + 22, 158, 14), List.of(modes).indexOf(row.filter().mode()),
                    index -> send.accept(StoragePayloads.PageSet.mode(row.pos(), modes[index])),
                    Component.translatable("menu.wrights.storage_mode_remember"), Component.translatable("menu.wrights.storage_mode_pick"),
                    Component.translatable("menu.wrights.storage_mode_any"));
        }
        if (row.role() == ChestRole.REQUEST) {
            request(parts, row, x);
        }
        boolean lined = row.role() == ChestRole.STORAGE || row.role() == ChestRole.REQUEST;
        parts.wrapped(new Area(x, PANEL.y() + (lined ? 40 : 24), 196, lined ? 16 : 32),
                Component.translatable(helpKey(row)), 0.75F, HoloStyle.MUTED);
        parts.button("show", new Area(x, PANEL.y() + 58, 96, 16), Component.translatable("menu.wrights.storage_show_world"), false, () -> show(row.pos()))
                .tip(Component.translatable("menu.wrights.storage_show_tip", coords(row.pos())));
        boolean armed = row.pos().equals(removing) && world.now() < removeUntil;
        if (StorageBoard.fixedRole(row.block()) != null) {
            // One of the mod's own chests: its tag stays for as long as the chest stands.
            parts.button("remove", new Area(x + 100, PANEL.y() + 58, 96, 16), Component.translatable("menu.wrights.storage_remove"), false, () -> { })
                    .lock(Component.translatable("commands.wrights.storage.role_fixed"));
            return;
        }
        parts.button("remove", new Area(x + 100, PANEL.y() + 58, 96, 16), Component.translatable(armed ? "menu.wrights.storage_remove_sure" : "menu.wrights.storage_remove"), armed, () -> {
            if (armed) {
                send.accept(new StoragePayloads.PageSet(row.pos(), StoragePayloads.PageSet.REMOVE, 0));
                removing = null;
                chosen = null;
            } else {
                removing = row.pos();
                removeUntil = world.now() + CONFIRM_MILLIS;
            }
        }).tip(Component.translatable("menu.wrights.storage_remove_tip"));
    }

    /** The line of a request chest that minus and plus change: the one last clicked, else its first. Null when it keeps nothing yet. */
    @Nullable
    private ResourceLocation wanting(StorageBoard.Row row) {
        var wanted = row.filter().wanted();
        if (row.pos().equals(wantFor) && wantItem != null && wanted.containsKey(wantItem)) {
            return wantItem;
        }
        return wanted.isEmpty() ? null : wanted.keySet().iterator().next();
    }

    private void request(MenuParts parts, StorageBoard.Row row, int x) {
        int y = PANEL.y() + 22;
        parts.text(new Area(x, y + 3, 36, 9), Component.translatable("menu.wrights.storage_keeps"), 0.9F, HoloStyle.LIGHT_CYAN);
        ResourceLocation item = wanting(row);
        if (item == null) {
            parts.text(new Area(x + 38, y + 3, 158, 9), Component.translatable("menu.wrights.storage_keeps_nothing"), 0.9F, HoloStyle.MUTED);
            return;
        }
        var wanted = row.filter().wanted();
        int count = wanted.get(item);
        String itemName = world.itemName(item);
        MenuParts.Part line = parts.add("want", new Area(x + 38, y, 90, 14), (draw, at, hover) -> {
            draw.item(new ItemStack(BuiltInRegistries.ITEM.get(item)), at.x() + 7, at.y() + 7, 12);
            draw.text(draw.cut(itemName, 74, 0.9F), at.x() + 16, at.y() + 3, 74, 0.9F, hover && wanted.size() > 1 ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT);
        }).tip(Component.translatable(wanted.size() > 1 ? "menu.wrights.storage_want_next_tip" : "menu.wrights.storage_want_tip", itemName, WrightsUi.count(count), wanted.size()));
        if (wanted.size() > 1) {
            line.click(() -> {
                List<ResourceLocation> all = new ArrayList<>(wanted.keySet());
                wantFor = row.pos();
                wantItem = all.get((all.indexOf(item) + 1) % all.size());
            });
        }
        parts.button("fewer", new Area(x + 130, y, 14, 14), Component.literal("-"), false,
                () -> send.accept(new StoragePayloads.PageWant(row.pos(), item, Math.max(0, count - world.step()))))
                .tip(Component.translatable("menu.wrights.storage_want_fewer_tip"));
        parts.centered(new Area(x + 146, y + 3, 34, 9), Component.literal(WrightsUi.count(count)), 0.9F, HoloStyle.TEXT);
        parts.button("more", new Area(x + 182, y, 14, 14), Component.literal("+"), false,
                () -> send.accept(new StoragePayloads.PageWant(row.pos(), item, Math.min(StoragePayloads.MAX_COUNT, count + world.step()))))
                .tip(Component.translatable("menu.wrights.storage_want_more_tip"));
    }

    private static String helpKey(StorageBoard.Row row) {
        if (row.role() != ChestRole.STORAGE) {
            return "menu.wrights.storage_help_" + row.role().id();
        }
        return switch (row.filter().mode()) {
            case REMEMBER -> "menu.wrights.storage_help_remember";
            case PICK -> "menu.wrights.storage_help_pick";
            case ANY -> "menu.wrights.storage_help_any";
        };
    }

    private void noRoom(MenuParts parts, StoragePayloads.PageView view) {
        if (view.noRoom().isEmpty()) {
            return;
        }
        StorageBoard.Stuck first = view.noRoom().getFirst();
        Component line = Component.translatable(view.noRoom().size() > 1 ? "menu.wrights.storage_no_room_more" : "menu.wrights.storage_no_room",
                world.itemName(first.item()), WrightsUi.count(first.count()), view.noRoom().size() - 1);
        StringBuilder all = new StringBuilder();
        for (StorageBoard.Stuck stuck : view.noRoom()) {
            all.append(all.isEmpty() ? "" : ", ").append(world.itemName(stuck.item())).append(' ').append(WrightsUi.count(stuck.count()));
        }
        parts.text(new Area(116, 234, 340, 9), line, 0.85F, MenuParts.BAD).tip(Component.translatable("menu.wrights.storage_no_room_tip", all.toString()));
    }

    /** The game itself. */
    private static final class Live implements World {
        @Override
        public String itemName(ResourceLocation item) {
            return StorageTool.itemName(item);
        }

        @Override
        public String blockName(ResourceLocation block) {
            var found = BuiltInRegistries.BLOCK.get(block);
            return found == Blocks.AIR ? Component.translatable("menu.wrights.storage_chest").getString() : found.getName().getString();
        }

        @Override
        public int step() {
            return net.minecraft.client.gui.screens.Screen.hasShiftDown() ? 16 : 1;
        }

        @Override
        public Component tagLock() {
            Minecraft minecraft = Minecraft.getInstance();
            if (StorageTool.lockedKey() != null) {
                return Component.translatable(StorageTool.lockedKey());
            }
            return minecraft.player != null && ControllerItem.isHeld(minecraft.player) ? null : Component.translatable("menu.wrights.controller_needed");
        }

        @Override
        public void tagTool() {
            Minecraft.getInstance().setScreen(null);
            WrightsClientState.enterStorage();
        }

        @Override
        public Component show(GlobalPos chest) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || !minecraft.level.dimension().equals(chest.dimension())) {
                return Component.translatable("menu.wrights.storage_elsewhere");
            }
            WrightsClientState.highlightPortChest(chest.pos());
            minecraft.setScreen(null);
            return null;
        }

        @Override
        public long now() {
            return net.minecraft.Util.getMillis();
        }
    }
}
