package com.wrights.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;

import com.wrights.WrightsClientConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.dig.DigMode;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreKind;
import com.wrights.ore.OreOrder;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The standing order of a port: the kinds it keeps in stock, how many of each, and how they are dug. A tab of Routines, and opened from the ore map. */
final class OreOrderPage implements MenuPage {
    /** What a new kind starts with, and what minus and plus add. */
    static final int STACK = 64;
    private static final int X = 24;
    private static final int W = 432;
    private static final int ROW = 22;
    private static final Area NAME = new Area(X, 47, 238, 20);
    private static final Area MAP = new Area(372, 34, 84, 20);
    private static final Area LIST = new Area(X, 71, W - 6, 86);
    private static final Area STATE = new Area(X, 162, W, 20);
    private static final int CHEST_W = 100;
    private static final Area MODES = new Area(X, 188, W, 20);
    private static final Area END = new Area(116, 228, 100, 22);

    private final OreMapPage.World world;
    /** The port asked for, or empty for the player's nearest. The first answer decides which that is, and then the page stays with it. */
    private Optional<GlobalPos> port;
    /** The server has said what the port's order is, and it is in {@link #wants}. */
    private boolean filled;
    /** The first question since the page was opened, since the player changed the order, or since another port was chosen. 0 before it is sent. */
    private int question;
    /** The order the server had when the page last looked, or null when there was none. */
    @Nullable
    private OrePayloads.Order known;
    /** The player changed the order here, so the next answer is what they asked for. */
    private boolean changed;
    private final Map<String, Integer> wants = new LinkedHashMap<>();
    private DigMode mode;
    @Nullable
    private MenuFrame frame;
    private int wait;
    private int scroll;
    /** Opened to change the order the port has: it shows that order and nothing more, and closes when it is saved. */
    private final boolean edit;
    /** The ore map was opened from here, so what is picked on it is meant for this order. */
    private boolean map;

    /** @param port the placed port to show, or null for the player's nearest */
    OreOrderPage(OreMapPage.World world, @Nullable GlobalPos port) {
        this(world, port, false);
    }

    OreOrderPage(OreMapPage.World world, @Nullable GlobalPos port, boolean edit) {
        this.edit = edit;
        this.world = world;
        this.port = Optional.ofNullable(port);
        mode = DigMode.KEEP;
    }

    /** Why there are no orders yet, or null. */
    @Nullable
    static Component locked() {
        Minecraft game = Minecraft.getInstance();
        return game == null || Research.has(game.player, ResearchNode.STANDING_ORDER) ? null : Research.needs(ResearchNode.STANDING_ORDER);
    }

    /** Whether the server has answered since then. What was heard before may be older than the order. */
    private boolean current() {
        return question > 0 && OreMapPage.answered(question);
    }

    /**
     * Takes in the port's order the first time it is known. After that the page holds what the player makes of it, unless
     * the order was changed on another page.
     */
    private void fill() {
        if (!current() || view() == null) {
            return;
        }
        port = view().port();
        OrePayloads.Order order = order();
        boolean load = !filled || !changed && order != null && !alike(order, known);
        filled = true;
        changed = false;
        known = order;
        if (!load) {
            return;
        }
        wants.clear();
        mode = order != null ? DigMode.at(order.mode()) : WrightsClientConfig.digMode();
        mode = mode.keeps() ? mode : DigMode.KEEP;
        if (order != null) {
            order.wants().forEach(want -> wants.put(want.kind(), want.want()));
        }
        addPicks();
    }

    /** The same kinds, numbers and way to dig. What is in stock does not count. */
    private static boolean alike(OrePayloads.Order one, @Nullable OrePayloads.Order other) {
        return other != null && one.mode() == other.mode() && numbers(one).equals(numbers(other));
    }

    private static Map<String, Integer> numbers(OrePayloads.Order order) {
        Map<String, Integer> numbers = new LinkedHashMap<>();
        order.wants().forEach(want -> numbers.put(want.kind(), want.want()));
        return numbers;
    }

    /** What is picked on the map comes in too, as far as the lens lets it. */
    private void addPicks() {
        if (edit && !map) {
            return;
        }
        for (String kind : OreChips.picks()) {
            if (wants.size() < OreChips.most()) {
                wants.putIfAbsent(kind, STACK);
            }
        }
    }

    @Nullable
    private OrePayloads.Order order() {
        OrePayloads.MapView view = view();
        return view == null ? null : view.order().orElse(null);
    }

    /** What the server said of the port of this page, or null when it has not or there is no port. */
    @Nullable
    private OrePayloads.MapView view() {
        OrePayloads.MapView view = OreMapPage.heard();
        return !filled && !current() || view == null || view.port().isEmpty() || port.isPresent() && !port.equals(view.port()) ? null : view;
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("menu.wrights.order_" + key, values);
    }

    @Override
    public boolean gone() {
        return locked() != null || port.isPresent() && PortTabs.gone(port.get());
    }

    @Override
    @Nullable
    public String place() {
        return edit ? null : "ore_order" + MenuPlaces.at(port.orElse(null));
    }

    @Override
    public Component title() {
        return RoutineTabs.title();
    }

    @Override
    public Component backLabel() {
        return edit ? Component.translatable("menu.wrights.edit_cancel") : MenuPage.super.backLabel();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        wait = 0;
        question = 0;
        changed = false;
        if (filled) {
            // Back from the ore map, perhaps with more picked.
            addPicks();
        }
    }

    @Override
    public void tick() {
        OrePayloads.MapView heard = OreMapPage.heard();
        if (port.isPresent() && current() && heard != null && !heard.ports().contains(port.get())) {
            // That port is gone.
            turnTo(Optional.empty());
        }
        if (--wait <= 0) {
            wait = OreMapPage.ASK_TICKS;
            int number = OreMapPage.asking();
            question = question == 0 ? number : question;
            world.send(new OrePayloads.MapAsk(port, mode.ordinal()));
        }
    }

    /** Another port has an order of its own, so what was written for the one before does not come along. */
    private void turnTo(Optional<GlobalPos> next) {
        port = next;
        filled = false;
        changed = false;
        question = 0;
        scroll = 0;
        wait = 0;
    }

    /** Changes the order on the server, and asks what it is after that. */
    private void send(GlobalPos at, List<OrePayloads.Want> list) {
        world.send(new OrePayloads.MapOrder(at, mode.ordinal(), list));
        changed = true;
        question = 0;
        wait = 0;
    }

    @Override
    public void parts(MenuParts parts) {
        RoutineTabs.add(parts, RoutineTabs.ORE_ORDERS, frame, true);
        OrePayloads.MapView view = view();
        if (view == null) {
            boolean none = OreMapPage.heard() != null && OreMapPage.heard().port().isEmpty();
            parts.wrapped(new Area(100, 116, 280, 40), Component.translatable(none ? "menu.wrights.ore_map_no_port" : "menu.wrights.storage_asking"), 1F, HoloStyle.MUTED);
            return;
        }
        fill();
        GlobalPos at = view.port().get();
        parts.text(new Area(X, 37, 340, 9), text("lead"), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.button("ore_map", MAP, Component.translatable("menu.wrights.ore_map_title"), false, () -> {
            map = true;
            if (frame != null) {
                frame.open(new OreMapPage(world, at));
            }
        }).tip(text("map_tip"));
        OreMapPage.name(parts, NAME, view, next -> {
            turnTo(Optional.of(next));
            tick();
        });
        OrePayloads.Order order = order();
        List<String> kinds = List.copyOf(wants.keySet());
        if (kinds.isEmpty()) {
            parts.text(new Area(X, LIST.y() + 6, W, 9), text("empty"), 1F, HoloStyle.MUTED);
        }
        int content = Math.max(1, kinds.size() * ROW - 2);
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
        parts.scroll(LIST, content, scroll, ROW, value -> scroll = value);
        for (int i = 0; i < kinds.size(); i++) {
            int y = LIST.y() + i * ROW - scroll;
            if (y + ROW > LIST.y() && y < LIST.y() + LIST.h()) {
                row(parts, y, kinds.get(i), order);
            }
        }
        parts.clip(null);
        if (order != null) {
            boolean chest = needsChest(order);
            parts.text(new Area(STATE.x(), STATE.y() + 6, STATE.w() - (chest ? CHEST_W + 8 : 0), 9), order.text(), 1F, order.waits() ? JobText.WAITS : HoloStyle.LIGHT_CYAN);
            if (chest) {
                parts.button("chest", new Area(STATE.x() + STATE.w() - CHEST_W, STATE.y(), CHEST_W, STATE.h()), text("chest"), false, () -> world.chest(at)).lock(world.lock() != null ? world.lock() : world.here(at) ? null : text("chest_world")).tip(text("chest_tip"));
            }
            parts.button("end", END, text("end"), false, () -> {
                send(at, List.of());
                wants.clear();
            }).lock(world.lock()).tip(text("end_tip"));
        }
        List<DigMode> modes = java.util.Arrays.stream(DigMode.values()).filter(DigMode::keeps).toList();
        List<Area> places = QuickEditLayout.split(MODES, modes.size(), 3);
        for (int i = 0; i < modes.size(); i++) {
            DigMode each = modes.get(i);
            parts.button("dig/" + each.id(), places.get(i), Component.translatable(DigCards.key(each, "")), each == mode, () -> mode = each).lock(DigCards.lock(each));
        }
    }

    /** It waits because the port has nowhere to put the ore. */
    private static boolean needsChest(OrePayloads.Order order) {
        return order.waits() && order.text().getContents() instanceof TranslatableContents text && text.getKey().equals("message.wrights.order_no_chest");
    }

    private void row(MenuParts parts, int y, String kind, @Nullable OrePayloads.Order order) {
        OrePayloads.Want now = order == null ? null : order.wants().stream().filter(want -> want.kind().equals(kind)).findFirst().orElse(null);
        Component name = OreKind.name(kind);
        parts.add("kind/" + kind, new Area(X, y, 250, ROW - 2), (draw, at, hover) -> {
            draw.rect(at.x() + 2, at.y() + 6, 7, 7, 0xFF000000 | OreKind.color(kind));
            draw.text(name, at.x() + 14, at.y() + 6, 120, 1F, HoloStyle.TEXT);
            if (now != null) {
                draw.text(text("have", WrightsUi.count(now.have())), at.x() + 140, at.y() + 6, 108, 0.9F, now.have() < now.want() ? HoloStyle.MUTED : HoloStyle.LIGHT_CYAN);
            }
        });
        parts.count(X + 296, y, new MenuNumber("want/" + kind, "", null, 1, OreOrder.MOST, () -> wants.getOrDefault(kind, STACK), value -> {
            if (wants.containsKey(kind)) {
                wants.put(kind, step(wants.get(kind), value));
            }
        }), STACK);
        parts.button("remove/" + kind, new Area(X + W - 28, y, 20, 20), Component.literal("x"), false, () -> wants.remove(kind)).tip(text("remove", name));
    }

    /** From 1, plus goes to 64 and not to 65. */
    private static int step(int old, int value) {
        return Math.clamp(old == 1 && value == STACK + 1 ? STACK : value, 1, OreOrder.MOST);
    }

    private List<OrePayloads.Want> wanted() {
        List<OrePayloads.Want> list = new ArrayList<>();
        wants.forEach((kind, count) -> list.add(new OrePayloads.Want(kind, 0, count)));
        return list;
    }

    private boolean same(OrePayloads.Order order) {
        return numbers(order).equals(wants) && order.mode() == mode.ordinal();
    }

    @Override
    @Nullable
    public Action action() {
        OrePayloads.MapView view = view();
        if (view == null) {
            return null;
        }
        fill();
        OrePayloads.Order order = order();
        Component lock = world.lock() != null ? world.lock() : !changed && !current() ? Component.translatable("menu.wrights.storage_asking") : wants.isEmpty() ? text("empty") : order != null && same(order) && !order.waits() ? text("same") : null;
        // What it waits for may be put right, or it has stopped: then the same order can be sent again.
        boolean paused = order != null && order.text().getContents() instanceof TranslatableContents text && text.getKey().equals("menu.wrights.routine_paused");
        return new Action(paused && same(order) ? Component.translatable("menu.wrights.jobs_go_on") : text(order == null ? "start" : same(order) && order.waits() ? "again" : "change"), lock, () -> {
            send(view.port().get(), wanted());
            if (edit && frame != null) {
                frame.back();
            }
        });
    }
}
