package com.wrights.client;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.CrewPayloads;
import com.wrights.network.PortPayloads;
import com.wrights.network.PortPayloads.Spot;
import com.wrights.platform.Ids;

/** The map of the player's placed ports, and what there is to know and to set about the one they click on. */
final class PortMapPage implements MenuPage {
    /** What the page needs from the game. A test gives it its own. */
    interface World {
        void send(CustomPacketPayload payload);

        String dimension();

        /** Where the player is, x and z, or null. */
        @Nullable
        double[] player();

        boolean showing(BlockPos port);

        /** Shows how far a port here reaches, or no longer. */
        void show(BlockPos port);

        /** Whether the player's game has the port here, so that its screen can be opened. */
        boolean sees(BlockPos port);

        /** Points a port here out for a few seconds. */
        void glow(BlockPos port);
    }

    private static final int ASK_TICKS = 20;
    static final Area MAP = new Area(24, 38, 246, 184);
    private static final Area SIDE = new Area(276, 38, 180, 184);
    private static final int X = SIDE.x() + 7;
    private static final int W = SIDE.w() - 14;
    private static final Area WRIGHTS = new Area(X, 155, W - 6, 41);
    private static final int ROW = 14;
    private static final int STAYS = 0xFFFFD24A;
    private static final int HIT = 20;

    private final World world;
    private final LongSupplier millis;
    private final PortMap map = new PortMap();
    @Nullable
    private MenuFrame frame;
    @Nullable
    private PortTabs.Chosen chosen;
    /** The dimension on the map, or null until the ports are known. */
    @Nullable
    private String shown;
    private boolean first = true;
    private int wait;
    private int scroll;
    private long before;
    private double dragX;
    private double dragY;

    /** @param chosen the port to open on, or null for the nearest */
    PortMapPage(World world, LongSupplier millis, @Nullable PortTabs.Chosen chosen) {
        this.world = world;
        this.millis = millis;
        this.chosen = chosen;
    }

    static PortMapPage live(@Nullable PortTabs.Chosen chosen) {
        return new PortMapPage(new Live(), net.minecraft.Util::getMillis, chosen);
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("menu.wrights.port_map_" + key, values);
    }

    @Override
    public String place() {
        return "port_map" + MenuPlaces.at(chosen);
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.front_hangar");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        wait = 0;
    }

    @Override
    public void tick() {
        if (--wait <= 0) {
            wait = ASK_TICKS;
            world.send(new PortPayloads.MapAsk());
            Spot port = spot();
            // Asking for the wrights loads the port's chunk, so one far away is only asked when it is clicked.
            if (port != null && port.loaded()) {
                askWrights(port);
            }
        }
    }

    private void askWrights(Spot port) {
        world.send(new BlueprintPayloads.PlacedSwarmAsk(port.dimension(), port.pos()));
    }

    // ------------------------------------------------------------------ the chosen port

    @Nullable
    private Spot spot() {
        return chosen == null ? null : PortSpots.at(chosen.dimension(), chosen.pos());
    }

    void choose(Spot port) {
        chosen = new PortTabs.Chosen(port.dimension(), port.pos());
        scroll = 0;
        WrightsClientState.placedKnown = false;
        askWrights(port);
    }

    /** One port is always chosen while there are any: the one that was, or the nearest on the map. */
    private void settle() {
        Spot port = spot();
        if (first) {
            first = false;
            shown = port != null ? port.dimension() : PortSpots.in(world.dimension()).isEmpty() ? PortSpots.all().getFirst().dimension() : world.dimension();
        } else if (PortSpots.in(shown).isEmpty()) {
            turnTo(PortSpots.all().getFirst().dimension());
            port = spot();
        }
        if (port == null) {
            double[] at = player();
            choose(PortSpots.in(shown).stream().min(Comparator.comparingDouble(each -> at == null ? 0 : Math.hypot(each.pos().getX() - at[0], each.pos().getZ() - at[1]))).orElseThrow());
        } else if (!WrightsClientState.placedKnown && scroll < 0) {
            scroll = 0;
        }
    }

    private void turnTo(String dimension) {
        shown = dimension;
        chosen = null;
        map.forget();
    }

    @Nullable
    private double[] player() {
        return world.dimension().equals(shown) ? world.player() : null;
    }

    private boolean here(Spot port) {
        return port.dimension().equals(world.dimension());
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        PortTabs.add(parts, PortTabs.MAP, frame, chosen);
        if (!WrightsConfig.allowManage() || PortSpots.all().isEmpty()) {
            Component why = !WrightsConfig.allowManage() ? Component.translatable("menu.wrights.learn_off") : text(PortSpots.known() ? "none" : "wait");
            parts.wrapped(new Area(90, 110, 300, 40), why, 1.2F, HoloStyle.TEXT);
            return;
        }
        settle();
        List<Spot> ports = PortSpots.in(shown);
        double[] player = player();
        long now = millis.getAsLong();
        map.set(ports, player);
        map.place(MAP, frame == null ? 1 : frame.pixel(), (now - before) / 1000.0, chosen.pos());
        before = now;
        map(parts, ports, player);
        side(parts, spot());
        parts.button("all", new Area(112, 228, 92, 22), text("all"), map.whole(), map::all).tip(text("all_tip"));
        List<String> dimensions = PortSpots.all().stream().map(Spot::dimension).distinct().sorted().toList();
        if (dimensions.size() > 1) {
            parts.button("dimension", new Area(208, 228, 98, 22), dimension(shown), false,
                    () -> turnTo(dimensions.get((dimensions.indexOf(shown) + 1) % dimensions.size()))).tip(text("dimension_tip"));
        }
    }

    static Component dimension(String id) {
        String[] words = id.substring(id.indexOf(':') + 1).split("[_/]");
        StringBuilder name = new StringBuilder();
        for (String word : words) {
            if (!word.isEmpty()) {
                name.append(name.isEmpty() ? "" : " ").append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
            }
        }
        return Component.literal(name.toString());
    }

    private void map(MenuParts parts, List<Spot> ports, @Nullable double[] player) {
        BlockPos picked = chosen.pos();
        parts.clip(MAP);
        parts.add("map", MAP, (draw, at, hover) -> {
            BlockPos over = null;
            for (Spot port : ports) {
                if (MAP.has(parts.mouseX(), parts.mouseY()) && hit(port).has(parts.mouseX(), parts.mouseY())) {
                    over = port.pos();
                }
            }
            map.draw(draw, picked, over, player);
        }).drag((x, y, start) -> {
            if (!start) {
                map.pan(x - dragX, y - dragY);
            }
            dragX = x;
            dragY = y;
        });
        for (Spot port : ports) {
            Area at = hit(port);
            if (MenuParts.shows(at, MAP)) {
                parts.add("port/" + port.pos().toShortString(), at, (draw, area, hover) -> {
                }).click(() -> choose(port)).tip(tip(port)).onTop();
            }
        }
        parts.clip(null);
    }

    private Area hit(Spot port) {
        return new Area(Math.round(map.x(port.pos())) - HIT / 2, Math.round(map.y(port.pos())) - HIT / 2, HIT, HIT);
    }

    private Component tip(Spot port) {
        MutableComponent tip = Component.empty().append(PortSpots.title(port)).append("\n").append(wrights(port));
        return port.loaded() ? tip.append("\n").append(Component.translatable("menu.wrights.front_energy", percent(port) + "%")) : tip.append("\n").append(text("far"));
    }

    private static Component wrights(Spot port) {
        return port.bays() > 0 ? text("wrights", port.units(), port.bays()) : text("wrights_only", port.units());
    }

    private static int percent(Spot port) {
        return port.capacity() <= 0 ? 0 : (int) Math.min(100, port.energy() * 100L / port.capacity());
    }

    private void side(MenuParts parts, Spot port) {
        parts.panel(SIDE, HoloStyle.INNER_EDGE);
        parts.name(new Area(X, 44, W, 10), PortSpots.title(port), 1F, HoloStyle.TEXT);
        Component where = Component.literal(JobCrew.at(port.pos()));
        MenuParts.Part place = parts.add("where", new Area(X, 54, W, 20), (draw, at, hover) -> draw.text(where, at.x(), at.y() + 6, at.w(), 0.9F, hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN));
        if (here(port)) {
            place.click(() -> world.glow(port.pos())).tip(text("where_tip"));
        }
        if (port.loaded()) {
            int percent = percent(port);
            parts.text(new Area(X, 76, W, 9), Component.translatable("menu.wrights.front_energy", percent + "%"), 0.9F, HoloStyle.LIGHT_CYAN);
            parts.add("energy", new Area(X, 86, W, 7), (draw, at, hover) -> draw.bar(at.x(), at.y(), at.w(), at.h(), 16, percent / 100F, HoloStyle.CYAN))
                    .tip(Component.literal(String.format(Locale.ROOT, "%,d / %,d FE", port.energy(), port.capacity())));
        } else {
            parts.wrapped(new Area(X, 76, W, 18), text("far"), 0.85F, HoloStyle.MUTED);
        }
        parts.text(new Area(X, 97, W, 9), wrights(port), 0.9F, HoloStyle.LIGHT_CYAN);
        List<Spot> connected = map.networks().connected(port.pos()).stream().map(pos -> PortSpots.at(port.dimension(), pos)).filter(java.util.Objects::nonNull).toList();
        parts.wrapped(new Area(X, 108, W, 25), connected.isEmpty() ? text("alone") : text("connected", PortSpots.called(connected)), 0.8F, HoloStyle.TEXT);
        parts.toggle("joins", new Area(X, 133, W, 20), text("joins"), port.joins(), () -> world.send(new PortPayloads.Join(port.dimension(), port.pos(), !port.joins()))).tip(text("joins_tip"));
        list(parts, port);
        parts.button("area", new Area(X, 199, W, 20), text("area"), here(port) && world.showing(port.pos()), () -> world.show(port.pos()))
                .lock(here(port) ? null : text("elsewhere"));
    }

    private void list(MenuParts parts, Spot port) {
        boolean known = WrightsClientState.placedKnown && !WrightsClientState.placedMissing && port.dimension().equals(WrightsClientState.placedDim) && port.pos().equals(WrightsClientState.placedPos);
        List<Swarm.Unit> units = known ? WrightsClientState.placedSwarm.units() : List.of();
        if (units.isEmpty()) {
            if (known) {
                parts.text(new Area(X, 158, W, 9), text("empty"), 0.85F, HoloStyle.MUTED);
            }
            return;
        }
        int content = units.size() * ROW - 1;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - WRIGHTS.h()));
        parts.scroll(WRIGHTS, content, scroll, ROW, value -> scroll = value);
        for (int i = 0; i < units.size(); i++) {
            Area at = new Area(X, WRIGHTS.y() + i * ROW - scroll, WRIGHTS.w(), ROW - 1);
            if (MenuParts.shows(at, WRIGHTS)) {
                Swarm.Unit unit = units.get(i);
                Component name = unit.title(i + 1);
                int tier = WrightTier.clamp(unit.fabricator());
                Component called = WrightTier.called(tier);
                boolean stays = CrewState.stays(unit.id());
                parts.add("wright/" + unit.id(), at, (draw, area, hover) -> {
                    draw.item(WrightPicture.item(unit.parts()), area.x() + 7, area.y() + area.h() / 2F, 13);
                    Component right = stays ? text("stays") : called;
                    float from = Math.max(70, area.w() - 2 - draw.font.width(right) * 0.85F);
                    draw.text(name, area.x() + 17, area.y() + 3, from - 21, 0.85F, hover ? HoloStyle.CYAN : HoloStyle.TEXT);
                    draw.text(right, area.x() + from, area.y() + 3, area.w() - from - 2, 0.85F, stays ? STAYS : WrightTier.textColor(tier) | 0xFF000000);
                }).click(() -> {
                    CrewState.stay(unit.id(), !stays);
                    world.send(new CrewPayloads.Stay(unit.id(), !stays));
                }).tip(Component.empty().append(name).append("\n").append(called).append("\n").append(text(stays ? "stays_on" : "stays_off")));
            }
        }
        parts.clip(null);
    }

    @Override
    @Nullable
    public Action action() {
        Spot port = spot();
        return port == null || !WrightsConfig.allowManage() ? null : PortTabs.opens(PortTabs.lock(here(port), world.sees(port.pos())), () -> world.send(new PortPayloads.Open(port.pos())));
    }

    @Override
    public boolean wheel(double x, double y, double turned) {
        if (!MAP.has(x, y) || PortSpots.all().isEmpty()) {
            return false;
        }
        map.zoom(turned, x, y);
        return true;
    }

    private static final class Live implements World {
        @Override
        public boolean sees(BlockPos port) {
            return PortTabs.sees(port);
        }

        @Override
        public void send(CustomPacketPayload payload) {
            PacketDistributor.sendToServer(payload);
        }

        @Override
        public String dimension() {
            var level = Minecraft.getInstance().level;
            return level == null ? "" : Ids.of(level.dimension()).toString();
        }

        @Override
        public double[] player() {
            var player = Minecraft.getInstance().player;
            return player == null ? null : new double[] {player.getX(), player.getZ()};
        }

        @Override
        public boolean showing(BlockPos port) {
            var level = Minecraft.getInstance().level;
            return level != null && WrightportBounds.visible(level.dimension()).contains(port);
        }

        @Override
        public void show(BlockPos port) {
            var level = Minecraft.getInstance().level;
            if (level != null) {
                WrightportBounds.toggle(level.dimension(), port);
            }
        }

        @Override
        public void glow(BlockPos port) {
            WrightsClientState.glowPort(dimension(), port, false, BlockPos.ZERO);
        }
    }
}
