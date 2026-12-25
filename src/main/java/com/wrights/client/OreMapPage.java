package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.JobType;
import com.wrights.dig.DigMode;
import com.wrights.dig.DigPlan;
import com.wrights.drone.WrightHomes;
import com.wrights.energy.PortEnergy;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreChunk;
import com.wrights.ore.OreKind;
import com.wrights.ore.OreKinds;
import com.wrights.ore.OreLens;
import com.wrights.ore.SurveyArea;
import com.wrights.ore.RichFind;
import com.wrights.ore.SurveyFleet;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * The ores the wrights of a port have found: the chunks round it on the left, and what is in them on the right, to pick
 * from and to mine. The server sends the map when the page opens and again every second.
 */
final class OreMapPage implements MenuPage {
    /** An ore block the player carries. */
    record Carried(int slot, String kind) {
    }

    /** What the page needs from the game. A test gives it its own. */
    interface World {
        void send(CustomPacketPayload payload);

        /** Starts a job of that kind, after the question who goes if there is one. */
        void start(JobType type, CustomPacketPayload payload);

        /** Shows that project on the research map. */
        void research(ResearchNode node);

        boolean done(ResearchNode node);

        /** Why nothing can be started now, or null. */
        @Nullable
        Component lock();

        List<Carried> bag();

        ItemStack stack(int slot);

        /** Whether the player is in the world that port stands in. */
        boolean here(GlobalPos port);

        /** Closes the menu, and the next chest the player points at becomes that port's. */
        void chest(GlobalPos port);
    }

    private static final int RICH = 0xFFFFC83D;
    static final int ASK_TICKS = 20;
    static final int CHUNKS = WrightHomes.PORT_CHUNKS * 2 + 1;
    private static final int CELL = 26;
    private static final Area GRID = new Area(24, 38, CELL * CHUNKS, CELL * CHUNKS);
    private static final int X = 218;
    private static final int W = 238;
    private static final Area NAME = new Area(X, 36, W, 20);
    private static final int ROW = 14;
    private static final int LIST_Y = 59;
    private static final int LIST_BOTTOM = 152;
    private static final Area BAG = new Area(X, 132, W, 20);
    private static final Area PICK = new Area(X, 156, W, 64);
    private static final Area SURVEY = new Area(112, 228, 92, 22);
    private static final Area STATE = new Area(210, 227, 96, 25);

    /** The map as the server last sent it. */
    @Nullable
    private static OrePayloads.MapView heard;
    /** How many times the server was asked for a map, and how many answers came. They come in the order of the questions. */
    private static int asked;
    private static int answered;

    private final World world;
    private Optional<GlobalPos> port;
    @Nullable
    private MenuFrame frame;
    private int wait;
    private int scroll;

    /** @param port the placed port to show, or null for the player's nearest */
    OreMapPage(World world, @Nullable GlobalPos port) {
        this.world = world;
        this.port = Optional.ofNullable(port);
    }

    static OreMapPage live(@Nullable GlobalPos port) {
        return new OreMapPage(new Live(), port);
    }

    /** Why there is no ore map yet, or null. */
    @Nullable
    static Component locked() {
        Minecraft game = Minecraft.getInstance();
        return game == null || Research.has(game.player, ResearchNode.SURVEY) ? null : Research.needs(ResearchNode.SURVEY);
    }

    /** The map as it was last sent, when it is about that port. */
    @Nullable
    static OrePayloads.MapView of(GlobalPos port) {
        return heard != null && heard.port().equals(Optional.of(port)) ? heard : null;
    }

    /** The map as it was last sent, of any port, or null. */
    @Nullable
    static OrePayloads.MapView heard() {
        return heard;
    }

    static void hear(OrePayloads.MapView view) {
        heard = view;
        answered = Math.min(asked, answered + 1);
    }

    /** The number of a question that is sent now, for {@link #answered}. */
    static int asking() {
        return ++asked;
    }

    /** Whether what was last heard is the answer to that question or a later one. */
    static boolean answered(int question) {
        return answered >= question;
    }

    /** When the player leaves the world. Answers that were on their way never come. */
    static void reset() {
        forget();
        asked = 0;
        answered = 0;
    }

    static void forget() {
        heard = null;
    }

    @Override
    public Component title() {
        return text("title");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        forget();
        wait = 0;
    }

    @Override
    public void tick() {
        if (--wait <= 0) {
            ask();
        }
    }

    private void ask() {
        wait = ASK_TICKS;
        asking();
        world.send(new OrePayloads.MapAsk(port, WrightsClientConfig.digMode().ordinal()));
    }

    /** Does something on the server and asks what the map is after that. */
    private void send(CustomPacketPayload payload) {
        world.send(payload);
        ask();
    }

    @Nullable
    private OrePayloads.MapView view() {
        return heard == null || port.isPresent() && !port.equals(heard.port()) && heard.ports().contains(port.get()) ? null : heard;
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        OrePayloads.MapView view = view();
        if (view == null || view.port().isEmpty()) {
            parts.wrapped(new Area(100, 116, 280, 40), text(view == null ? "wait" : "no_port"), 1F, HoloStyle.MUTED);
            return;
        }
        grid(parts, view);
        name(parts, NAME, view, next -> {
            port = Optional.of(next);
            scroll = 0;
            ask();
        });
        list(parts, view);
        pick(parts, view);
        order(parts, view);
        survey(parts, view);
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("menu.wrights.ore_map_" + key, values);
    }

    /** The port the page is about. With more than one it is a button to the next. */
    static void name(MenuParts parts, Area place, OrePayloads.MapView view, java.util.function.Consumer<GlobalPos> to) {
        var at = view.port().get().pos();
        Component name = view.name().isBlank() ? text("port", at.getX(), at.getY(), at.getZ()) : Component.literal(view.name());
        if (view.ports().size() < 2) {
            parts.name(new Area(place.x(), place.y() + (place.h() - 9) / 2, place.w(), 9), name, 1F, HoloStyle.TEXT);
            return;
        }
        int next = (view.ports().indexOf(view.port().get()) + 1) % view.ports().size();
        parts.button("port", place, name, false, () -> to.accept(view.ports().get(next))).tip(text("next_port"));
    }

    // ------------------------------------------------------------------ the chunks

    private void grid(MenuParts parts, OrePayloads.MapView view) {
        Map<Integer, OrePayloads.Tile> tiles = view.tiles().stream().collect(Collectors.toMap(tile -> place(tile.x(), tile.z()), tile -> tile, (one, other) -> one));
        Map<Integer, Float> air = new HashMap<>();
        view.air().forEach(each -> air.put(place(each.x(), each.z()), each.progress()));
        Set<String> picks = Set.copyOf(OreChips.picks());
        Set<String> wanted = new java.util.HashSet<>(picks);
        view.order().ifPresent(order -> order.wants().forEach(want -> wanted.add(want.kind())));
        for (int z = -WrightHomes.PORT_CHUNKS; z <= WrightHomes.PORT_CHUNKS; z++) {
            for (int x = -WrightHomes.PORT_CHUNKS; x <= WrightHomes.PORT_CHUNKS; x++) {
                int ring = Math.max(Math.abs(x), Math.abs(z));
                Area area = new Area(GRID.x() + (x + WrightHomes.PORT_CHUNKS) * CELL, GRID.y() + (z + WrightHomes.PORT_CHUNKS) * CELL, CELL - 1, CELL - 1);
                OrePayloads.Tile tile = tiles.get(place(x, z));
                Float done = air.get(place(x, z));
                ResearchNode opens = ring > view.radius() ? SurveyArea.opens(ring) : null;
                boolean home = ring == 0;
                MenuParts.Part part = parts.add("chunk/" + x + "/" + z, area, (draw, at, hover) -> tile(draw, at, tile, done, opens, home, picks, wanted, hover));
                part.tip(opens != null ? Research.needs(opens) : done != null ? text("flying") : tile == null ? text("unknown") : tip(tile.ores(), wanted));
                if (opens != null) {
                    part.click(() -> world.research(opens));
                }
            }
        }
    }

    private static int place(int x, int z) {
        return (x + 100) * 1000 + z + 100;
    }

    private static void tile(HoloDraw draw, Area at, @Nullable OrePayloads.Tile tile, @Nullable Float done, @Nullable ResearchNode opens, boolean home, Set<String> picks, Set<String> wanted, boolean hover) {
        draw.rect(at.x(), at.y(), at.w(), at.h(), hover ? HoloStyle.EDGE : HoloStyle.INNER_EDGE);
        draw.rect(at.x() + 0.5F, at.y() + 0.5F, at.w() - 1, at.h() - 1, HoloStyle.PANEL_BOTTOM);
        if (done != null) {
            float high = (at.h() - 1) * Math.clamp(done, 0.04F, 1F);
            draw.rect(at.x() + 0.5F, at.y() + at.h() - 0.5F - high, at.w() - 1, high, 0x6022E0F2);
        }
        if (tile != null) {
            float step = (at.w() - 1) / 16F;
            for (OreChunk.Dot dot : tile.ores().dots()) {
                boolean faded = !picks.isEmpty() && !picks.contains(dot.kind());
                draw.rect(at.x() + 0.5F + dot.x() * step - 0.25F, at.y() + 0.5F + dot.z() * step - 0.25F, 2, 2, (faded ? 0x60000000 : 0xFF000000) | color(dot.kind()));
            }
            if (RichFind.in(tile.ores(), wanted).isPresent()) {
                // A gold star in the corner.
                float x = at.x() + at.w() - 5;
                float y = at.y() + 5;
                draw.box(x - 4, y - 4, 8, 8, 4, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM);
                draw.line(x - 3, y, x + 3, y, 2, RICH);
                draw.line(x, y - 3, x, y + 3, 2, RICH);
            }
        } else if (opens != null) {
            draw.lock(at.x() + at.w() / 2F - 3.5F, at.y() + at.h() / 2F - 4, Ages.color(opens.age()));
        } else if (done == null) {
            draw.centered(Component.literal("?"), at.x() + at.w() / 2F, at.y() + at.h() / 2F - 4, at.w(), 1F, HoloStyle.MUTED);
        }
        if (home) {
            draw.rect(at.x() + at.w() / 2F - 3, at.y() + at.h() / 2F - 3, 6, 6, HoloStyle.CYAN);
            draw.rect(at.x() + at.w() / 2F - 2, at.y() + at.h() / 2F - 2, 4, 4, HoloStyle.PANEL_BOTTOM);
        }
    }

    private static int color(String kind) {
        return kind.isEmpty() ? OreKind.UNKNOWN_COLOR : OreKind.color(kind);
    }

    private static Component tip(OreChunk ores, Set<String> wanted) {
        if (ores.counts().isEmpty()) {
            return text("nothing");
        }
        MutableComponent tip = Component.empty();
        List<String> kinds = ordered(ores.counts().keySet());
        for (int i = 0; i < kinds.size(); i++) {
            tip.append(i == 0 ? "" : ", ").append(name(kinds.get(i))).append(" " + WrightsUi.count(ores.counts().get(kinds.get(i))));
        }
        RichFind.in(ores, wanted).ifPresent(vein -> tip.append(". ").append(text("rich", vein.getValue(), name(vein.getKey()))));
        return tip;
    }

    private static Component name(String kind) {
        return kind.isEmpty() ? OreKind.unknown() : OreKind.name(kind);
    }

    /** As the server lists them, with the unknown ones last. */
    private static List<String> ordered(Set<String> kinds) {
        List<String> known = OreChips.known();
        return kinds.stream().sorted(java.util.Comparator.<String>comparingInt(kind -> known.contains(kind) ? known.indexOf(kind) : Integer.MAX_VALUE)
                .thenComparing(java.util.Comparator.naturalOrder())).toList();
    }

    // ------------------------------------------------------------------ the kinds

    private void list(MenuParts parts, OrePayloads.MapView view) {
        Map<String, Integer> blocks = new HashMap<>();
        Map<String, Integer> veins = new HashMap<>();
        for (OrePayloads.Tile tile : view.tiles()) {
            tile.ores().counts().forEach((kind, count) -> blocks.merge(kind, count, Integer::sum));
            tile.ores().veins().forEach((kind, count) -> veins.merge(kind, count, Integer::sum));
        }
        Set<String> kinds = new LinkedHashSet<>(blocks.keySet());
        kinds.remove(OreChunk.UNKNOWN);
        kinds.addAll(OreChips.picks());
        List<String> rows = new ArrayList<>(ordered(kinds));
        if (blocks.containsKey(OreChunk.UNKNOWN)) {
            rows.add(OreChunk.UNKNOWN);
        }
        boolean deep = OreChips.level() >= OreLens.DEEP.level();
        if (deep) {
            bag(parts);
        }
        Area list = new Area(X, LIST_Y, W - 6, (deep ? BAG.y() - 3 : LIST_BOTTOM) - LIST_Y);
        if (rows.isEmpty()) {
            parts.wrapped(new Area(X, LIST_Y + 6, W, 30), text(view.tiles().isEmpty() ? "start" : "none_found"), 1F, HoloStyle.MUTED);
            return;
        }
        int content = rows.size() * ROW - 1;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - list.h()));
        parts.scroll(list, content, scroll, ROW, value -> scroll = value);
        for (int i = 0; i < rows.size(); i++) {
            int y = list.y() + i * ROW - scroll;
            if (y + ROW > list.y() && y < list.y() + list.h()) {
                String kind = rows.get(i);
                row(parts, new Area(X, y, list.w(), ROW - 1), kind, blocks.getOrDefault(kind, 0), veins.getOrDefault(kind, 0));
            }
        }
        parts.clip(null);
    }

    private void row(MenuParts parts, Area area, String kind, int blocks, int veins) {
        if (kind.isEmpty()) {
            OreLens next = OreLens.at(OreChips.level() + 1);
            Component needs = next == null ? Component.empty() : text("needs", Component.translatable(next.nameKey()));
            parts.add("unknown", area, (draw, at, hover) -> {
                square(draw, at, OreKind.UNKNOWN_COLOR);
                draw.text(text("unknown_count", WrightsUi.count(blocks)), at.x() + 24, at.y() + 3, 100, 0.9F, HoloStyle.MUTED);
                draw.text(needs, at.x() + 130, at.y() + 3, at.w() - 132, 0.9F, HoloStyle.MUTED);
            });
            return;
        }
        boolean on = OreChips.picks().contains(kind);
        parts.add("ore/" + kind, area, (draw, at, hover) -> {
            if (hover) {
                draw.rect(at.x(), at.y(), at.w(), at.h(), 0x3022E0F2);
            }
            draw.framed(at.x() + 1, at.y() + 2, 9, 9, 1, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, on ? HoloStyle.CYAN : HoloStyle.EDGE);
            if (on) {
                draw.rect(at.x() + 3, at.y() + 4, 5, 5, HoloStyle.CYAN);
            }
            square(draw, at, OreKind.color(kind));
            draw.text(name(kind), at.x() + 24, at.y() + 3, 130, 1F, on ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            Component count = Component.literal(WrightsUi.count(blocks));
            float wide = Math.min(50, draw.font.width(count));
            draw.text(count, at.x() + at.w() - 3 - wide, at.y() + 3, wide, 1F, HoloStyle.TEXT);
        }).click(() -> send(new OrePayloads.Pick(kind))).tip(text("kind_tip", WrightsUi.count(blocks), WrightsUi.count(veins)));
    }

    private static void square(HoloDraw draw, Area at, int color) {
        draw.rect(at.x() + 14, at.y() + 3, 7, 7, 0xFF000000 | color);
    }

    /** Ore blocks the player carries. A click looks for that kind too, also when none was found. */
    private void bag(MenuParts parts) {
        parts.text(new Area(BAG.x(), BAG.y() + 6, 60, 9), text("add"), 0.9F, HoloStyle.LIGHT_CYAN);
        List<Carried> carried = world.bag().stream().filter(each -> !OreChips.picks().contains(each.kind())).limit(8).toList();
        if (carried.isEmpty()) {
            parts.text(new Area(BAG.x() + 64, BAG.y() + 6, BAG.w() - 66, 9), text("add_how"), 0.8F, HoloStyle.MUTED);
        }
        for (int i = 0; i < carried.size(); i++) {
            Carried ore = carried.get(i);
            parts.add("add/" + ore.kind(), new Area(BAG.x() + 64 + i * 22, BAG.y(), 20, 20), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
                draw.item(world.stack(ore.slot()), at.x() + at.w() / 2F, at.y() + at.h() / 2F, 16);
            }).click(() -> send(new OrePayloads.MapAdd(ore.slot()))).tip(text("add_tip", OreKind.name(ore.kind())));
        }
    }

    // ------------------------------------------------------------------ what is picked

    private void pick(MenuParts parts, OrePayloads.MapView view) {
        parts.panel(PICK, HoloStyle.INNER_EDGE);
        List<String> picks = OreChips.picks();
        int x = PICK.x() + 6;
        int w = PICK.w() - 12;
        if (picks.isEmpty()) {
            parts.text(new Area(x, PICK.y() + 5, w, 9), OreChips.most() == 0 ? Component.translatable("menu.wrights.ore_no_lens") : text("no_pick"), 1F, HoloStyle.MUTED);
        } else {
            MutableComponent names = Component.empty();
            for (int i = 0; i < picks.size(); i++) {
                names.append(i == 0 ? "" : ", ").append(OreKind.name(picks.get(i)));
            }
            parts.name(new Area(x, PICK.y() + 5, w, 9), text("your_pick", names), 1F, HoloStyle.TEXT).tip(names);
        }
        OrePayloads.Plan plan = view.plan();
        parts.text(new Area(x, PICK.y() + 17, w - 88, 9), text("blocks", WrightsUi.count(plan.blocks()), WrightsUi.count(plan.veins())), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.text(new Area(x, PICK.y() + 29, w - 88, 9), cost(plan), 0.9F, plan.blocks() > 0 && plan.energy() < 0 ? JobText.WAITS : HoloStyle.LIGHT_CYAN);
        DigMode[] modes = DigMode.values();
        List<Area> places = QuickEditLayout.split(new Area(x, PICK.y() + 40, w, 20), modes.length, 3);
        for (DigMode mode : modes) {
            parts.button("dig/" + mode.id(), places.get(mode.ordinal()), Component.translatable(DigCards.key(mode, "")), mode == WrightsClientConfig.digMode(), () -> {
                WrightsClientConfig.setDigMode(mode);
                ask();
            }).lock(DigCards.lock(mode));
        }
    }

    /** Opens the port's standing order, or makes one from what is picked. */
    private void order(MenuParts parts, OrePayloads.MapView view) {
        boolean has = view.order().isPresent();
        Component lock = !world.done(ResearchNode.STANDING_ORDER) ? Research.needs(ResearchNode.STANDING_ORDER)
                : !has && OreChips.picks().isEmpty() ? Component.translatable("message.wrights.ore_map_no_pick") : null;
        parts.button("order", new Area(PICK.x() + PICK.w() - 90, PICK.y() + 16, 84, 20), text(has ? "order_see" : "order"), has,
                () -> frame.open(new OreOrderPage(world, view.port().get()))).lock(lock).tip(has ? view.order().get().text() : text("order_tip"));
    }

    private static Component cost(OrePayloads.Plan plan) {
        if (plan.blocks() == 0) {
            return Component.empty();
        }
        if (plan.energy() < 0) {
            return plan.energy() == OrePayloads.Plan.NO_POWER ? Component.translatable("menu.wrights.dig_no_power") : text("nobody");
        }
        Component time = DigCards.time(new DigPlan(WrightsClientConfig.digMode(), List.of(), 0, plan.energy(), plan.ticks(), 0));
        MutableComponent cost = Component.empty().append(PortEnergy.fe((int) Math.min(Integer.MAX_VALUE, plan.energy())));
        return time == null ? cost : cost.append(", ").append(time);
    }

    private void survey(MenuParts parts, OrePayloads.MapView view) {
        boolean on = view.state() != SurveyFleet.State.NONE;
        int side = view.radius() * 2 + 1;
        long done = view.tiles().stream().filter(tile -> Math.max(Math.abs(tile.x()), Math.abs(tile.z())) <= view.radius()).count();
        Component lock = view.radius() < 0 ? Research.needs(ResearchNode.SURVEY) : world.lock() != null ? world.lock()
                : !on && done >= (long) side * side ? Component.translatable("message.wrights.survey_all_done") : null;
        parts.button("survey", SURVEY, text(on ? "survey_stop" : "survey"), on, () -> {
            OrePayloads.MapSurvey payload = new OrePayloads.MapSurvey(view.port(), !on);
            if (on) {
                send(payload);
            } else {
                world.start(JobType.SURVEY, payload);
                ask();
            }
        }).lock(lock).tip(text(on ? "survey_stop_tip" : "survey_tip"));
        if (on) {
            parts.wrapped(STATE, view.state().text(), 0.8F, view.state() == SurveyFleet.State.FLYING ? HoloStyle.LIGHT_CYAN : JobText.WAITS);
        }
    }

    @Override
    @Nullable
    public Action action() {
        OrePayloads.MapView view = view();
        if (view == null || view.port().isEmpty()) {
            return null;
        }
        Component lock = world.lock() != null ? world.lock() : OreChips.picks().isEmpty() ? Component.translatable("message.wrights.ore_map_no_pick")
                : view.mining() ? text("sending") : view.plan().blocks() == 0 ? text("none_here") : null;
        return new Action(text("mine"), lock, text("mine_tip"), () -> {
            world.start(JobType.ORES, new OrePayloads.MapMine(view.port().get(), WrightsClientConfig.digMode().ordinal(), WrightsClientConfig.droneCountFor(false)));
            ask();
        });
    }

    static final class Live implements World {
        @Override
        public void send(CustomPacketPayload payload) {
            PacketDistributor.sendToServer(payload);
        }

        @Override
        public void start(JobType type, CustomPacketPayload payload) {
            CrewAsk.send(type, false, payload);
        }

        @Override
        public void research(ResearchNode node) {
            Minecraft.getInstance().setScreen(MainMenu.research(node));
        }

        @Override
        public boolean done(ResearchNode node) {
            var player = Minecraft.getInstance().player;
            return player != null && Research.has(player, node);
        }

        @Override
        public Component lock() {
            return PlanActions.holds();
        }

        @Override
        public List<Carried> bag() {
            var player = Minecraft.getInstance().player;
            List<Carried> bag = new ArrayList<>();
            Set<String> kinds = new java.util.HashSet<>();
            for (int i = 0; player != null && i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                String kind = stack.isEmpty() ? null : OreKinds.of(Block.byItem(stack.getItem()).defaultBlockState());
                if (kind != null && kinds.add(kind)) {
                    bag.add(new Carried(i, kind));
                }
            }
            return bag;
        }

        @Override
        public ItemStack stack(int slot) {
            var player = Minecraft.getInstance().player;
            return player == null ? ItemStack.EMPTY : player.getInventory().getItem(slot);
        }

        @Override
        public boolean here(GlobalPos port) {
            var level = Minecraft.getInstance().level;
            return level != null && level.dimension().equals(port.dimension());
        }

        @Override
        public void chest(GlobalPos port) {
            var game = Minecraft.getInstance();
            if (here(port) && WrightsClientState.beginPortChest(port.pos())) {
                game.setScreen(null);
            }
        }
    }
}
