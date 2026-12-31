package com.wrights.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.OwnStorage;
import com.wrights.logistics.PortStorage.Problem;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Stay;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.InventoryTidy.Went;
import com.wrights.tidy.TidyPort;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyWait;
import com.wrights.tidy.TidyRules.Mode;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyRules.Switch;
import com.wrights.platform.Ids;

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
    private static final int MISSING = 0x780A0C14;

    interface Does {
        /** The page opens. */
        void opened();

        void place(int slot, Place place);

        void turn(Switch which, boolean on);

        void now();

        /** Lights up a chest or a port in the world. */
        void show(BlockPos block);

        /** Draws the field where the player types what to look for. */
        void field(HoloDraw draw, Area at, boolean hover);

        /** The keys go to that field, which is empty at first. */
        void type();

        /** Empties the search field. */
        void clear();
    }

    /** What stands at the right while no place is picked. */
    private enum Side {
        HELP,
        /** The places the storage is made of. */
        USES,
        /** Where things went the last time, and what stayed. */
        WENT
    }

    /**
     * A line of a list at the right.
     *
     * @param at what a click shows in the world, or null
     */
    record Row(Component name, Component more, boolean warns, @Nullable GlobalPos at) {
    }

    /**
     * What the wrights are doing for the player.
     *
     * @param why  why none goes
     * @param pile how many items wait for room in the inventory
     */
    record Going(List<TidyPort.Way> ways, TidyWait why, int pile) {
        static final Going NONE = new Going(List.of(), TidyWait.NONE, 0);

        int count(boolean out) {
            return ways.stream().filter(way -> way.out() == out).mapToInt(way -> way.item().getCount()).sum();
        }
    }

    /** An item that can be picked. @param stored how many the player has, or 0 when none are known of */
    record Offer(ItemStack item, Component name, long stored) {
    }

    /** The list to pick an item from, right under the places. */
    private static final Area PICK = new Area(GRID_X, AREA.y() + 137, 19 * STEP, 14 + 2 * STEP + 1);
    static final int PICKS = 38;
    private static final int ROW = 20;
    /** So many rows have room, and one less with a button under them for the rest. */
    static final int ROWS = 5;

    /**
     * @param rules    how the places are kept, or null until the server has told
     * @param item     what lies in a place now
     * @param selected the place in the player's hand
     * @param done     what came of tidying just now, or null
     * @param storage  how the storage is
     * @param last     what came of tidying the last time while the page is open, or null
     * @param uses     the places the storage is made of
     * @param going    what is on its way
     * @param here     the dimension the player is in, or null
     * @param all      all items that fit what is typed
     * @param jei      items can be dragged here from JEI
     */
    record Look(@Nullable TidyRules rules, IntFunction<ItemStack> item, int selected, @Nullable Result done, Result storage, @Nullable Result last, List<OwnStorage.Use> uses, Going going,
            @Nullable ResourceKey<Level> here, Supplier<List<Offer>> all, boolean jei) {
        long ports() {
            return uses.stream().filter(use -> use.kind() == OwnStorage.Kind.PORT && use.problem() == Problem.OK).count();
        }
    }

    private final Does does;
    /** The place that shows at the right, or -1. */
    private int picked = -1;
    /** The list shows, to pick what the place keeps. */
    private boolean choosing;
    /** The list is of all items, not of those the player carries. */
    private boolean everything;
    private int pickPage;
    /** The order of what the player carries, held still while the list shows. */
    private final PickOrder.Still order = new PickOrder.Still();
    private Side side = Side.HELP;
    /** Which part of a long list shows. */
    private int page;

    TidyView(Does does) {
        this.does = does;
    }

    void open() {
        picked = -1;
        choosing = false;
        turn(Side.HELP);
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
        TidyWait wait = look.going().why();
        // Without a storage it does not matter who could carry.
        if (look.storage().trouble() == Trouble.NONE && wait != TidyWait.NONE) {
            return text("wait_" + wait.id());
        }
        if (!look.going().ways().isEmpty()) {
            int out = look.going().count(true);
            int in = look.going().count(false);
            boolean leaves = look.going().ways().stream().anyMatch(TidyPort.Way::out);
            boolean comes = look.going().ways().stream().anyMatch(way -> !way.out());
            return !comes ? text("way_out", out) : !leaves ? text("way_in", in) : text("way_both", out, in);
        }
        if (look.going().pile() > 0) {
            return text("pile", look.going().pile());
        }
        if (said.trouble() != Trouble.NONE) {
            Component trouble = said.trouble().names() ? text("trouble_" + said.trouble().id(), said.about().getHoverName()) : text("trouble_" + said.trouble().id());
            // The reasons are in the list beside it.
            return moved(said) ? moved("moved_but", said) : trouble;
        }
        return look.done() == null ? look.ports() > 0 ? text("ready_ports", look.ports()) : text("ready") : moved(said) ? moved("moved", said) : text("nothing");
    }

    private static boolean moved(Result said) {
        return said.stored() + said.fetched() > 0;
    }

    /** Names only what there was some of. */
    private static Component moved(String key, Result said) {
        return said.fetched() == 0 ? text(key + "_out", said.stored()) : said.stored() == 0 ? text(key + "_in", said.fetched()) : text(key, said.stored(), said.fetched());
    }

    static boolean warns(Look look) {
        if (look.storage().trouble() == Trouble.NONE && look.going().why() != TidyWait.NONE) {
            return true;
        }
        return look.going().ways().isEmpty() && (look.going().pile() > 0 || troubles(look));
    }

    private static boolean troubles(Look look) {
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
        if (picked >= 0) {
            picked(parts, look, rules);
        }
        if (choosing) {
            offers(parts, look);
            return;
        }
        boolean warns = warns(look);
        parts.wrapped(new Area(GRID_X, AREA.y() + 140, 166, 20), line(look), 1F, warns ? HangarView.AMBER : HoloStyle.LIGHT_CYAN).tip(warns ? line(look) : null);
        parts.button("tidy_now", new Area(GRID_X, AREA.y() + 163, 100, 20), text("now"), true, () -> {
            turn(Side.WENT);
            does.now();
        }).tip(text("now_tip")).lock(rules.inventory() || rules.hotbar() ? null : text("nothing_on"));
        parts.button("tidy_uses", new Area(GRID_X + 104, AREA.y() + 163, 58, 20), text("uses"), picked < 0 && side == Side.USES, () -> turn(picked < 0 && side == Side.USES ? Side.HELP : Side.USES))
                .tip(text("uses_tip"));
        toggle(parts, rules, Switch.TOOLS, new Area(RIGHT, AREA.y() + 154, WIDE, 13));
        toggle(parts, rules, Switch.AUTO_TIDY, new Area(RIGHT, AREA.y() + 170, WIDE / 2 - 1, 13));
        toggle(parts, rules, Switch.AUTO_FILL, new Area(RIGHT + WIDE / 2 + 1, AREA.y() + 170, WIDE / 2 - 1, 13));
        if (picked < 0 && side == Side.HELP) {
            help(parts);
        } else if (picked < 0) {
            List<Row> went = side == Side.WENT ? went(look) : List.of();
            list(parts, look, went.isEmpty() ? text("uses_title") : text("went_title"), went.isEmpty() ? uses(look) : went);
        }
    }

    private void turn(Side next) {
        side = next;
        page = 0;
        picked = -1;
        choosing = false;
    }

    // ------------------------------------------------------------------ the lists

    /** The places the storage is made of. */
    static List<Row> uses(Look look) {
        List<Row> rows = new ArrayList<>();
        for (OwnStorage.Use use : look.uses()) {
            boolean port = use.kind() == OwnStorage.Kind.PORT;
            Component name = port ? use.name() : text("use_" + use.kind().name().toLowerCase(java.util.Locale.ROOT));
            Component more = use.problem() != Problem.OK ? text("use_" + use.problem().name().toLowerCase(java.util.Locale.ROOT))
                    : port || use.kind() == OwnStorage.Kind.CHESTS ? text("use_ready_chests", use.chests()) : text("use_ready");
            rows.add(new Row(name, more, use.problem() != Problem.OK, use.at().orElse(null)));
        }
        return rows;
    }

    /** What is on its way, what is not as it should be, and then where things went and came from. */
    static List<Row> went(Look look) {
        List<Row> rows = new ArrayList<>();
        for (boolean out : new boolean[] {false, true}) {
            List<TidyPort.Way> ways = look.going().ways().stream().filter(way -> way.out() == out).toList();
            for (int i = 0; i < ways.size(); i++) {
                ItemStack item = ways.get(i).item();
                if (ways.subList(0, i).stream().noneMatch(way -> ItemStack.isSameItemSameComponents(way.item(), item))) {
                    int count = ways.stream().filter(way -> ItemStack.isSameItemSameComponents(way.item(), item)).mapToInt(way -> way.item().getCount()).sum();
                    rows.add(new Row(item.getHoverName(), text(out ? "row_out" : "row_in", count), false, null));
                }
            }
        }
        if (look.last() == null) {
            return rows;
        }
        for (Stay stay : look.last().stays()) {
            ItemStack item = about(look, stay);
            Row row = new Row(item.getHoverName(), why(stay.why()), true, null);
            if (!item.isEmpty() && !rows.contains(row)) {
                rows.add(row);
            }
        }
        for (Went went : look.last().went()) {
            // Of one kind of item it says which.
            Component stored = went.what().getString().isEmpty() ? Component.literal(Integer.toString(went.stored())) : text("went_item", went.stored(), went.what());
            Component fetched = went.what().getString().isEmpty() ? Component.literal(Integer.toString(went.fetched())) : text("went_item", went.fetched(), went.what());
            Component more = went.stored() > 0 && went.fetched() > 0 ? text("went_both", went.stored(), went.fetched()) : went.stored() > 0 ? text("went_in", stored) : text("went_out", fetched);
            rows.add(new Row(went.at().isEmpty() ? text("use_digital") : went.name(), more, false, went.at().orElse(null)));
        }
        return rows;
    }

    /** Why that place is not as the player wants it, or null. */
    @Nullable
    private static Stay stay(Look look, int slot) {
        return look.last() == null ? null : look.last().stays().stream().filter(each -> each.slot() == slot && !about(look, each).isEmpty()).findFirst().orElse(null);
    }

    /** What a place that is not as it should be is about, or nothing when that has changed since. */
    private static ItemStack about(Look look, Stay stay) {
        Place place = look.rules() == null ? Place.LOCKED : look.rules().place(stay.slot());
        ItemStack there = look.item().apply(stay.slot());
        return switch (place.mode()) {
            case FREE -> there;
            case LOCKED -> ItemStack.EMPTY;
            case KEEP -> !there.isEmpty() && !place.keeps(there) ? there : there.getCount() == place.count() ? ItemStack.EMPTY : place.item();
        };
    }

    static Component why(Trouble why) {
        return why.names() || why == Trouble.OFF ? text("why_" + why.id()) : text("trouble_" + why.id());
    }

    private void list(MenuParts parts, Look look, Component title, List<Row> rows) {
        int y = AREA.y() + 30;
        parts.text(new Area(RIGHT, y, WIDE, 10), title, 1.1F, HoloStyle.TEXT);
        if (rows.isEmpty()) {
            parts.wrapped(new Area(RIGHT, y + 16, WIDE, 40), look.storage().trouble() == Trouble.NONE ? text("wait") : text("trouble_" + look.storage().trouble().id()), 1F, HoloStyle.LIGHT_CYAN);
            return;
        }
        int each = rows.size() <= ROWS ? ROWS : ROWS - 1;
        int pages = (rows.size() + each - 1) / each;
        int now = Math.min(page, pages - 1);
        for (int i = 0; i < each && now * each + i < rows.size(); i++) {
            row(parts, look, rows.get(now * each + i), i, new Area(RIGHT, y + 15 + i * ROW, WIDE, ROW - 1));
        }
        if (pages > 1) {
            parts.button("tidy_more", new Area(RIGHT, y + 15 + each * ROW, WIDE, 20), text("more", now + 1, pages), false, () -> page = (now + 1) % pages);
        }
    }

    private void row(MenuParts parts, Look look, Row row, int index, Area area) {
        BlockPos at = row.at() == null ? null : row.at().pos();
        boolean here = at != null && row.at().dimension().equals(look.here());
        var tip = row.name().copy().append("\n").append(row.more());
        if (at != null) {
            tip.append("\n").append(here ? text("show", at.getX(), at.getY(), at.getZ()) : Component.translatable("menu.wrights.storage_elsewhere"));
        }
        parts.add("row_" + index, area, (draw, box, hover) -> {
            if (hover && here) {
                draw.rect(box.x() - 3, box.y() - 1, box.w() + 4, box.h(), HoloStyle.PANEL_SOLID);
            }
            draw.text(draw.cut(row.name().getString(), box.w(), 1F), box.x(), box.y(), box.w(), 1F, hover && here ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT);
            draw.text(draw.cut(row.more().getString(), box.w(), 0.85F), box.x(), box.y() + 9, box.w(), 0.85F, row.warns() ? HangarView.AMBER : HoloStyle.MUTED);
        }).click(here ? () -> does.show(at) : null).tip(tip);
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
        boolean off = !rules.covers(slot) || held && !place.keeps();
        var tip = name(slot).copy().append(": ").append(mode(place.mode())).append("\n").append(!rules.covers(slot) ? text("part_off") : held ? held(place) : about(place.mode()));
        if (place.keeps()) {
            tip.append("\n").append(text("keeps", place.count(), place.item().getHoverName()));
        }
        if (!there.isEmpty() && place.mode() == Mode.FREE && rules.stays(there)) {
            tip.append("\n").append(text("stays"));
        }
        Stay stay = stay(look, slot);
        if (stay != null) {
            tip.append("\n").append(why(stay.why()).copy().withStyle(net.minecraft.ChatFormatting.GOLD));
        }
        TidyPort.Way way = look.going().ways().stream().filter(each -> each.slot() == slot && (!each.out() || ItemStack.isSameItemSameComponents(each.item(), there))).findFirst().orElse(null);
        if (way != null) {
            tip.append("\n").append(text(way.out() ? "row_out" : "row_in", way.item().getCount()).copy().withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        parts.add("place_" + slot, place(slot), (draw, at, hover) -> {
            ItemStack shown = there.isEmpty() ? place.item() : there;
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, shown.isEmpty() ? HoloStyle.PANEL_BOTTOM : HoloStyle.ITEM_TOP, shown.isEmpty() ? HoloStyle.PANEL_SOLID : HoloStyle.ITEM_BOTTOM,
                    slot == picked ? HoloStyle.TEXT : hover ? HoloStyle.LIGHT_CYAN : stay != null ? HangarView.AMBER : edge(place.mode()));
            if (!shown.isEmpty()) {
                draw.item(shown, at.x() + 9, at.y() + 9, 16);
            }
            MenuParts.overItems(draw, () -> {
                if (off || there.isEmpty() && place.keeps()) {
                    // What is missing is faint, but still to be told from other items.
                    draw.rect(at.x() + 1, at.y() + 1, 16, 16, off ? SHADE : MISSING);
                }
                if (there.getCount() > 1) {
                    Component count = Component.literal(Integer.toString(there.getCount()));
                    float wide = draw.font.width(count) * 0.75F;
                    draw.text(count, at.x() + 17 - wide, at.y() + 11, wide, 0.75F, off ? HoloStyle.MUTED : HoloStyle.TEXT);
                }
                if (way != null) {
                    draw.rect(at.x() + 2, at.y() + 12, 4, 4, SHADE);
                    draw.rect(at.x() + 3, at.y() + 13, 2, 2, HoloStyle.LIGHT_CYAN);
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
        }).click(() -> pick(slot)).tip(tip.append("\n").append(text("place_tip")));
    }

    private static int edge(Mode mode) {
        return switch (mode) {
            case FREE -> FREE_EDGE;
            case LOCKED -> HoloStyle.EDGE;
            case KEEP -> HoloStyle.CYAN;
        };
    }

    private static Component held(Place place) {
        return text(place.keeps() ? "held_keep" : "held");
    }

    private void pick(int slot) {
        picked = slot;
        choosing = false;
    }

    /** That place is to hold a stack of this. What it holds of it already stays as it is. */
    private void keep(int slot, ItemStack item, TidyRules rules) {
        pick(slot);
        if (!rules.place(slot).keeps(item)) {
            does.place(slot, Place.stack(item));
        }
    }

    /** Closes the list to pick from. False when it does not show. */
    boolean back() {
        boolean was = choosing;
        choosing = false;
        return was;
    }

    boolean choosing() {
        return choosing;
    }

    /** Something else is typed. */
    void searched() {
        pickPage = 0;
    }

    /** Where JEI can drop an item: on each place, and on the list for the picked one. */
    Map<Area, Consumer<ItemStack>> ghosts(Look look) {
        TidyRules rules = look.rules();
        if (rules == null) {
            return Map.of();
        }
        Map<Area, Consumer<ItemStack>> spots = new LinkedHashMap<>();
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            int at = slot;
            spots.put(place(slot), item -> keep(at, item, rules));
        }
        if (choosing) {
            spots.put(PICK, item -> keep(picked, item, rules));
        }
        return spots;
    }

    /** Turns the pages of the list. */
    boolean wheel(double x, double y, double turn) {
        if (!choosing || !PICK.has(x, y)) {
            return false;
        }
        pickPage -= (int) Math.signum(turn);
        return true;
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
            parts.wrapped(new Area(RIGHT, under, WIDE, 30), text(look.jei() ? "choose_jei" : "choose"), 1F, HoloStyle.LIGHT_CYAN);
            if (!there.isEmpty()) {
                parts.wrapped(new Area(RIGHT, under + 30, WIDE, 20), text("choose_goes"), 1F, HangarView.AMBER);
            }
            parts.button("cancel", new Area(RIGHT, under + 51, WIDE, 14), text("cancel"), false, this::back);
            return;
        }
        if (place.keeps()) {
            kept(parts, place, under);
        } else {
            parts.wrapped(new Area(RIGHT, under, WIDE, 30), about(place.mode()), 1F, HoloStyle.LIGHT_CYAN);
            if (place.mode() == Mode.FREE && rules.stays(there) && !there.isEmpty()) {
                parts.wrapped(new Area(RIGHT, under + 30, WIDE, 20), text("stays"), 1F, HoloStyle.MUTED);
            }
        }
        Stay stay = stay(look, picked);
        Component note = stay != null ? why(stay.why()) : !rules.covers(picked) ? text("part_off") : picked == look.selected() ? held(place) : null;
        if (note != null) {
            parts.wrapped(new Area(RIGHT, AREA.y() + 134, WIDE, 20), note, 1F, stay == null && place.keeps() && rules.covers(picked) ? HoloStyle.MUTED : HangarView.AMBER);
        }
    }

    private void choose(Mode mode, Place place, ItemStack there) {
        choosing = false;
        if (mode == Mode.KEEP && !place.keeps() && there.isEmpty()) {
            offer();
            return;
        }
        if (mode != place.mode()) {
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
        parts.button("other", new Area(RIGHT, row + 22, WIDE, 20), text("other"), false, this::offer).tip(text("other_tip"));
    }

    // ------------------------------------------------------------------ the list to pick from

    private void offer() {
        choosing = true;
        everything = false;
        order.reset();
        does.clear();
        pickPage = 0;
    }

    /** One of each kind the player carries, in the order of {@link PickOrder}. */
    private List<Offer> carried(Look look) {
        List<Offer> kinds = new ArrayList<>();
        for (int i = 0; i < TidyRules.PLACES; i++) {
            ItemStack there = look.item().apply((i + TidyRules.HOTBAR) % TidyRules.PLACES);
            if (!there.isEmpty() && kinds.stream().noneMatch(one -> ItemStack.isSameItemSameComponents(one.item(), there))) {
                kinds.add(new Offer(there.copyWithCount(1), there.getHoverName(), 0));
            }
        }
        Function<Offer, ResourceLocation> id = one -> BuiltInRegistries.ITEM.getKey(one.item().getItem());
        List<ResourceLocation> sorted = order.of(kinds.stream().map(id).toList(), "",
                item -> Ids.item(item).getDescription().getString());
        kinds.sort(Comparator.comparingInt(one -> sorted.indexOf(id.apply(one))));
        kinds.replaceAll(one -> new Offer(one.item(), one.name(), order.amount(id.apply(one))));
        return kinds;
    }

    private void offers(MenuParts parts, Look look) {
        List<Offer> carried = carried(look);
        boolean all = everything || carried.isEmpty();
        List<Offer> offers = all ? look.all().get() : carried;
        parts.button("pick_carried", new Area(PICK.x(), PICK.y(), 60, 14), text("pick_carried"), !all, () -> tab(false)).lock(carried.isEmpty() ? text("pick_none") : null);
        parts.button("pick_all", new Area(PICK.x() + 62, PICK.y(), 60, 14), text("pick_all"), all, () -> tab(true));
        if (all) {
            parts.add("pick_search", new Area(PICK.x() + 126, PICK.y(), 122, 14), does::field).click(does::type);
        }
        int pages = Math.max(1, Math.ceilDiv(offers.size(), PICKS));
        pickPage = Math.clamp(pickPage, 0, pages - 1);
        if (pages > 1) {
            parts.button("pick_back", new Area(PICK.x() + 256, PICK.y(), 16, 14), Component.literal("<"), false, () -> pickPage--).lock(pickPage == 0 ? Component.translatable("menu.wrights.storage_first_page") : null);
            parts.centered(new Area(PICK.x() + 274, PICK.y() + 3, 48, 9), Component.translatable("menu.wrights.storage_page", pickPage + 1, pages), 0.9F, HoloStyle.TEXT);
            parts.button("pick_next", new Area(PICK.x() + 324, PICK.y(), 16, 14), Component.literal(">"), false, () -> pickPage++)
                    .lock(pickPage == pages - 1 ? Component.translatable("menu.wrights.storage_last_page") : null);
        }
        if (offers.isEmpty()) {
            parts.centered(new Area(PICK.x(), PICK.y() + 28, PICK.w(), 10), Component.translatable("menu.wrights.storage_no_match"), 1F, HoloStyle.MUTED);
        }
        for (int i = 0; i < PICKS && pickPage * PICKS + i < offers.size(); i++) {
            offer(parts, look, offers.get(pickPage * PICKS + i), i, new Area(PICK.x() + i % 19 * STEP, PICK.y() + 15 + i / 19 * STEP, STEP - 1, STEP - 1));
        }
    }

    private void tab(boolean all) {
        everything = all;
        pickPage = 0;
        if (all) {
            does.type();
        }
    }

    private void offer(MenuParts parts, Look look, Offer offer, int index, Area cell) {
        parts.add("pick_" + index, cell, (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.ITEM_TOP, HoloStyle.ITEM_BOTTOM, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
            draw.item(offer.item(), at.x() + at.w() / 2F, at.y() + at.h() / 2F, 14);
            if (offer.stored() > 0) {
                Component many = Component.literal(StoragePage.shortCount(offer.stored()));
                MenuParts.overItems(draw, () -> {
                    float wide = Math.min(at.w() - 2, draw.font.width(many) * 0.6F);
                    draw.text(many, at.x() + at.w() - 1 - wide, at.y() + at.h() - 6, wide, 0.6F, HoloStyle.TEXT);
                });
            }
        }).click(() -> keep(picked, offer.item(), look.rules())).tip(offer.name().copy().append("\n").append(text("pick_tip")));
    }

    private MenuParts.Part amount(MenuParts parts, String id, Area area, Component label, int slot, Place place, java.util.function.IntSupplier count) {
        return parts.button(id, area, label, false, () -> does.place(slot, Place.keep(place.item(), count.getAsInt()))).tip(text("step_tip"));
    }
}
