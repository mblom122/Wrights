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
import com.wrights.logistics.FilterRules;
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

        /** A text of the game by its key, as a string. */
        default String say(String key, Object... args) {
            return Component.translatable(key, args).getString();
        }

        /** A readable name for an item tag in small letters: "ingots". */
        default String tagName(ResourceLocation tag) {
            return com.wrights.logistics.TagChoices.nameFromId(tag);
        }

        /** The items in an item tag. */
        default java.util.Set<ResourceLocation> tagItems(ResourceLocation tag) {
            return java.util.Set.of();
        }

        /** The item tags to offer for an item, the most useful first. */
        default List<com.wrights.logistics.TagChoices.Choice> tagsOf(ResourceLocation item) {
            return List.of();
        }
    }

    /** A row of the rule list, and the room at its foot for the tags of the picked rule. */
    private static final int RULE_STEP = 18;
    private static final int TAG_ROOM = 32;
    /** How many names a line of plain words writes out before the rest are counted. */
    static final int NAMED = 3;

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
    /** The list on the left shows the rules of the picked chest and not the chests. */
    private boolean ruling;
    /** A click on an item in the grid makes a "Not" rule at the top, not a "Take" rule at the bottom. */
    private boolean notting;
    /** The rule whose tags are offered. */
    @Nullable
    private ChestFilter.Rule ruleSel;
    private int ruleScroll;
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

    /** What the server last sent, or null. */
    @Nullable
    static StoragePayloads.PageView heard() {
        return heard;
    }

    static void forget() {
        heard = null;
        PAGES.clear();
    }

    @Override
    public Component title() {
        return RoutineTabs.title();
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
        RoutineTabs.add(parts, RoutineTabs.STORAGE, frame);
        StoragePayloads.PageView view = view();
        StorageBoard.Row picked = row(view, chosen);
        field(picked);
        if (view == null) {
            parts.centered(new Area(100, 120, 280, 10), Component.translatable("menu.wrights.storage_asking"), 1F, HoloStyle.MUTED);
            return;
        }
        if (ruling && !ruled(picked)) {
            ruling = false;
        }
        heading(parts, view);
        if (ruling) {
            rules(parts, picked);
        } else {
            chests(parts, view, picked);
            under(parts);
        }
        totals(parts, view, picked);
        panel(parts, picked);
        if (!held(parts, view) && !noRoom(parts, view)) {
            waiting(parts, view);
        }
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
        boolean more = nets.size() > 1 && !ruling;
        StorageBoard.Row shown = ruling ? row(view, chosen) : null;
        MenuParts.Part title = parts.text(new Area(24, 38, more ? 168 : 210, 9), shown != null ? Component.translatable("menu.wrights.rules_of", rowName(shown))
                : Component.translatable("menu.wrights.storage_chests", view.rows().size(), net), 0.9F, HoloStyle.LIGHT_CYAN);
        if (view.sharing() > 0 && !ruling) {
            title.tip(Component.translatable(view.sharing() == 1 ? "menu.wrights.storage_shares_one" : "menu.wrights.storage_shares", view.sharing()));
        }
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
        // The owner's digital storage network is the first row of a placed port's net, above its chests.
        int first = view.digital().isPresent() ? 1 : 0;
        if (rows.isEmpty() && first == 0) {
            parts.wrapped(new Area(LIST.x() + 10, LIST.y() + 50, LIST.w() - 20, 40), Component.translatable("menu.wrights.storage_none"), 0.9F, HoloStyle.MUTED);
            return;
        }
        int count = rows.size() + first;
        int content = count * ROW_STEP - (ROW_STEP - ROW);
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
        parts.scroll(LIST, content, scroll, ROW_STEP, value -> scroll = value);
        for (int i = scroll / ROW_STEP; i < count && i * ROW_STEP - scroll < LIST.h(); i++) {
            int y = LIST.y() + i * ROW_STEP - scroll;
            if (i < first) {
                digital(parts, view.port().orElse(null), view.digital().get(), y);
            } else {
                row(parts, rows.get(i - first), y, picked != null && picked.pos().equals(rows.get(i - first).pos()));
            }
        }
        parts.clip(null);
    }

    /** The row of the digital storage network: what it is, whether hauling uses it, a switch, and its priority while it is on. */
    private void digital(MenuParts parts, @Nullable GlobalPos port, StorageBoard.Digital digital, int y) {
        int x = LIST.x();
        // Carrying to it is one thing, and whether the port may use it at all is another: that is ticked in the hangar.
        boolean on = digital.on() && digital.ticked();
        Component state = Component.translatable(!digital.ticked() ? "menu.wrights.storage_digital_unticked" : !on ? "menu.wrights.storage_digital_off" : digital.reachable() ? "menu.wrights.storage_digital_on" : "menu.wrights.storage_digital_far");
        int stateColor = !on ? HoloStyle.MUTED : digital.reachable() ? MenuParts.GOOD : MenuParts.BAD;
        parts.add("digital", new Area(x, y, LIST.w() - 2, ROW), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, on ? HoloStyle.CYAN : HoloStyle.INNER_EDGE);
            draw.rect(at.x() + 1, at.y() + 1, 3, at.h() - 2, HoloStyle.CYAN);
            draw.text(draw.cut(world.blockName(digital.block()), 96, 0.9F), at.x() + 8, at.y() + 3, 96, 0.9F, HoloStyle.TEXT);
            draw.text(state, at.x() + 8, at.y() + 14, 96, 0.75F, stateColor);
        }).tip(Component.translatable("menu.wrights.storage_digital_tip", coords(digital.pos())));
        if (port == null) {
            return;
        }
        parts.button("digital/switch", new Area(x + 108, y + 5, 28, 14), Component.translatable(on ? "menu.wrights.storage_digital_is_on" : "menu.wrights.storage_digital_is_off"), on,
                () -> send.accept(new StoragePayloads.PageDigital(port, StoragePayloads.PageDigital.SWITCH, on ? 0 : 1))).onTop()
                .tip(Component.translatable(on ? "menu.wrights.storage_digital_turn_off_tip" : "menu.wrights.storage_digital_turn_on_tip"))
                .lock(digital.ticked() ? null : Component.translatable("menu.wrights.storage_digital_unticked_tip"));
        if (!on) {
            return;
        }
        parts.button("digital/lower", new Area(x + 140, y + 5, 14, 14), Component.literal("-"), false,
                () -> send.accept(new StoragePayloads.PageDigital(port, StoragePayloads.PageDigital.PRIORITY, digital.priority() - 1))).onTop()
                .tip(Component.translatable("menu.wrights.storage_digital_priority_tip"));
        parts.centered(new Area(x + 156, y + 8, 34, 9), Component.literal(Integer.toString(digital.priority())), 1F, HoloStyle.TEXT);
        parts.button("digital/higher", new Area(x + 192, y + 5, 14, 14), Component.literal("+"), false,
                () -> send.accept(new StoragePayloads.PageDigital(port, StoragePayloads.PageDigital.PRIORITY, digital.priority() + 1))).onTop()
                .tip(Component.translatable("menu.wrights.storage_digital_priority_tip"));
    }

    private void row(MenuParts parts, StorageBoard.Row row, int y, boolean on) {
        int x = LIST.x();
        int color = StorageTool.color(row.role());
        String id = row.pos().pos().toShortString();
        StoragePayloads.WaitView waits = StorageTool.waiting(row.pos());
        parts.add("chest/" + id, new Area(x, y, LIST.w() - 2, ROW), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM,
                    on ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
            draw.rect(at.x() + 1, at.y() + 1, 3, at.h() - 2, color);
            draw.icon(StorageTool.icon(row.role()) + "_c", at.x() + 6, at.y() + 3, 22, 18, on ? 1.3F : 1F);
            draw.text(draw.cut(rowName(row), 104, 0.9F), at.x() + 30, at.y() + 3, 104, 0.9F, HoloStyle.TEXT);
            Component role = Component.translatable(StorageTool.nameKey(row.role()));
            float wide = draw.text(role, at.x() + 30, at.y() + 14, 44, 0.75F, color);
            // A chest the digital storage sees says so in place of what it takes: nothing is carried between the two.
            // A machine that lost what it was given says that first: it is not fed until it is tagged anew.
            // A chest with work that nobody does says why, in place of what it takes.
            String what = row.stopped() ? Component.translatable("menu.wrights.storage_stopped").getString()
                    : waits != null ? StorageTool.waitLine(waits, world::itemName).getString()
                    : row.digital() ? Component.translatable("menu.wrights.storage_in_digital").getString() : summary(row);
            if (what != null) {
                draw.text(draw.cut(what, 100 - wide, 0.75F), at.x() + 34 + wide, at.y() + 14, 100 - wide, 0.75F,
                        row.stopped() ? MenuParts.BAD : waits != null ? StorageTool.waitColor(waits) : row.digital() ? 0xFFFFC85A : HoloStyle.MUTED);
            }
        }).tip(row.stopped() ? Component.translatable("menu.wrights.storage_stopped_tip")
                : waits != null ? StorageTool.waitText(waits, world::itemName)
                : row.digital() ? Component.translatable("menu.wrights.storage_in_digital_tip") : null).click(() -> {
            chosen = row.pos();
            removing = null;
            ruleSel = null;
            ruleScroll = 0;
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
        FilterSummary.Summary summary = FilterSummary.of(row.role(), row.filter(), world::itemName,
                tag -> world.say("menu.wrights.rule_all", world.tagName(tag)));
        return summary.kind() == FilterSummary.Kind.NONE ? null
                : summary.text(Component.translatable("hud.wrights.storage_anything").getString(), Component.translatable("hud.wrights.storage_nothing").getString());
    }

    private void under(MenuParts parts) {
        parts.button("tag", new Area(24, 200, 100, 16), Component.translatable("menu.wrights.storage_tag"), false, world::tagTool)
                .lock(world.tagLock()).tip(Component.translatable("menu.wrights.storage_tag_tip"));
        parts.button("priority", new Area(128, 200, 64, 16), Component.translatable("menu.wrights.storage_priority"), ordering, () -> ordering = !ordering)
                .tip(Component.translatable("menu.wrights.storage_priority_tip"));
    }

    // ------------------------------------------------------------------ the rules of the picked chest

    private static boolean ruled(@Nullable StorageBoard.Row row) {
        return row != null && (row.role() == ChestRole.STORAGE || row.role() == ChestRole.MACHINE) && row.filter().ruled();
    }

    /** "All ingots (14)" for a tag, "Gold Ingot" for an item. */
    String ruleName(ChestFilter.Rule rule) {
        return ruleName(rule, world);
    }

    static World live() {
        return new Live();
    }

    static Component plain(ChestFilter filter, World world) {
        return new StoragePage(payload -> { }, world, null).plain(filter);
    }

    static String ruleName(ChestFilter.Rule rule, World world) {
        return rule.tag() ? world.say("menu.wrights.rule_all_count", world.tagName(rule.id()), world.tagItems(rule.id()).size())
                : world.itemName(rule.id());
    }

    /** A rule in a line of plain words: "all ingots", "Gold Ingot". */
    private String said(ChestFilter.Rule rule) {
        return rule.tag() ? world.say("menu.wrights.rule_all", world.tagName(rule.id())) : world.itemName(rule.id());
    }

    private String said(List<ChestFilter.Rule> rules) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < Math.min(NAMED, rules.size()); i++) {
            names.add(said(rules.get(i)));
        }
        String all = String.join(", ", names);
        return rules.size() > NAMED ? world.say("menu.wrights.rule_more", all, rules.size() - NAMED) : all;
    }

    /** What the rules come to in plain words: "Takes all ingots, but not Gold Ingot." */
    Component plain(ChestFilter filter) {
        FilterRules.Summary summary = FilterRules.summary(filter.rules(), world::tagItems);
        return switch (summary.kind()) {
            case NOTHING -> Component.translatable("menu.wrights.rule_sum_nothing");
            case ALL_BUT -> Component.translatable("menu.wrights.rule_sum_all_but", said(summary.nots()));
            case ONLY -> Component.translatable("menu.wrights.rule_sum_only", said(summary.takes()));
            case ONLY_BUT -> Component.translatable("menu.wrights.rule_sum_only_but", said(summary.takes()), said(summary.nots()));
        };
    }

    private void rules(MenuParts parts, StorageBoard.Row row) {
        List<ChestFilter.Rule> rules = row.filter().rules();
        int picked = -1;
        for (int i = 0; i < rules.size(); i++) {
            if (ruleSel != null && rules.get(i).sameThing(ruleSel)) {
                picked = i;
            }
        }
        List<com.wrights.logistics.TagChoices.Choice> tags = picked >= 0 && !rules.get(picked).tag() ? world.tagsOf(rules.get(picked).id()) : List.of();
        Area list = new Area(LIST.x(), LIST.y(), LIST.w(), LIST.h() - (tags.isEmpty() ? 0 : TAG_ROOM));
        if (rules.isEmpty()) {
            parts.wrapped(new Area(LIST.x() + 10, LIST.y() + 50, LIST.w() - 20, 40), Component.translatable("menu.wrights.rules_none"), 0.9F, HoloStyle.MUTED);
        }
        boolean[] dead = FilterRules.neverReached(rules, world::tagItems);
        int content = rules.size() * RULE_STEP;
        ruleScroll = Mth.clamp(ruleScroll, 0, Math.max(0, content - list.h()));
        parts.scroll(list, content, ruleScroll, RULE_STEP, value -> ruleScroll = value);
        for (int i = ruleScroll / RULE_STEP; i < rules.size() && i * RULE_STEP - ruleScroll < list.h(); i++) {
            rule(parts, row, rules, i, list.y() + i * RULE_STEP - ruleScroll, i == picked, dead[i]);
        }
        parts.clip(null);
        for (int i = 0; i < tags.size(); i++) {
            com.wrights.logistics.TagChoices.Choice choice = tags.get(i);
            int at = picked;
            Component label = Component.translatable("menu.wrights.rule_all_count", world.tagName(choice.tag()), choice.count());
            parts.add("tag/" + choice.tag(), new Area(LIST.x() + i % 3 * 70, list.y() + list.h() + 4 + i / 3 * 14, 68, 13), (draw, area, hover) -> {
                draw.button(area.x(), area.y(), area.w(), area.h(), false, hover);
                draw.centered(draw.cut(label.getString(), area.w() - 4, 0.75F), area.x() + area.w() / 2F, area.y() + 3, area.w() - 4, 0.75F, HoloStyle.TEXT);
            }).click(() -> {
                send.accept(StoragePayloads.RuleEdit.toTag(row.pos(), at, choice.tag()));
                ruleSel = new ChestFilter.Rule(rules.get(at).take(), true, choice.tag());
            }).tip(Component.translatable("menu.wrights.rule_to_tag_tip", label, world.itemName(rules.get(at).id())));
        }
        parts.button("chests", new Area(24, 200, 100, 16), Component.translatable("menu.wrights.rules_back"), false, () -> ruling = false)
                .tip(Component.translatable("menu.wrights.rules_back_tip"));
        parts.button("notting", new Area(128, 200, 64, 16), Component.translatable("menu.wrights.rule_not_this"), notting, () -> notting = !notting)
                .tip(Component.translatable("menu.wrights.rule_not_this_tip"));
    }

    private void rule(MenuParts parts, StorageBoard.Row row, List<ChestFilter.Rule> rules, int index, int y, boolean on, boolean dead) {
        ChestFilter.Rule rule = rules.get(index);
        int x = LIST.x();
        String id = (rule.tag() ? "#" : "") + rule.id();
        String name = ruleName(rule);
        MenuParts.Part line = parts.add("rule/" + id, new Area(x, y, LIST.w() - 2, RULE_STEP - 2), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM,
                    on ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
            draw.item(StorageTool.ruleIcon(rule), at.x() + 28, at.y() + 8, 12);
            draw.text(draw.cut(name, 106, 0.9F), at.x() + 38, at.y() + 4, 106, 0.9F, dead ? HoloStyle.MUTED : HoloStyle.TEXT);
        }).click(() -> ruleSel = rule);
        line.tip(dead ? Component.translatable("menu.wrights.rule_never") : Component.translatable(rule.take() ? "menu.wrights.rule_take_tip" : "menu.wrights.rule_not_tip", name));
        // Green plus: the chest takes it. Red minus: it does not.
        parts.add("flip/" + id, new Area(x + 3, y + 1, 14, 14), (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
            draw.centered(Component.literal(rule.take() ? "+" : "-"), at.x() + at.w() / 2F, at.y() + 3, at.w(), 1F, dead ? HoloStyle.MUTED : rule.take() ? MenuParts.GOOD : MenuParts.BAD);
        }).click(() -> {
            send.accept(StoragePayloads.RuleEdit.flip(row.pos(), index));
            ruleSel = rule.flipped();
        }).onTop().tip(Component.translatable(rule.take() ? "menu.wrights.rule_flip_not_tip" : "menu.wrights.rule_flip_take_tip"));
        MenuParts.Part up = parts.button("up/" + id, new Area(x + 148, y + 1, 14, 14), Component.literal("\u25B2"), false,
                () -> send.accept(StoragePayloads.RuleEdit.move(row.pos(), index, index - 1))).onTop();
        MenuParts.Part down = parts.button("down/" + id, new Area(x + 164, y + 1, 14, 14), Component.literal("\u25BC"), false,
                () -> send.accept(StoragePayloads.RuleEdit.move(row.pos(), index, index + 1))).onTop();
        up.lock(index == 0 ? Component.translatable("menu.wrights.rule_first") : null).tip(Component.translatable("menu.wrights.rule_up_tip"));
        down.lock(index == rules.size() - 1 ? Component.translatable("menu.wrights.rule_last") : null).tip(Component.translatable("menu.wrights.rule_down_tip"));
        parts.button("drop/" + id, new Area(x + 190, y + 1, 14, 14), Component.literal("x"), false,
                () -> send.accept(StoragePayloads.RuleEdit.remove(row.pos(), index))).onTop().tip(Component.translatable("menu.wrights.rule_drop_tip", name));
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
        boolean picking = ruled(picked);
        int lines = (found.size() + COLUMNS - 1) / COLUMNS;
        int content = lines * CELL_H;
        gridScroll = Mth.clamp(gridScroll, 0, Math.max(0, content - GRID.h()));
        parts.scroll(GRID, content, gridScroll, CELL_H, value -> gridScroll = value);
        for (int i = gridScroll / CELL_H * COLUMNS; i < found.size() && i / COLUMNS * CELL_H - gridScroll < GRID.h(); i++) {
            StorageBoard.Total total = found.get(i);
            boolean requesting = picked != null && picked.role() == ChestRole.REQUEST;
            // Lit when the rules take it, whether by its own rule or by a tag. A click adds or removes the item's own rule.
            boolean own = picking && picked.filter().rules().stream().anyMatch(rule -> !rule.tag() && rule.id().equals(total.item()));
            boolean on = picking ? picked.filter().match(total.item(), tag -> world.tagItems(tag).contains(total.item())).taken()
                    : requesting && picked.filter().wanted().containsKey(total.item());
            Area cell = new Area(GRID.x() + i % COLUMNS * CELL_W, GRID.y() + i / COLUMNS * CELL_H - gridScroll, CELL_W - 1, CELL_H - 1);
            String itemName = world.itemName(total.item());
            Component tip = picking
                    ? Component.translatable(own ? "menu.wrights.storage_item_drop" : notting ? "menu.wrights.storage_item_not" : "menu.wrights.storage_item_add",
                            itemName, WrightsUi.count(total.count()), rowName(picked))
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
                part.click(() -> {
                    if (own || !notting) {
                        send.accept(new StoragePayloads.PageToggle(picked.pos(), total.item()));
                        ruleSel = own ? null : ChestFilter.Rule.take(total.item());
                    } else {
                        send.accept(StoragePayloads.RuleEdit.notThis(picked.pos(), total.item()));
                        ruleSel = ChestFilter.Rule.not(total.item());
                    }
                });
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
        if (ruled(row)) {
            // What the rules come to, and the way to the list of them.
            Component plain = plain(row.filter());
            parts.wrapped(new Area(x, PANEL.y() + 40, 150, 16), plain, 0.75F, HoloStyle.TEXT).tip(plain);
            parts.button("rules", new Area(x + 154, PANEL.y() + 40, 42, 14), Component.translatable("menu.wrights.rules", row.filter().rules().size()), ruling,
                    () -> ruling = !ruling).tip(Component.translatable("menu.wrights.rules_tip"));
        } else {
            parts.wrapped(new Area(x, PANEL.y() + (lined ? 40 : 24), 196, lined ? 16 : 32),
                    Component.translatable(helpKey(row)), 0.75F, HoloStyle.MUTED);
        }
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

    /**
     * What waits at the port because no chest took it, in red, with a button to take it. It stands where the line
     * about the Dump chests does, and before it: this is what a wright had to bring home.
     */
    private boolean held(MenuParts parts, StoragePayloads.PageView view) {
        if (view.held().isEmpty() || view.heldPort().isEmpty()) {
            return false;
        }
        GlobalPos port = view.heldPort().get();
        StorageBoard.Stuck first = view.held().getFirst();
        Component line = Component.translatable(view.held().size() > 1 ? "menu.wrights.storage_held_more" : "menu.wrights.storage_held",
                coords(port), WrightsUi.count(first.count()), world.itemName(first.item()), view.held().size() - 1);
        StringBuilder all = new StringBuilder();
        for (StorageBoard.Stuck stuck : view.held()) {
            all.append(all.isEmpty() ? "" : ", ").append(WrightsUi.count(stuck.count())).append(' ').append(world.itemName(stuck.item()));
        }
        parts.text(new Area(116, 234, 298, 9), line, 0.85F, MenuParts.BAD).tip(view.heldMore() > 0
                ? Component.translatable("menu.wrights.storage_held_tip", all.toString()).append(" ").append(Component.translatable("menu.wrights.storage_held_ports", view.heldMore()))
                : Component.translatable("menu.wrights.storage_held_tip", all.toString()));
        parts.button("held/take", new Area(418, 231, 38, 13), Component.translatable("menu.wrights.storage_held_take"), false,
                () -> send.accept(new StoragePayloads.PageHeld(port))).onTop().tip(Component.translatable("menu.wrights.storage_held_take_tip"));
        return true;
    }

    /**
     * The first chest of this port that has work waiting and nobody doing it, with the reason: "Dump at 4, 70, -2:
     * No wrights in the Wrightport." The tooltip lists them all.
     */
    private void waiting(MenuParts parts, StoragePayloads.PageView view) {
        List<Component> all = new ArrayList<>();
        Component first = null;
        int color = StorageTool.WAIT_TOLD;
        for (StorageBoard.Row row : view.rows()) {
            StoragePayloads.WaitView wait = StorageTool.waiting(row.pos());
            // A fault comes before a crew that is only busy.
            if (wait == null) {
                continue;
            }
            Component line = Component.translatable("menu.wrights.storage_waits", rowName(row), StorageTool.waitText(wait, world::itemName));
            all.add(line);
            if (first == null || wait.reason().warns() && color != StorageTool.WAIT_WARN) {
                first = wait.reason().warns() ? Component.literal(StorageTool.WAIT_MARK + " ").append(line) : line;
                color = StorageTool.waitColor(wait);
            }
        }
        if (first == null) {
            return;
        }
        net.minecraft.network.chat.MutableComponent tip = Component.empty();
        for (int i = 0; i < all.size(); i++) {
            tip.append(i == 0 ? "" : "\n").append(all.get(i));
        }
        parts.text(new Area(116, 234, 340, 9), first, 0.85F, color).tip(tip);
    }

    private boolean noRoom(MenuParts parts, StoragePayloads.PageView view) {
        if (view.noRoom().isEmpty()) {
            return false;
        }
        StorageBoard.Stuck first = view.noRoom().getFirst();
        Component line = Component.translatable(view.noRoom().size() > 1 ? "menu.wrights.storage_no_room_more" : "menu.wrights.storage_no_room",
                world.itemName(first.item()), WrightsUi.count(first.count()), view.noRoom().size() - 1);
        StringBuilder all = new StringBuilder();
        for (StorageBoard.Stuck stuck : view.noRoom()) {
            all.append(all.isEmpty() ? "" : ", ").append(world.itemName(stuck.item())).append(' ').append(WrightsUi.count(stuck.count()));
        }
        parts.text(new Area(116, 234, 340, 9), line, 0.85F, MenuParts.BAD).tip(Component.translatable("menu.wrights.storage_no_room_tip", all.toString()));
        return true;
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
        public String tagName(ResourceLocation tag) {
            return StorageTool.tagName(tag);
        }

        @Override
        public java.util.Set<ResourceLocation> tagItems(ResourceLocation tag) {
            return StorageTool.tagItems(tag);
        }

        @Override
        public List<com.wrights.logistics.TagChoices.Choice> tagsOf(ResourceLocation item) {
            return StorageTool.tagsOf(item);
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
