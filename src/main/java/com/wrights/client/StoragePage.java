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
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.FilterRules;
import com.wrights.logistics.FilterSummary;
import com.wrights.logistics.StorageBoard;
import com.wrights.network.StoragePayloads;

/**
 * Setting up chests: the tagged chests of one storage net with the one that is picked beside them, everything in them
 * together with what the player's digital storage holds, and what is wrong. The server sends the net when the page
 * opens and again every second; every change is asked of the server and shows when it answers. The digital storage is
 * read once, the first time its items are to be seen.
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

        /** A mod with digital storage is installed, so there is something to link. */
        default boolean digitalMod() {
            return false;
        }

        /** Opens another page of the menu by its name. */
        default void open(String page) {
        }

        /** All the player's chests in numbers, or null before the server has said. */
        @Nullable
        default StorageBoard.Counts counts() {
            return null;
        }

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

    /** The page's three parts. */
    enum Tab {
        CHESTS, ITEMS, PROBLEMS;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a click on an item is for, while one is picked for the chosen chest. */
    enum Pick {
        NONE, RULE, TAG, WANT, ICON
    }

    /** One kind of item: how many lie in the chests, and how many in the digital storage. */
    record Found(ResourceLocation item, long chests, long digital) {
        long count() {
            return chests + digital;
        }
    }

    /** A row of the rule list, and the room at its foot for the tags of the picked rule. */
    private static final int RULE_STEP = 18;
    private static final int TAG_ROOM = 32;
    /** How many names a line of plain words writes out before the rest are counted. */
    static final int NAMED = 3;

    /** Under the tabs: the list on the left, or all of the width. */
    private static final Area LIST = new Area(24, 54, 260, 148);
    private static final Area WIDE = new Area(24, 54, 426, 168);
    /** One line under the list, for what is wrong. */
    private static final Area STRIP = new Area(24, 205, 262, 17);
    private static final Area PANEL = new Area(298, 33, 158, 189);
    /** The most roles that fit beside each other. */
    private static final int ONE_ROW = 4;
    /** The rules or lines of the picked chest, inside the panel. */
    private static final Area LINES = new Area(302, 92, 144, 42);
    private static final int LINE_STEP = 14;
    private static final Area SEARCH = new Area(24, 54, 150, 14);
    private static final Area NAME = new Area(302, 168, 92, 14);
    private static final int ROW = 24;
    private static final int ROW_STEP = 26;
    private static final int CELL_W = 20;
    private static final int CELL_H = 18;
    private static final Area GRID = new Area(24, 72, 420, 7 * CELL_H);
    /** The grid with the chosen chest beside it. */
    private static final Area GRID_SMALL = new Area(24, 90, 260, 7 * CELL_H);
    /** The colours a label can have here: the one of the chest's role, and six dyes. The bar over an open chest has them all. */
    static final int[] COLORS = {com.wrights.logistics.ChestLabel.ROLE_COLOR, 0, 4, 5, 3, 2, 14};
    static final int ASK_TICKS = 20;
    /** A second click on Remove tag counts for this long. */
    private static final long CONFIRM_MILLIS = 3000L;
    /** How many a request chest keeps of an item when it is first picked. */
    static final int WANT_START = 64;

    /** The net as the server last sent it, and the pages of its item totals that have come. */
    @Nullable
    private static StoragePayloads.PageView heard;
    private static final TreeMap<Integer, List<StorageBoard.Total>> PAGES = new TreeMap<>();
    /** What the server last sent of the digital storage, and the pages of it that have come, all from one reading. */
    @Nullable
    private static StoragePayloads.DigitalView digitalHeard;
    private static final TreeMap<Integer, List<StorageBoard.Total>> DIGITAL = new TreeMap<>();
    /** Goes up when there are other items to show. */
    private static int news;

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
    private Tab tab = Tab.CHESTS;
    private Pick pick = Pick.NONE;
    /** The item whose tags are offered as rules, while a tag is picked. */
    @Nullable
    private ResourceLocation tagOf;
    /** The digital storage was asked for since the page opened, and the last page of it that was. */
    private boolean read;
    private int digitalAsked;
    /** The items as they were last put together: for which news and which search. */
    private List<Found> found = List.of();
    private int foundAt = -1;
    private String foundFor = "";
    private final java.util.Map<ResourceLocation, String> names = new java.util.HashMap<>();
    /** While an item is picked for a chest the grid is in the order of {@link PickOrder}, held still. */
    private final PickOrder.Still order = new PickOrder.Still();
    private boolean ordering;
    private int lineScroll;
    private int problemScroll;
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
    private int gridPage;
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

    /** Opened on that part of the page. */
    StoragePage on(@Nullable Tab tab) {
        this.tab = tab == null ? Tab.CHESTS : tab;
        return this;
    }

    /** The server's answer. */
    public static void hear(StoragePayloads.PageView view) {
        if (heard == null || !heard.port().equals(view.port())) {
            PAGES.clear();
            news++;
        }
        heard = view;
        if (!view.totals().equals(PAGES.put(view.page(), view.totals())) | PAGES.keySet().removeIf(page -> page >= view.pages())) {
            news++;
        }
    }

    /** One page of what the digital storage holds. */
    public static void hear(StoragePayloads.DigitalView view) {
        if (digitalHeard == null || digitalHeard.stamp() != view.stamp()) {
            if (view.page() != 0) {
                // The rest of a reading that is over.
                return;
            }
            DIGITAL.clear();
        }
        digitalHeard = view;
        DIGITAL.put(view.page(), view.totals());
        // A big network comes in many pages. They are not all put in order again for each one.
        if (view.page() == 0 || view.page() % 16 == 0 || view.page() == view.pages() - 1) {
            news++;
        }
    }

    /** What the server last sent, or null. */
    @Nullable
    static StoragePayloads.PageView heard() {
        return heard;
    }

    /** How many of each item lie in the chests of that net, as far as the server has sent it, the most first. */
    static java.util.Map<ResourceLocation, Long> totals() {
        java.util.Map<ResourceLocation, Long> totals = new java.util.LinkedHashMap<>();
        PAGES.values().forEach(page -> page.forEach(total -> totals.merge(total.item(), total.count(), Long::sum)));
        return totals;
    }

    static void forget() {
        heard = null;
        PAGES.clear();
        digitalHeard = null;
        DIGITAL.clear();
        news++;
    }

    @Override
    public boolean gone() {
        return StorageTool.lockedKey() != null;
    }

    @Override
    public String place() {
        return "storage " + tab + (auto ? "" : MenuPlaces.at(port.orElse(null)));
    }

    @Override
    public Component title() {
        return Component.translatable("hud.wrights.hold_storage");
    }

    /** "9 chests in 2 nets". */
    @Override
    @Nullable
    public Component corner() {
        StorageBoard.Counts counts = world.counts();
        if (counts == null) {
            return null;
        }
        int chests = counts.chests();
        return chests == 0 ? Component.translatable("menu.wrights.front_no_chests")
                : Component.translatable(chests == 1 ? "menu.wrights.storage_count_one" : counts.nets() == 1 ? "menu.wrights.storage_count_net" : "menu.wrights.storage_count", chests, counts.nets());
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        if (port.isPresent() && PortTabs.gone(port.get())) {
            // The port was broken since the page was closed, so the chests nearest to the player show.
            port = Optional.empty();
            auto = true;
            choose(null);
        }
        forget();
        wait = 0;
        read = false;
        search = frame.field(SEARCH, Component.translatable("menu.wrights.search"), 32);
        search.setValue(query);
        search.setResponder(text -> {
            if (!text.equals(query)) {
                query = text;
                gridPage = 0;
            }
        });
        search.visible = false;
        name = frame.field(NAME, Component.translatable("menu.wrights.storage_name_hint"), ChestTag.MAX_NAME);
        name.visible = false;
        named = null;
    }

    @Override
    public void tick() {
        boolean items = tab == Tab.ITEMS;
        if (pick != Pick.NONE && !ordering) {
            ordering = true;
            PickOrder.ask(send);
        }
        if (items && !read) {
            // Asked before the net itself, so that the server counts no chest twice that is a part of the digital storage.
            read = true;
            digitalAsked = 0;
            wait = 0;
            send.accept(new StoragePayloads.DigitalAsk(0));
        } else if (items && digitalHeard != null && digitalHeard.page() == digitalAsked && digitalAsked + 1 < digitalHeard.pages()) {
            send.accept(new StoragePayloads.DigitalAsk(++digitalAsked));
        }
        if (--wait > 0) {
            return;
        }
        wait = ASK_TICKS;
        send.accept(new StoragePayloads.PageAsk(port, auto, 0));
        StoragePayloads.PageView view = view();
        for (int page = 1; items && view != null && page < view.pages(); page++) {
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
        StoragePayloads.PageView view = view();
        StorageBoard.Row picked = row(view, chosen);
        if (picked == null || tab != Tab.ITEMS) {
            pick = Pick.NONE;
        }
        fields(view == null ? null : picked);
        parts.button("logistics", new Area(116, 228, 200, 22), Component.translatable("menu.wrights.storage_logistics"), false, () -> world.open("logistics"))
                .tip(Component.translatable("menu.wrights.storage_logistics_tip"));
        List<Problem> problems = view == null ? List.of() : problems(view);
        tabs(parts, (int) problems.stream().filter(Problem::counts).count());
        if (view == null) {
            parts.centered(new Area(100, 120, 190, 10), Component.translatable("menu.wrights.storage_asking"), 1F, HoloStyle.MUTED);
            return;
        }
        if (ruling && !ruled(picked)) {
            ruling = false;
        }
        heading(parts, view);
        switch (tab) {
            case CHESTS -> {
                if (ruling) {
                    rules(parts, picked);
                } else {
                    chests(parts, view, picked);
                    strip(parts, view, problems);
                }
                panel(parts, picked);
            }
            case ITEMS -> {
                items(parts, view, picked);
                if (pick != Pick.NONE) {
                    panel(parts, picked);
                }
            }
            case PROBLEMS -> problems(parts, view, problems);
        }
    }

    private void tabs(MenuParts parts, int wrong) {
        int x = 24;
        int[] wide = {50, 46, 72};
        for (Tab each : Tab.values()) {
            boolean red = each == Tab.PROBLEMS && wrong > 0;
            Component label = red ? Component.translatable("menu.wrights.storage_tab_problems_count", wrong) : Component.translatable("menu.wrights.storage_tab_" + each.id());
            Area at = new Area(x, 35, wide[each.ordinal()], 16);
            parts.add("tab/" + each.id(), at, (draw, area, hover) -> {
                draw.button(area.x(), area.y(), area.w(), area.h(), tab == each, hover);
                draw.centered(label, area.x() + area.w() / 2F, area.y() + 4, area.w() - 6, 1F, red ? MenuParts.BAD : HoloStyle.TEXT);
            }).click(() -> open(each));
            x += wide[each.ordinal()] + 2;
        }
        parts.button("tag", new Area(200, 35, 86, 16), Component.translatable("menu.wrights.storage_tag"), false, world::tagTool)
                .lock(world.tagLock()).tip(Component.translatable("menu.wrights.storage_tag_tip"));
    }

    private void open(Tab next) {
        tab = next;
        pick = Pick.NONE;
        gridPage = 0;
    }

    /** Opens the items to pick one for the chosen chest. */
    private void pick(Pick next) {
        tab = Tab.ITEMS;
        pick = next;
        tagOf = null;
        gridPage = 0;
        notting = false;
        ordering = false;
        order.reset();
    }

    private void choose(@Nullable GlobalPos chest) {
        chosen = chest;
        removing = null;
        ruleSel = null;
        ruleScroll = 0;
        lineScroll = 0;
    }

    /** Shows the name field for the picked chest, with its name in it when another chest was picked. */
    private void fields(@Nullable StorageBoard.Row picked) {
        if (name == null || search == null) {
            return;
        }
        // The tags of one item take the place of all the items, and there is nothing to search.
        search.visible = search.active = tab == Tab.ITEMS && !(pick == Pick.TAG && tagOf != null);
        name.visible = name.active = picked != null && (tab == Tab.CHESTS || pick != Pick.NONE);
        GlobalPos now = picked == null ? null : picked.pos();
        if (now != null && !now.equals(named)) {
            name.setValue(picked.name());
            name.moveCursorToStart(false);
        }
        named = now;
    }

    /** Which net it is, and the way to the next one. */
    private void heading(MenuParts parts, StoragePayloads.PageView view) {
        Component net = view.port().isPresent()
                ? Component.translatable("menu.wrights.storage_net_port", coords(view.port().get()))
                : Component.translatable("menu.wrights.storage_net_personal");
        List<Optional<GlobalPos>> nets = nets(view);
        boolean more = nets.size() > 1;
        net.minecraft.network.chat.MutableComponent tip = view.wrights() > 0 ? Component.translatable("menu.wrights.storage_carrying", view.carrying(), view.wrights()) : Component.empty();
        if (view.sharing() > 0) {
            tip.append(view.wrights() > 0 ? "\n" : "").append(Component.translatable(view.sharing() == 1 ? "menu.wrights.storage_shares_one" : "menu.wrights.storage_shares", view.sharing()));
        }
        parts.add("net_name", new Area(166, 18, more ? 142 : 180, 9), (draw, at, hover) -> draw.text(net, at.x(), at.y(), at.w(), 0.9F, HoloStyle.LIGHT_CYAN)).tip(tip);
        if (more) {
            parts.button("net", new Area(312, 14, 34, 16), Component.translatable("menu.wrights.storage_next_net"), false, () -> {
                port = nets.get((nets.indexOf(port) + 1) % nets.size());
                choose(null);
                pick = Pick.NONE;
                ruling = false;
                scroll = 0;
                gridPage = 0;
                heard = null;
                PAGES.clear();
                news++;
                wait = 0;
            }).tip(Component.translatable("menu.wrights.storage_next_net_tip", nets.size()));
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
        // The player's digital storage is the first row, above the chests, also when there is none to use yet.
        int first = view.digital().isPresent() || world.digitalMod() ? 1 : 0;
        if (rows.isEmpty()) {
            parts.wrapped(new Area(LIST.x() + 10, LIST.y() + 50, LIST.w() - 20, 40), Component.translatable("menu.wrights.storage_none"), 0.9F, HoloStyle.MUTED);
        }
        int count = rows.size() + first;
        int content = count * ROW_STEP - (ROW_STEP - ROW);
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
        parts.scroll(LIST, content, scroll, ROW_STEP, value -> scroll = value);
        for (int i = scroll / ROW_STEP; i < count && i * ROW_STEP - scroll < LIST.h(); i++) {
            int y = LIST.y() + i * ROW_STEP - scroll;
            if (i < first) {
                digital(parts, view, y);
            } else {
                row(parts, rows.get(i - first), y, picked != null && picked.pos().equals(rows.get(i - first).pos()));
            }
        }
        parts.clip(null);
    }

    /**
     * The row of the player's digital storage: its state, one switch for whether wrights carry to and from it, and its
     * priority while that is on. It is the same storage and the same switch whichever net is shown.
     */
    private void digital(MenuParts parts, StoragePayloads.PageView view, int y) {
        int x = LIST.x();
        StorageBoard.Digital digital = view.digital().orElse(null);
        // Carrying to it is one thing, and whether this port may use it at all is another: that is ticked in the hangar.
        boolean ticked = digital != null && digital.ticked();
        boolean on = ticked && digital.on();
        Component state = Component.translatable(digital == null ? "menu.wrights.storage_digital_unlinked" : !ticked ? "menu.wrights.storage_digital_unticked"
                : !on ? "menu.wrights.storage_digital_off" : digital.reachable() ? "menu.wrights.storage_digital_on" : "menu.wrights.storage_digital_far");
        int stateColor = !on ? HoloStyle.MUTED : digital.reachable() ? MenuParts.GOOD : MenuParts.BAD;
        parts.add("digital", new Area(x, y, LIST.w() - 2, ROW), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, on ? HoloStyle.CYAN : HoloStyle.INNER_EDGE);
            draw.rect(at.x() + 1, at.y() + 1, 3, at.h() - 2, HoloStyle.CYAN);
            draw.text(Component.translatable("menu.wrights.storage_digital"), at.x() + 8, at.y() + 3, 128, 0.9F, HoloStyle.TEXT);
            draw.text(state, at.x() + 8, at.y() + 14, 128, 0.75F, stateColor);
        }).tip(digital == null ? Component.translatable("menu.wrights.storage_digital_unlinked_tip")
                : Component.translatable("menu.wrights.storage_digital_tip", world.blockName(digital.block()), coords(digital.pos())));
        if (digital == null) {
            parts.button("digital/link", new Area(x + 206, y + 2, 50, 20), Component.translatable("menu.wrights.storage_digital_link"), false, () -> world.open("link")).onTop()
                    .tip(Component.translatable("menu.wrights.storage_digital_unlinked_tip"));
            return;
        }
        GlobalPos at = view.port().orElse(null);
        parts.button("digital/switch", new Area(x + 142, y + 2, 36, 20), Component.translatable(on ? "menu.wrights.storage_digital_is_on" : "menu.wrights.storage_digital_is_off"), on,
                () -> send.accept(new StoragePayloads.PageDigital(at, StoragePayloads.PageDigital.SWITCH, on ? 0 : 1))).onTop()
                .tip(Component.translatable(on ? "menu.wrights.storage_digital_turn_off_tip" : "menu.wrights.storage_digital_turn_on_tip"))
                .lock(ticked ? null : Component.translatable("menu.wrights.storage_digital_unticked_tip"));
        if (!on) {
            return;
        }
        parts.button("digital/lower", new Area(x + 182, y + 2, 20, 20), Component.literal("-"), false,
                () -> send.accept(new StoragePayloads.PageDigital(at, StoragePayloads.PageDigital.PRIORITY, digital.priority() - world.step()))).onTop()
                .tip(Component.translatable("menu.wrights.storage_digital_priority_tip"));
        parts.centered(new Area(x + 204, y + 8, 30, 9), Component.literal(Integer.toString(digital.priority())), 1F, HoloStyle.TEXT);
        parts.button("digital/higher", new Area(x + 236, y + 2, 20, 20), Component.literal("+"), false,
                () -> send.accept(new StoragePayloads.PageDigital(at, StoragePayloads.PageDigital.PRIORITY, digital.priority() + world.step()))).onTop()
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
            draw.text(draw.cut(rowName(row), 126, 0.9F), at.x() + 30, at.y() + 3, 126, 0.9F, HoloStyle.TEXT);
            Component role = row.roles().isEmpty() ? Component.translatable(StorageTool.nameKey(row.role())) : StorageTool.rules(row.roles().size());
            float wide = draw.text(role, at.x() + 30, at.y() + 14, 44, 0.75F, color);
            // A chest the digital storage sees says so in place of what it takes: nothing is carried between the two.
            // A machine that lost what it was given says that first: it is not fed until it is tagged anew.
            // A chest with work that nobody does says why, in place of what it takes.
            String what = row.stopped() ? Component.translatable("menu.wrights.storage_stopped").getString()
                    : waits != null ? StorageTool.waitLine(waits, world::itemName).getString()
                    : row.digital() ? Component.translatable("menu.wrights.storage_in_digital").getString() : summary(row);
            if (what != null) {
                draw.text(draw.cut(what, 122 - wide, 0.75F), at.x() + 34 + wide, at.y() + 14, 122 - wide, 0.75F,
                        row.stopped() ? MenuParts.BAD : waits != null ? StorageTool.waitColor(waits) : row.digital() ? 0xFFFFC85A : HoloStyle.MUTED);
            }
        }).tip(row.stopped() ? Component.translatable("menu.wrights.storage_stopped_tip")
                : waits != null ? StorageTool.waitText(waits, world::itemName)
                : row.digital() ? Component.translatable("menu.wrights.storage_in_digital_tip") : null).click(() -> choose(row.pos()));
        int fill = !row.reachable() ? HoloStyle.MUTED : row.crowded() ? MenuParts.BAD : color;
        parts.add("fill/" + id, new Area(x + 164, y + 8, 48, 8), (draw, at, hover) -> draw.bar(at.x(), at.y(), at.w(), at.h(), StorageBoard.SEGMENTS,
                row.segments() / (float) StorageBoard.SEGMENTS, fill))
                .tip(Component.translatable(!row.reachable() ? "menu.wrights.storage_far" : row.crowded() ? "menu.wrights.storage_full_tip" : "menu.wrights.storage_fill_tip",
                        row.used(), row.slots()));
        parts.button("show/" + id, new Area(x + 218, y + 2, 38, 20), Component.translatable("menu.wrights.storage_show"), false, () -> show(row.pos())).onTop()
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
        if (!row.roles().isEmpty()) {
            return String.join(", ", row.roles().stream().map(role -> Component.translatable(StorageTool.nameKey(role)).getString()).toList());
        }
        FilterSummary.Summary summary = FilterSummary.of(row.role(), row.filter(), world::itemName,
                tag -> world.say("menu.wrights.rule_all", world.tagName(tag)));
        return summary.kind() == FilterSummary.Kind.NONE ? null
                : summary.text(Component.translatable("hud.wrights.storage_anything").getString(), Component.translatable("hud.wrights.storage_nothing").getString());
    }

    // ------------------------------------------------------------------ the rules of the picked chest

    private static boolean ruled(@Nullable StorageBoard.Row row) {
        return row != null && (row.role() == ChestRole.STORAGE || row.role() == ChestRole.MACHINE) && row.roles().isEmpty() && row.filter().ruled();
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
            parts.add("tag/" + choice.tag(), new Area(LIST.x() + i % 3 * 87, list.y() + list.h() + 4 + i / 3 * 14, 84, 13), (draw, area, hover) -> {
                draw.button(area.x(), area.y(), area.w(), area.h(), false, hover);
                draw.centered(draw.cut(label.getString(), area.w() - 4, 0.75F), area.x() + area.w() / 2F, area.y() + 3, area.w() - 4, 0.75F, HoloStyle.TEXT);
            }).click(() -> {
                send.accept(StoragePayloads.RuleEdit.toTag(row.pos(), at, choice.tag()));
                ruleSel = new ChestFilter.Rule(rules.get(at).take(), true, choice.tag());
            }).tip(Component.translatable("menu.wrights.rule_to_tag_tip", label, world.itemName(rules.get(at).id())));
        }
        parts.button("chests", new Area(24, 205, 100, 17), Component.translatable("menu.wrights.rules_back"), false, () -> ruling = false)
                .tip(Component.translatable("menu.wrights.rules_back_tip"));
        parts.text(new Area(130, 210, 156, 9), Component.translatable("menu.wrights.rules_order"), 0.8F, HoloStyle.MUTED);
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
            draw.text(draw.cut(name, 156, 0.9F), at.x() + 38, at.y() + 4, 156, 0.9F, dead ? HoloStyle.MUTED : HoloStyle.TEXT);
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
        MenuParts.Part up = parts.button("up/" + id, new Area(x + 200, y + 1, 14, 14), Component.literal("\u25B2"), false,
                () -> send.accept(StoragePayloads.RuleEdit.move(row.pos(), index, index - 1))).onTop();
        MenuParts.Part down = parts.button("down/" + id, new Area(x + 216, y + 1, 14, 14), Component.literal("\u25BC"), false,
                () -> send.accept(StoragePayloads.RuleEdit.move(row.pos(), index, index + 1))).onTop();
        up.lock(index == 0 ? Component.translatable("menu.wrights.rule_first") : null).tip(Component.translatable("menu.wrights.rule_up_tip"));
        down.lock(index == rules.size() - 1 ? Component.translatable("menu.wrights.rule_last") : null).tip(Component.translatable("menu.wrights.rule_down_tip"));
        parts.button("drop/" + id, new Area(x + 240, y + 1, 14, 14), Component.literal("x"), false,
                () -> send.accept(StoragePayloads.RuleEdit.remove(row.pos(), index))).onTop().tip(Component.translatable("menu.wrights.rule_drop_tip", name));
    }

    // ------------------------------------------------------------------ everything you have

    /**
     * Everything the chests and the digital storage hold that has come so far and matches what is searched for, counted
     * together, the most first. Put together again only when something new came or another word is searched for.
     */
    List<Found> found() {
        String wanted = query.strip().toLowerCase(Locale.ROOT);
        if (foundAt == news && foundFor.equals(wanted)) {
            return found;
        }
        java.util.Map<ResourceLocation, Found> all = new java.util.LinkedHashMap<>();
        PAGES.values().forEach(page -> page.forEach(total -> {
            if (matches(total.item(), wanted)) {
                all.merge(total.item(), new Found(total.item(), total.count(), 0), (one, other) -> new Found(one.item(), one.chests() + other.chests(), one.digital()));
            }
        }));
        DIGITAL.values().forEach(page -> page.forEach(total -> {
            if (matches(total.item(), wanted)) {
                all.merge(total.item(), new Found(total.item(), 0, total.count()), (one, other) -> new Found(one.item(), one.chests(), one.digital() + other.digital()));
            }
        }));
        List<Found> next = new ArrayList<>(all.values());
        next.sort(java.util.Comparator.comparingLong(Found::count).reversed().thenComparing(one -> one.item().toString()));
        found = List.copyOf(next);
        foundAt = news;
        foundFor = wanted;
        return found;
    }

    /** The same items to pick one of: what the player has the most of first, and still while they are looked at. */
    private List<Found> toPick() {
        java.util.Map<ResourceLocation, Found> byItem = new java.util.LinkedHashMap<>();
        found().forEach(one -> byItem.put(one.item(), one));
        return order.of(byItem.keySet(), query.strip().toLowerCase(Locale.ROOT), world::itemName).stream().map(byItem::get).toList();
    }

    private boolean matches(ResourceLocation item, String wanted) {
        return wanted.isEmpty() || item.getPath().contains(wanted) || names.computeIfAbsent(item, id -> world.itemName(id).toLowerCase(Locale.ROOT)).contains(wanted);
    }

    private void items(MenuParts parts, StoragePayloads.PageView view, @Nullable StorageBoard.Row picked) {
        boolean picking = pick != Pick.NONE;
        Area grid = picking ? GRID_SMALL : GRID;
        if (picking) {
            picking(parts, picked);
            if (pick == Pick.TAG && tagOf != null) {
                tagsOf(parts, picked, tagOf);
                return;
            }
        }
        List<Found> found = picking ? toPick() : found();
        int columns = grid.w() / CELL_W;
        int each = columns * (grid.h() / CELL_H);
        int pages = Math.max(1, (found.size() + each - 1) / each);
        gridPage = Mth.clamp(gridPage, 0, pages - 1);
        int right = picking ? 284 : 444;
        parts.button("page/back", new Area(right - 84, 54, 20, 14), Component.literal("<"), false, () -> gridPage--)
                .lock(gridPage == 0 ? Component.translatable("menu.wrights.storage_first_page") : null);
        parts.centered(new Area(right - 62, 57, 40, 9), Component.translatable("menu.wrights.storage_page", gridPage + 1, pages), 0.9F, HoloStyle.TEXT);
        parts.button("page/next", new Area(right - 20, 54, 20, 14), Component.literal(">"), false, () -> gridPage++)
                .lock(gridPage == pages - 1 ? Component.translatable("menu.wrights.storage_last_page") : null);
        if (!picking) {
            parts.text(new Area(182, 57, 170, 9), Component.translatable(found.size() == 1 ? "menu.wrights.storage_kind" : "menu.wrights.storage_kinds", WrightsUi.count(found.size())), 0.9F, HoloStyle.MUTED);
            digitalLine(parts, view);
        }
        if (found.isEmpty()) {
            parts.centered(new Area(grid.x(), grid.y() + 50, grid.w(), 10),
                    Component.translatable(query.isBlank() ? "menu.wrights.storage_empty" : "menu.wrights.storage_no_match"), 0.9F, HoloStyle.MUTED);
            return;
        }
        // The wheel turns a whole page.
        parts.scroll(grid, pages * grid.h(), gridPage * grid.h(), grid.h(), value -> gridPage = Math.round(value / (float) grid.h()));
        for (int i = 0; i < each && gridPage * each + i < found.size(); i++) {
            item(parts, found.get(gridPage * each + i), new Area(grid.x() + i % columns * CELL_W, grid.y() + i / columns * CELL_H, CELL_W - 1, CELL_H - 1), picked);
        }
        parts.clip(null);
    }

    /** Whether the digital storage is in these numbers, or why not. */
    private void digitalLine(MenuParts parts, StoragePayloads.PageView view) {
        StoragePayloads.DigitalView digital = digitalHeard;
        if (digital == null || digital.state() == com.wrights.logistics.DigitalItems.State.NONE) {
            parts.text(new Area(24, 206, 420, 9), Component.translatable("menu.wrights.storage_items_chests"), 0.85F, HoloStyle.MUTED);
            return;
        }
        boolean whole = DIGITAL.size() >= digital.pages();
        Component line = switch (digital.state()) {
            case FAR -> Component.translatable("menu.wrights.storage_items_far");
            case OFFLINE -> Component.translatable("menu.wrights.storage_items_offline");
            default -> whole ? Component.translatable("menu.wrights.storage_items_both")
                    : Component.translatable("menu.wrights.storage_items_reading", DIGITAL.size(), digital.pages());
        };
        parts.text(new Area(24, 206, 420, 9), line, 0.85F, digital.state() == com.wrights.logistics.DigitalItems.State.READ ? HoloStyle.LIGHT_CYAN : NOT_READ);
    }

    private static final int NOT_READ = 0xFFFFC85A;

    /** Over the grid while an item is picked for a chest: what a click does, and the way back. */
    private void picking(MenuParts parts, StorageBoard.Row row) {
        String key = switch (pick) {
            case WANT -> "menu.wrights.storage_pick_want";
            case ICON -> "menu.wrights.storage_pick_icon";
            case TAG -> tagOf == null ? "menu.wrights.storage_pick_tag" : "menu.wrights.storage_pick_tag_which";
            default -> "menu.wrights.storage_pick_rule";
        };
        boolean rule = pick == Pick.RULE || pick == Pick.TAG;
        parts.text(new Area(24, 75, rule ? 142 : pick == Pick.ICON ? 142 : 210, 9), Component.translatable(key), 0.85F, HoloStyle.LIGHT_CYAN);
        if (rule) {
            parts.button("notting", new Area(170, 71, 66, 16), Component.translatable(notting ? "menu.wrights.rule_add_not" : "menu.wrights.rule_add_take"), notting, () -> notting = !notting)
                    .tip(Component.translatable("menu.wrights.rule_not_this_tip"));
        }
        if (pick == Pick.ICON) {
            parts.button("no_icon", new Area(170, 71, 66, 16), Component.translatable("menu.wrights.storage_icon_auto"), false, () -> {
                send.accept(StoragePayloads.LabelSet.icon(row.pos(), null));
                open(Tab.CHESTS);
            }).tip(Component.translatable("menu.wrights.storage_icon_auto_tip"));
        }
        parts.button("done", new Area(240, 71, 44, 16), Component.translatable("menu.wrights.storage_pick_done"), true, () -> {
            if (tagOf != null) {
                tagOf = null;
            } else {
                open(Tab.CHESTS);
            }
        });
    }

    /** The item tags of the item that was clicked: one of them becomes a rule. */
    private void tagsOf(MenuParts parts, StorageBoard.Row row, ResourceLocation item) {
        List<com.wrights.logistics.TagChoices.Choice> tags = world.tagsOf(item);
        if (tags.isEmpty()) {
            parts.wrapped(new Area(34, 120, 240, 40), Component.translatable("menu.wrights.storage_no_tags", world.itemName(item)), 0.9F, HoloStyle.MUTED);
            return;
        }
        for (int i = 0; i < tags.size() && i < 6; i++) {
            com.wrights.logistics.TagChoices.Choice choice = tags.get(i);
            Component label = Component.translatable("menu.wrights.rule_all_count", world.tagName(choice.tag()), choice.count());
            parts.button("tag/" + choice.tag(), new Area(24, 92 + i * 21, 260, 19), label, false, () -> {
                // A Not goes to the top, where it decides before what the chest takes.
                send.accept(notting ? StoragePayloads.RuleEdit.notTag(row.pos(), choice.tag()) : StoragePayloads.RuleEdit.add(row.pos(), ChestFilter.Rule.takeTag(choice.tag())));
                open(Tab.CHESTS);
            });
        }
    }

    private void item(MenuParts parts, Found item, Area cell, @Nullable StorageBoard.Row row) {
        boolean rule = pick == Pick.RULE && ruled(row);
        // Lit when the rules take it, whether by its own rule or by a tag. A click adds or removes the item's own rule.
        boolean own = rule && row.filter().rules().stream().anyMatch(each -> !each.tag() && each.id().equals(item.item()));
        boolean on = switch (pick) {
            case RULE -> rule && row.filter().match(item.item(), tag -> world.tagItems(tag).contains(item.item())).taken();
            case WANT -> row.filter().wanted().containsKey(item.item());
            case ICON -> item.item().equals(row.icon());
            default -> false;
        };
        String itemName = world.itemName(item.item());
        // While one is picked, the number is all the player has of it: that is what the order goes by.
        long many = pick == Pick.NONE ? item.count() : Math.max(item.count(), order.amount(item.item()));
        String count = WrightsUi.count(many);
        Component tip = switch (pick) {
            case RULE -> Component.translatable(own ? "menu.wrights.storage_item_drop" : notting ? "menu.wrights.storage_item_not" : "menu.wrights.storage_item_add", itemName, count, rowName(row));
            case TAG -> Component.translatable("menu.wrights.storage_item_tags", itemName);
            case WANT -> Component.translatable(on ? "menu.wrights.storage_want_drop" : "menu.wrights.storage_want_add", itemName, count, rowName(row));
            case ICON -> Component.translatable("menu.wrights.storage_item_icon", itemName, rowName(row));
            case NONE -> item.digital() == 0 ? Component.translatable("menu.wrights.storage_item_tip", itemName, count)
                    : Component.translatable("menu.wrights.storage_item_both_tip", itemName, count, WrightsUi.count(item.chests()), WrightsUi.count(item.digital()));
        };
        MenuParts.Part part = parts.add("total/" + item.item(), cell, (draw, at, hover) -> {
            // As light as in the other lists, or coal is not seen.
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, on ? HoloStyle.ITEM_ON_TOP : HoloStyle.ITEM_TOP, on ? HoloStyle.ITEM_ON_BOTTOM : HoloStyle.ITEM_BOTTOM,
                    on ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
            draw.item(new ItemStack(BuiltInRegistries.ITEM.get(item.item())), at.x() + at.w() / 2F, at.y() + 7, 12);
            Component short_ = Component.literal(shortCount(many));
            MenuParts.overItems(draw, () -> {
                float wide = Math.min(at.w() - 2, draw.font.width(short_) * 0.6F);
                draw.text(short_, at.x() + at.w() - 1 - wide, at.y() + at.h() - 6, wide, 0.6F, HoloStyle.TEXT);
            });
        }).tip(tip);
        switch (pick) {
            case RULE -> part.click(() -> {
                if (own || !notting) {
                    send.accept(new StoragePayloads.PageToggle(row.pos(), item.item()));
                } else {
                    send.accept(StoragePayloads.RuleEdit.notThis(row.pos(), item.item()));
                }
            });
            case TAG -> part.click(() -> tagOf = item.item());
            case WANT -> part.click(() -> send.accept(new StoragePayloads.PageWant(row.pos(), item.item(), on ? 0 : WANT_START)));
            case ICON -> part.click(() -> {
                send.accept(StoragePayloads.LabelSet.icon(row.pos(), item.item()));
                open(Tab.CHESTS);
            });
            default -> {
            }
        }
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
            parts.wrapped(new Area(PANEL.x() + 12, PANEL.y() + 70, PANEL.w() - 24, 60), Component.translatable("menu.wrights.storage_pick_chest"), 0.9F, HoloStyle.MUTED);
            return;
        }
        int x = PANEL.x() + 4;
        // A machine has one role more: two rows of buttons, and what is round them moves a little to give them room.
        boolean twoRows = row.roles().isEmpty() && rolesOf(row).size() > ONE_ROW;
        parts.name(new Area(x, twoRows ? 36 : 37, 150, 9), rowName(row), 1F, HoloStyle.TEXT);
        parts.text(new Area(x, twoRows ? 45 : 48, 150, 8), !row.reachable() ? Component.translatable("menu.wrights.storage_not_loaded")
                : Component.translatable("menu.wrights.storage_slots", world.blockName(row.block()), row.used(), row.slots()), 0.75F, HoloStyle.MUTED);
        if (row.roles().isEmpty()) {
            roles(parts, row, x);
        } else {
            // Each of its tags has sides, and they are set where the block can be seen.
            parts.text(new Area(x, 61, 150, 9), Component.literal(summary(row)), 0.85F, HoloStyle.TEXT);
        }
        switch (row.role()) {
            case STORAGE -> {
                ChestFilter.Mode[] modes = {ChestFilter.Mode.REMEMBER, ChestFilter.Mode.PICK, ChestFilter.Mode.ANY};
                parts.choice("takes", twoRows ? new Area(x, 79, 150, 12) : new Area(x, 75, 150, 14), List.of(modes).indexOf(row.filter().mode()),
                        index -> send.accept(StoragePayloads.PageSet.mode(row.pos(), modes[index])),
                        Component.translatable("menu.wrights.storage_mode_remember"), Component.translatable("menu.wrights.storage_mode_pick"),
                        Component.translatable("menu.wrights.storage_mode_any"));
            }
            case REQUEST -> parts.text(new Area(x, twoRows ? 82 : 79, 150, 9), Component.translatable("menu.wrights.storage_keeps_these"), 0.85F, HoloStyle.LIGHT_CYAN);
            case MACHINE -> parts.text(new Area(x, twoRows ? 82 : 79, 150, 9), Component.translatable(row.roles().isEmpty() ? "menu.wrights.storage_feeds_these" : "menu.wrights.side_page_title"), 0.85F, HoloStyle.LIGHT_CYAN);
            default -> {
            }
        }
        if (row.role() == ChestRole.REQUEST && !row.filter().wanted().isEmpty()) {
            wants(parts, row);
        } else if (ruled(row) && !ruling && !row.filter().rules().isEmpty()) {
            lines(parts, row);
        } else if (ruled(row)) {
            Component plain = plain(row.filter());
            parts.wrapped(new Area(x, LINES.y() + 2, 150, 40), plain, 0.8F, HoloStyle.TEXT).tip(plain);
        } else if (!row.roles().isEmpty()) {
            parts.wrapped(new Area(x, LINES.y() + 2, 150, 55), Component.translatable("menu.wrights.side_page_text"), 0.8F, HoloStyle.MUTED);
        } else {
            boolean low = row.role() != ChestRole.DUMP && row.role() != ChestRole.SUPPLY;
            parts.wrapped(new Area(x, low ? LINES.y() + 2 : twoRows ? 82 : 79, 150, low ? 40 : 52), Component.translatable(helpKey(row)), 0.8F, HoloStyle.MUTED);
        }
        adds(parts, row, x);
        parts.text(new Area(x, 155, 60, 9), Component.translatable("menu.wrights.storage_priority"), 0.9F, HoloStyle.LIGHT_CYAN).tip(Component.translatable("menu.wrights.storage_priority_tip"));
        parts.button("lower", new Area(x + 64, 151, 20, 14), Component.literal("-"), false,
                () -> send.accept(new StoragePayloads.PageSet(row.pos(), StoragePayloads.PageSet.PRIORITY, row.priority() - world.step()))).tip(Component.translatable("menu.wrights.storage_priority_tip"));
        parts.centered(new Area(x + 86, 155, 42, 9), Component.literal(Integer.toString(row.priority())), 1F, HoloStyle.TEXT);
        parts.button("higher", new Area(x + 130, 151, 20, 14), Component.literal("+"), false,
                () -> send.accept(new StoragePayloads.PageSet(row.pos(), StoragePayloads.PageSet.PRIORITY, row.priority() + world.step()))).tip(Component.translatable("menu.wrights.storage_priority_tip"));
        parts.button("rename", new Area(x + 94, NAME.y(), 26, 14), Component.translatable("menu.wrights.storage_rename"), false, this::rename)
                .tip(Component.translatable("menu.wrights.storage_rename_tip"));
        parts.add("icon", new Area(x + 122, NAME.y(), 28, 14), (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), pick == Pick.ICON, hover);
            if (row.icon() == null) {
                draw.centered(Component.literal("?"), at.x() + at.w() / 2F, at.y() + 3, at.w(), 1F, HoloStyle.MUTED);
            } else {
                draw.item(new ItemStack(BuiltInRegistries.ITEM.get(row.icon())), at.x() + at.w() / 2F, at.y() + 7, 11);
            }
        }).click(() -> pick(Pick.ICON)).tip(Component.translatable("menu.wrights.storage_icon_tip"));
        colors(parts, row, x);
        parts.button("show", new Area(x, 202, 74, 17), Component.translatable("menu.wrights.storage_show_world"), false, () -> show(row.pos()))
                .tip(Component.translatable("menu.wrights.storage_show_tip", coords(row.pos())));
        remove(parts, row, new Area(x + 76, 202, 74, 17));
    }

    private static List<ChestRole> rolesOf(StorageBoard.Row row) {
        return StorageClicks.roles(StorageBoard.fixedRole(row.block()), row.machine() || row.role() == ChestRole.MACHINE);
    }

    /** What the chest is for: a click changes it. A chest of the mod's own has its role built in. */
    private void roles(MenuParts parts, StorageBoard.Row row, int x) {
        ChestRole fixed = StorageBoard.fixedRole(row.block());
        List<ChestRole> roles = rolesOf(row);
        if (roles.size() > ONE_ROW) {
            // Two rows, so that the words can still be read.
            roles(parts, row, fixed, roles.subList(0, 3), x, 53, 12);
            roles(parts, row, fixed, roles.subList(3, roles.size()), x, 66, 12);
        } else {
            roles(parts, row, fixed, roles, x, 57, 15);
        }
    }

    private void roles(MenuParts parts, StorageBoard.Row row, @Nullable ChestRole fixed, List<ChestRole> roles, int x, int y, int high) {
        // Each as wide as its word needs, so that the words are as big as they can be.
        int[] needs = new int[roles.size()];
        int all = 0;
        for (int i = 0; i < needs.length; i++) {
            needs[i] = MenuParts.wide(Component.translatable(StorageTool.nameKey(roles.get(i)))) + 6;
            all += needs[i];
        }
        int room = 150 - 2 * (needs.length - 1);
        int from = x;
        for (int i = 0; i < needs.length; i++) {
            ChestRole role = roles.get(i);
            int wide = i == needs.length - 1 ? x + 150 - from : room * needs[i] / all;
            boolean on = role == row.role();
            boolean locked = role == ChestRole.MACHINE && !on && Minecraft.getInstance() != null && BuildModes.lockedKey(com.wrights.logistics.StorageEdits.MACHINES) != null;
            Component label = Component.translatable(StorageTool.nameKey(role));
            parts.add("role/" + role.id(), new Area(from, y, wide, high), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), on, hover && !on && !locked);
                draw.centered(label, at.x() + at.w() / 2F, at.y() + (high - 7) / 2F, at.w() - 4, 0.9F, locked ? HoloStyle.MUTED : StorageTool.color(role));
            }).click(on ? null : () -> send.accept(StoragePayloads.PageSet.role(row.pos(), role)))
                    .tip(Component.translatable(fixed != null ? "commands.wrights.storage.role_fixed" : "hud.wrights.storage_role_tip_" + role.id()))
                    .lock(locked ? com.wrights.research.Research.needs(com.wrights.logistics.StorageEdits.MACHINES) : null);
            from += wide + 2;
        }
    }

    /** The buttons under the rules: an item more, an item tag more, and the whole list with its order. */
    private void adds(MenuParts parts, StorageBoard.Row row, int x) {
        if (row.role() == ChestRole.REQUEST) {
            parts.button("add", new Area(x, 135, 74, 14), Component.translatable("menu.wrights.storage_add_item"), pick == Pick.WANT, () -> pick(Pick.WANT))
                    .tip(Component.translatable("menu.wrights.storage_add_want_tip"));
            return;
        }
        if (row.role() != ChestRole.STORAGE && row.role() != ChestRole.MACHINE || !row.roles().isEmpty()) {
            return;
        }
        parts.button("add", new Area(x, 135, 44, 14), Component.translatable("menu.wrights.storage_add_item"), pick == Pick.RULE, () -> adding(row, Pick.RULE))
                .tip(Component.translatable("menu.wrights.storage_add_item_tip"));
        parts.button("add_tag", new Area(x + 46, 135, 58, 14), Component.translatable("menu.wrights.storage_add_tag"), pick == Pick.TAG, () -> adding(row, Pick.TAG))
                .tip(Component.translatable("menu.wrights.storage_add_tag_tip"));
        if (ruled(row)) {
            parts.button("rules", new Area(x + 106, 135, 44, 14), Component.translatable("menu.wrights.rules", row.filter().rules().size()), ruling, () -> {
                boolean next = !ruling;
                open(Tab.CHESTS);
                ruling = next;
            }).tip(Component.translatable("menu.wrights.rules_tip"));
        }
    }

    /** A chest that takes anything or remembers gets a list of rules first: it starts with what the chest keeps now. */
    private void adding(StorageBoard.Row row, Pick next) {
        if (!row.filter().ruled()) {
            send.accept(StoragePayloads.PageSet.mode(row.pos(), ChestFilter.Mode.PICK));
        }
        pick(next);
    }

    /** The rules from the top, three in sight: Take or Not, and what. */
    private void lines(MenuParts parts, StorageBoard.Row row) {
        List<ChestFilter.Rule> rules = row.filter().rules();
        boolean[] dead = FilterRules.neverReached(rules, world::tagItems);
        lineScroll = Mth.clamp(lineScroll, 0, Math.max(0, rules.size() * LINE_STEP - LINES.h()));
        parts.scroll(LINES, rules.size() * LINE_STEP, lineScroll, LINE_STEP, value -> lineScroll = value);
        for (int i = lineScroll / LINE_STEP; i < rules.size() && i * LINE_STEP - lineScroll < LINES.h(); i++) {
            ChestFilter.Rule rule = rules.get(i);
            int index = i;
            int y = LINES.y() + i * LINE_STEP - lineScroll;
            String id = (rule.tag() ? "#" : "") + rule.id();
            String name = ruleName(rule);
            boolean never = dead[i];
            parts.add("line/" + id, new Area(LINES.x() + 30, y, LINES.w() - 46, LINE_STEP - 1), (draw, at, hover) -> {
                draw.item(StorageTool.ruleIcon(rule), at.x() + 6, at.y() + 6, 10);
                draw.text(draw.cut(name, at.w() - 14, 0.8F), at.x() + 14, at.y() + 3, at.w() - 14, 0.8F, never ? HoloStyle.MUTED : HoloStyle.TEXT);
            }).tip(never ? Component.translatable("menu.wrights.rule_never") : Component.literal(name));
            parts.add("flip/" + id, new Area(LINES.x(), y, 28, LINE_STEP - 1), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
                draw.centered(Component.translatable(rule.take() ? "menu.wrights.rule_take" : "menu.wrights.rule_not"), at.x() + at.w() / 2F, at.y() + 3, at.w() - 4, 0.8F,
                        never ? HoloStyle.MUTED : rule.take() ? MenuParts.GOOD : MenuParts.BAD);
            }).click(() -> send.accept(StoragePayloads.RuleEdit.flip(row.pos(), index))).tip(Component.translatable(rule.take() ? "menu.wrights.rule_flip_not_tip" : "menu.wrights.rule_flip_take_tip"));
            parts.button("drop/" + id, new Area(LINES.x() + LINES.w() - 14, y, 14, LINE_STEP - 1), Component.literal("x"), false,
                    () -> send.accept(StoragePayloads.RuleEdit.remove(row.pos(), index))).tip(Component.translatable("menu.wrights.rule_drop_tip", name));
        }
        parts.clip(null);
    }

    /** What a request chest is kept filled with, three in sight: the item, and minus and plus round how many. */
    private void wants(MenuParts parts, StorageBoard.Row row) {
        List<java.util.Map.Entry<ResourceLocation, Integer>> wanted = List.copyOf(row.filter().wanted().entrySet());
        lineScroll = Mth.clamp(lineScroll, 0, Math.max(0, wanted.size() * LINE_STEP - LINES.h()));
        parts.scroll(LINES, wanted.size() * LINE_STEP, lineScroll, LINE_STEP, value -> lineScroll = value);
        for (int i = lineScroll / LINE_STEP; i < wanted.size() && i * LINE_STEP - lineScroll < LINES.h(); i++) {
            ResourceLocation item = wanted.get(i).getKey();
            int count = wanted.get(i).getValue();
            int y = LINES.y() + i * LINE_STEP - lineScroll;
            String itemName = world.itemName(item);
            parts.add("want/" + item, new Area(LINES.x(), y, LINES.w() - 66, LINE_STEP - 1), (draw, at, hover) -> {
                draw.item(new ItemStack(BuiltInRegistries.ITEM.get(item)), at.x() + 6, at.y() + 6, 10);
                draw.text(draw.cut(itemName, at.w() - 14, 0.8F), at.x() + 14, at.y() + 3, at.w() - 14, 0.8F, HoloStyle.TEXT);
            }).tip(Component.translatable("menu.wrights.storage_want_tip", itemName, WrightsUi.count(count)));
            parts.button("fewer/" + item, new Area(LINES.x() + LINES.w() - 64, y, 14, LINE_STEP - 1), Component.literal("-"), false,
                    () -> send.accept(new StoragePayloads.PageWant(row.pos(), item, Math.max(0, count - world.step())))).tip(Component.translatable("menu.wrights.storage_want_fewer_tip"));
            parts.centered(new Area(LINES.x() + LINES.w() - 49, y + 3, 34, 9), Component.literal(WrightsUi.count(count)), 0.8F, HoloStyle.TEXT);
            parts.button("more/" + item, new Area(LINES.x() + LINES.w() - 14, y, 14, LINE_STEP - 1), Component.literal("+"), false,
                    () -> send.accept(new StoragePayloads.PageWant(row.pos(), item, Math.min(StoragePayloads.MAX_COUNT, count + world.step()))))
                    .tip(Component.translatable("menu.wrights.storage_want_more_tip"));
        }
        parts.clip(null);
    }

    /** The colour of the name on the chest's front. */
    private void colors(MenuParts parts, StorageBoard.Row row, int x) {
        parts.text(new Area(x, 188, 34, 9), Component.translatable("menu.wrights.storage_label"), 0.85F, HoloStyle.LIGHT_CYAN);
        for (int i = 0; i < COLORS.length; i++) {
            int color = COLORS[i];
            boolean on = row.color() == color;
            parts.add("color/" + color, new Area(x + 38 + i * 16, 185, 14, 14), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, on ? HoloStyle.TEXT : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
                draw.rect(at.x() + 3, at.y() + 3, at.w() - 6, at.h() - 6, com.wrights.logistics.ChestLabel.textColor(color, StorageTool.color(row.role())));
            }).click(() -> send.accept(StoragePayloads.LabelSet.color(row.pos(), color)))
                    .tip(Component.translatable(color < 0 ? "menu.wrights.storage_label_role_tip" : "menu.wrights.storage_label_tip"));
        }
    }

    private void remove(MenuParts parts, StorageBoard.Row row, Area at) {
        boolean armed = row.pos().equals(removing) && world.now() < removeUntil;
        if (StorageBoard.fixedRole(row.block()) != null) {
            // One of the mod's own chests: its tag stays for as long as the chest stands.
            parts.button("remove", at, Component.translatable("menu.wrights.storage_remove"), false, () -> { })
                    .lock(Component.translatable("commands.wrights.storage.role_fixed"));
            return;
        }
        parts.button("remove", at, Component.translatable(armed ? "menu.wrights.storage_remove_sure" : "menu.wrights.storage_remove"), armed, () -> {
            if (armed) {
                send.accept(new StoragePayloads.PageSet(row.pos(), StoragePayloads.PageSet.REMOVE, 0));
                choose(null);
            } else {
                removing = row.pos();
                removeUntil = world.now() + CONFIRM_MILLIS;
            }
        }).tip(Component.translatable("menu.wrights.storage_remove_tip"));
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

    // ------------------------------------------------------------------ what is wrong

    /**
     * One thing to put right.
     *
     * @param at     the chest or port it is about, which a click shows in the world, or null
     * @param chest  that is one of the chests in the list
     * @param counts it is a fault. Wrights that are only busy are told of and not counted
     */
    private record Problem(String id, Component line, Component more, int color, @Nullable GlobalPos at, boolean chest, boolean counts) {
    }

    private List<Problem> problems(StoragePayloads.PageView view) {
        List<Problem> problems = new ArrayList<>();
        if (!view.held().isEmpty() && view.heldPort().isPresent()) {
            StorageBoard.Stuck first = view.held().getFirst();
            Component line = Component.translatable(view.held().size() > 1 ? "menu.wrights.storage_held_more" : "menu.wrights.storage_held",
                    coords(view.heldPort().get()), WrightsUi.count(first.count()), world.itemName(first.item()), view.held().size() - 1);
            problems.add(new Problem("held", line, Component.translatable("menu.wrights.storage_held_tip", all(view.held())), MenuParts.BAD, view.heldPort().get(), false, true));
            if (view.heldMore() > 0) {
                Component more = Component.translatable("menu.wrights.storage_held_ports", view.heldMore());
                problems.add(new Problem("held_more", more, more, MenuParts.BAD, null, false, true));
            }
        }
        java.util.Collection<StoragePayloads.WaitView> waits = StorageTool.waits();
        for (StorageBoard.Stuck stuck : view.noRoom()) {
            // A chest that waits because of it says so itself.
            if (waits.stream().noneMatch(wait -> wait.reason() == com.wrights.logistics.WaitReason.NO_ROOM && wait.item().filter(stuck.item()::equals).isPresent())) {
                problems.add(new Problem("no_room/" + stuck.item(), Component.translatable("menu.wrights.storage_no_room", world.itemName(stuck.item()), WrightsUi.count(stuck.count())),
                        Component.translatable("menu.wrights.storage_no_room_tip", all(List.of(stuck))), MenuParts.BAD, null, false, true));
            }
        }
        StorageBoard.Digital digital = view.digital().orElse(null);
        if (digital != null && digital.on() && digital.ticked() && !digital.reachable()) {
            problems.add(new Problem("digital", Component.translatable("menu.wrights.storage_digital_problem"), Component.translatable("menu.wrights.storage_digital_problem_tip", coords(digital.pos())),
                    MenuParts.BAD, digital.pos(), false, true));
        }
        // A fault comes before a crew that is only busy.
        for (boolean fault : new boolean[] {true, false}) {
            for (StoragePayloads.WaitView wait : waits) {
                if (wait.reason().warns() == fault) {
                    StorageBoard.Row row = row(view, wait.pos());
                    Component line = Component.translatable("menu.wrights.storage_waits", row == null ? world.say("menu.wrights.storage_chest") : rowName(row), StorageTool.waitText(wait, world::itemName));
                    Component more = row == null ? Component.translatable("menu.wrights.storage_at", coords(wait.pos()))
                            : Component.translatable("menu.wrights.storage_role_at", Component.translatable(StorageTool.nameKey(row.role())), coords(wait.pos()));
                    problems.add(new Problem("wait/" + wait.pos().pos().toShortString(), line, more, StorageTool.waitColor(wait), wait.pos(), row != null, fault));
                }
            }
        }
        return problems;
    }

    private String all(List<StorageBoard.Stuck> stuck) {
        return String.join(", ", stuck.stream().map(one -> WrightsUi.count(one.count()) + " " + world.itemName(one.item())).toList());
    }

    /** The first thing that is wrong, in one line under the chests. */
    private void strip(MenuParts parts, StoragePayloads.PageView view, List<Problem> problems) {
        if (problems.isEmpty()) {
            return;
        }
        Problem first = problems.getFirst();
        parts.add("strip", STRIP, (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, first.counts() ? first.color() : HoloStyle.INNER_EDGE);
            draw.text(draw.cut(first.line().getString(), at.w() - 52, 0.8F), at.x() + 5, at.y() + 5, at.w() - 52, 0.8F, first.color());
        }).tip(first.line());
        parts.button("fix", new Area(STRIP.x() + STRIP.w() - 42, STRIP.y() + 1, 41, 15), Component.translatable(first.counts() ? "menu.wrights.storage_fix" : "menu.wrights.storage_see"), false,
                () -> open(Tab.PROBLEMS)).onTop().tip(Component.translatable("menu.wrights.storage_fix_tip"));
    }

    private void problems(MenuParts parts, StoragePayloads.PageView view, List<Problem> problems) {
        if (problems.isEmpty()) {
            parts.centered(new Area(WIDE.x(), WIDE.y() + 60, WIDE.w(), 10), Component.translatable("menu.wrights.storage_no_problems"), 1F, MenuParts.GOOD);
            return;
        }
        int content = problems.size() * ROW_STEP - (ROW_STEP - ROW);
        problemScroll = Mth.clamp(problemScroll, 0, Math.max(0, content - WIDE.h()));
        parts.scroll(WIDE, content, problemScroll, ROW_STEP, value -> problemScroll = value);
        for (int i = problemScroll / ROW_STEP; i < problems.size() && i * ROW_STEP - problemScroll < WIDE.h(); i++) {
            problem(parts, view, problems.get(i), WIDE.y() + i * ROW_STEP - problemScroll);
        }
        parts.clip(null);
    }

    private void problem(MenuParts parts, StoragePayloads.PageView view, Problem problem, int y) {
        int right = WIDE.x() + WIDE.w() - 4;
        MenuParts.Part line = parts.add("problem/" + problem.id(), new Area(WIDE.x(), y, WIDE.w() - 2, ROW), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, hover && problem.at() != null ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
            draw.rect(at.x() + 1, at.y() + 1, 3, at.h() - 2, problem.color());
            draw.text(problem.line(), at.x() + 9, at.y() + 3, 318, 0.9F, problem.color());
            draw.text(draw.cut(problem.more().getString(), 318, 0.75F), at.x() + 9, at.y() + 14, 318, 0.75F, HoloStyle.MUTED);
        }).tip(problem.more());
        if (problem.at() != null) {
            line.click(() -> show(problem.at()));
            parts.button("look/" + problem.id(), new Area(right - 40, y + 2, 40, 20), Component.translatable("menu.wrights.storage_show"), false, () -> show(problem.at())).onTop()
                    .tip(Component.translatable("menu.wrights.storage_show_tip", coords(problem.at())));
        }
        if (problem.id().equals("held")) {
            parts.button("held/take", new Area(right - 84, y + 2, 42, 20), Component.translatable("menu.wrights.storage_held_take"), false,
                    () -> send.accept(new StoragePayloads.PageHeld(problem.at()))).onTop().tip(Component.translatable("menu.wrights.storage_held_take_tip"));
        } else if (problem.chest()) {
            parts.button("set/" + problem.id(), new Area(right - 84, y + 2, 42, 20), Component.translatable("menu.wrights.storage_set_up"), false, () -> {
                open(Tab.CHESTS);
                choose(problem.at());
            }).onTop().tip(Component.translatable("menu.wrights.storage_set_up_tip"));
        }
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
        public boolean digitalMod() {
            return com.wrights.storage.DigitalNetworks.ae2Loaded() || com.wrights.storage.DigitalNetworks.rsLoaded();
        }

        @Override
        public void open(String page) {
            MainMenu.open(page);
        }

        @Override
        public StorageBoard.Counts counts() {
            return StorageTool.counts();
        }

        @Override
        public Component tagLock() {
            return StorageTool.lockedKey() != null ? Component.translatable(StorageTool.lockedKey()) : ControllerHand.lock();
        }

        @Override
        public void tagTool() {
            if (!ControllerHand.take()) {
                return;
            }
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
