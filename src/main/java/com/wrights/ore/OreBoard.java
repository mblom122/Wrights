package com.wrights.ore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.dig.DigGear;
import com.wrights.dig.DigMode;
import com.wrights.dig.DigPlan;
import com.wrights.dig.DigRules;
import com.wrights.drone.PortMoves;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightLedger;
import com.wrights.drone.WrightModules;
import com.wrights.item.ControllerItem;
import com.wrights.logistics.HaulPlanner;
import com.wrights.network.OrePayloads;
import com.wrights.network.RoutinePayloads;
import com.wrights.item.FreeWork;
import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;
import com.wrights.research.WorkLevels;
import com.wrights.util.Messages;

/** The server's side of the ore map page. A player sees and uses only their own ports and their own map. */
public final class OreBoard {
    private static final int MOST_PORTS = 64;
    /** About how long a wright flies from one vein to the next. */
    private static final int VEIN_TICKS = 20;

    private OreBoard() {
    }

    // ------------------------------------------------------------------ what the page shows

    public static OrePayloads.MapView ask(ServerPlayer player, OrePayloads.MapAsk ask) {
        OrePayloads.MapView view = view(player, ask.port(), DigMode.at(ask.mode()));
        PacketDistributor.sendToPlayer(player, view);
        return view;
    }

    /** The player's placed ports: those in their dimension first, the nearest first. */
    static List<WrightLedger.Placed> ports(ServerPlayer player) {
        String here = Ids.of(player.level().dimension()).toString();
        List<WrightLedger.Placed> ports = new ArrayList<>(WrightLedger.get(player.level().getServer()).listed(player.getUUID()));
        ports.sort(Comparator.comparing((WrightLedger.Placed port) -> !port.dimension().equals(here))
                .thenComparingDouble(port -> port.pos().distSqr(player.blockPosition())));
        return ports.subList(0, Math.min(MOST_PORTS, ports.size()));
    }

    @Nullable
    private static GlobalPos at(WrightLedger.Placed port) {
        ResourceLocation dimension = ResourceLocation.tryParse(port.dimension());
        return dimension == null ? null : GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), port.pos());
    }

    /** @param asked the port to show, or empty for the nearest. One that is not the player's shows the nearest too */
    public static OrePayloads.MapView view(ServerPlayer player, Optional<GlobalPos> asked, DigMode mode) {
        MinecraftServer server = player.level().getServer();
        List<WrightLedger.Placed> placed = ports(player).stream().filter(port -> at(port) != null).toList();
        List<GlobalPos> ports = placed.stream().map(OreBoard::at).toList();
        int shown = Math.max(0, asked.map(ports::indexOf).orElse(0));
        if (ports.isEmpty()) {
            return new OrePayloads.MapView(ports, Optional.empty(), "", radius(player), SurveyFleet.State.NONE, false, List.of(), List.of(), new OrePayloads.Plan(0, 0, -1, -1), OrePayloads.Land.NONE, Optional.empty());
        }
        GlobalPos port = ports.get(shown);
        ChunkPos home = Chunks.at(port.pos());
        int level = OreSight.level(player);
        Map<OrePlace, OreChunk> map = OreLedger.get(server).map(player.getUUID());
        List<OrePayloads.Tile> tiles = new ArrayList<>();
        for (ChunkPos chunk : SurveyArea.around(home, WrightHomes.PORT_CHUNKS)) {
            OreChunk ores = map.get(OrePlace.of(port.dimension(), Chunks.key(chunk)));
            if (ores != null) {
                tiles.add(new OrePayloads.Tile(Chunks.x(chunk) - Chunks.x(home), Chunks.z(chunk) - Chunks.z(home), ores.seen(kind -> OreSight.names(level, kind))));
            }
        }
        OrePayloads.Land land = land(player, port, map, level);
        SurveyJob job = SurveyFleet.at(server, port);
        List<OrePayloads.Air> air = job == null ? List.of() : SurveyFleet.inAir(job).stream()
                .filter(each -> each.chunk().getChessboardDistance(home) <= WrightHomes.PORT_CHUNKS)
                .map(each -> new OrePayloads.Air(Chunks.x(each.chunk()) - Chunks.x(home), Chunks.z(each.chunk()) - Chunks.z(home), each.progress())).toList();
        String name = placed.get(shown).name();
        return new OrePayloads.MapView(ports, Optional.of(port), name == null ? "" : name.substring(0, Math.min(64, name.length())), radius(player),
                SurveyFleet.state(server, port), OreDig.busy(port), tiles, air, plan(player, port, land, mode), land, Optional.ofNullable(OreOrders.get(server).at(port)).filter(order -> order.owner().equals(player.getUUID())).map(OreBoard::order));
    }

    private static OrePayloads.Order order(OreOrder order) {
        List<OrePayloads.Want> wants = order.wants().entrySet().stream()
                .map(each -> new OrePayloads.Want(each.getKey(), (int) Math.min(Integer.MAX_VALUE, order.stock(each.getKey())), each.getValue())).toList();
        return new OrePayloads.Order(order.mode().ordinal(), wants, order.text(), order.waits());
    }

    /** Makes a standing order for that port, or ends it. False when it may not be: the client may ask for anything. */
    public static boolean order(ServerPlayer player, OrePayloads.MapOrder payload) {
        if (mine(player, payload.port()) == null) {
            return false;
        }
        OreOrders book = OreOrders.get(player.level().getServer());
        if (payload.wants().isEmpty()) {
            book.end(player.level().getServer(), payload.port());
            return true;
        }
        if (!com.wrights.research.Research.has(player, com.wrights.research.ResearchNode.STANDING_ORDER)) {
            return false;
        }
        Map<String, Integer> wants = new java.util.LinkedHashMap<>();
        for (OrePayloads.Want want : payload.wants()) {
            if (want.want() > 0 && OreSight.names(player, want.kind()) && wants.size() < OreSight.picks(player)) {
                wants.put(want.kind(), want.want());
            }
        }
        if (wants.isEmpty()) {
            Messages.actionBar(player, "message.wrights.ore_map_no_pick");
            return false;
        }
        OreOrder order = new OreOrder(payload.port(), player.getUUID(), DigRules.allowed(player, DigMode.at(payload.mode())), wants);
        book.put(player.level().getServer(), order);
        book.step(player, order);
        return true;
    }

    /** Tells the player how all their orders are, those of the nearest ports first. */
    public static RoutinePayloads.OrdersView orders(ServerPlayer player) {
        OreOrders book = OreOrders.get(player.level().getServer());
        List<WrightLedger.Placed> ports = ports(player);
        Map<GlobalPos, String> names = new java.util.LinkedHashMap<>();
        for (WrightLedger.Placed port : ports) {
            GlobalPos at = at(port);
            if (at != null) {
                names.put(at, port.name() == null ? "" : port.name().substring(0, Math.min(64, port.name().length())));
            }
        }
        List<GlobalPos> places = List.copyOf(names.keySet());
        List<RoutinePayloads.OrderLine> lines = book.of(player.getUUID()).stream().map(order -> new RoutinePayloads.OrderLine(order.port(), names.getOrDefault(order.port(), ""),
                names.containsKey(order.port()), order.paused(), order(order)))
                .sorted(Comparator.comparingInt(line -> line.there() ? places.indexOf(line.port()) : Integer.MAX_VALUE)).toList();
        Optional<GlobalPos> free = places.stream().filter(port -> book.at(port) == null || !book.at(port).owner().equals(player.getUUID())).findFirst();
        RoutinePayloads.OrdersView view = new RoutinePayloads.OrdersView(lines, places.size(), free);
        PacketDistributor.sendToPlayer(player, view);
        return view;
    }

    /** Pauses, resumes or ends the player's own orders. Works from anywhere, also when the port is far away or gone. */
    public static void control(ServerPlayer player, RoutinePayloads.OrdersControl payload) {
        if (!ControllerItem.isCarried(player)) {
            Messages.actionBar(player, "message.wrights.need_controller_carried");
            return;
        }
        if (payload.action() == RoutinePayloads.OrdersControl.RESUME && WrightsConfig.refuse(player, WrightsConfig.allowScan())) {
            return;
        }
        OreOrders book = OreOrders.get(player.level().getServer());
        List<OreOrder> mine = new java.util.LinkedHashSet<>(payload.ports()).stream().map(book::at)
                .filter(order -> order != null && order.owner().equals(player.getUUID())).toList();
        com.wrights.network.BlueprintNetwork.syncOnce(player, () -> mine.forEach(order -> control(player, book, order, payload.action())));
        orders(player);
    }

    private static void control(ServerPlayer player, OreOrders book, OreOrder order, int action) {
        switch (action) {
            case RoutinePayloads.OrdersControl.PAUSE -> book.pause(player.level().getServer(), order, true);
            case RoutinePayloads.OrdersControl.RESUME -> {
                if (order.paused()) {
                    book.pause(player.level().getServer(), order, false);
                    book.step(player, order);
                }
            }
            case RoutinePayloads.OrdersControl.END -> book.end(player.level().getServer(), order.port());
            default -> {
            }
        }
    }

    private static int radius(ServerPlayer player) {
        return SurveyArea.radius(node -> com.wrights.research.Research.has(player, node));
    }

    /** What the map knows of the land that {@link #mine(ServerPlayer, OrePayloads.MapMine)} takes from. */
    private static OrePayloads.Land land(ServerPlayer player, GlobalPos port, Map<OrePlace, OreChunk> map, int level) {
        Map<String, Integer> counts = new HashMap<>();
        Map<String, Integer> veins = new HashMap<>();
        int left = 0;
        for (ChunkPos chunk : SurveyFleet.reach(player, port)) {
            OreChunk ores = map.get(OrePlace.of(port.dimension(), Chunks.key(chunk)));
            if (ores == null) {
                left++;
            } else {
                ores.counts().forEach((kind, count) -> counts.merge(kind, count, Integer::sum));
                ores.veins().forEach((kind, count) -> veins.merge(kind, count, Integer::sum));
            }
        }
        ServerLevel there = player.level().getServer().getLevel(port.dimension());
        int ports = there == null ? 1 : Math.max(1, PortMoves.with(there, player.getUUID(), port.pos()).size());
        OreChunk seen = new OreChunk(0, counts, veins, Map.of(), List.of()).seen(kind -> OreSight.names(level, kind));
        return new OrePayloads.Land(ports, left, seen.counts(), seen.veins());
    }

    /** What the picked ores of that land take with the wrights at home in the port and in those it works with. */
    private static OrePayloads.Plan plan(ServerPlayer player, GlobalPos at, OrePayloads.Land land, DigMode wanted) {
        int blocks = 0;
        int veins = 0;
        for (String kind : new HashSet<>(OreSight.picked(player))) {
            blocks += land.counts().getOrDefault(kind, 0);
            veins += land.veins().getOrDefault(kind, 0);
        }
        DigMode mode = DigRules.allowed(player, wanted);
        List<DigPlan.Digger> powered = diggers(player, at, mode, true);
        DigPlan plan = DigPlan.of(mode, blocks, null, powered, Integer.MAX_VALUE, WrightsConfig::digEnergy, tier -> WorkLevels.atOnce(player, tier));
        int crew = Math.max(1, powered.size());
        boolean flat = plan.energy() < 0 && DigPlan.of(mode, blocks, diggers(player, at, mode, false), Integer.MAX_VALUE, WrightsConfig::digEnergy).energy() >= 0;
        return new OrePayloads.Plan(blocks, veins, flat ? OrePayloads.Plan.NO_POWER : plan.energy(), plan.ticks() < 0 ? -1 : plan.ticks() + (long) veins * VEIN_TICKS / crew);
    }

    /** The wrights of the port, and those that the ports it works with can lend. @param powered only those their port has power for */
    private static List<DigPlan.Digger> diggers(ServerPlayer player, GlobalPos at, DigMode mode, boolean powered) {
        MinecraftServer server = player.level().getServer();
        WrightportBlockEntity shown = port(player, at);
        if (shown == null) {
            return List.of();
        }
        List<WrightportBlockEntity> ports = new ArrayList<>(PortMoves.awake((ServerLevel) shown.getLevel(), player.getUUID(), at.pos()));
        if (!ports.contains(shown)) {
            ports.add(shown);
        }
        var book = com.wrights.crew.CrewBook.get(server);
        boolean free = FreeWork.of(player);
        var power = new com.wrights.energy.WrightPower.Check(player);
        return ports.stream().flatMap(port -> port.swarm().units().stream()
                .filter(unit -> unit.parts().complete() && (port == shown || !book.stays(player.getUUID(), unit.id())) && !SurveyFleet.out(server, unit.id()) && !com.wrights.tidy.TidyFleet.out(server, unit.id()) && !HaulPlanner.onJob(server, player.getUUID(), unit.id())
                        && !(powered && power.lacks(port, unit, WrightsConfig.digEnergy(mode, DigGear.level(WrightModules.of(unit), mode)))))
                .map(unit -> digger(unit, free))).toList();
    }

    private static DigPlan.Digger digger(Swarm.Unit unit, boolean free) {
        WrightModules modules = WrightModules.of(unit);
        return new DigPlan.Digger(unit.name(), unit.rotor(), unit.fabricator(), unit.core(), DigGear.level(modules, DigMode.FORTUNE), DigGear.level(modules, DigMode.SILK), free);
    }

    /** The player's own port there, or null when it is not loaded or not theirs. */
    @Nullable
    static WrightportBlockEntity port(ServerPlayer player, GlobalPos at) {
        ServerLevel level = player.level().getServer().getLevel(at.dimension());
        return level != null && level.isLoaded(at.pos()) && level.getBlockEntity(at.pos()) instanceof WrightportBlockEntity port
                && player.getUUID().equals(port.owner()) ? port : null;
    }

    // ------------------------------------------------------------------ what the player does on it

    /** The port, when the player may use it now. Says why when they may not. */
    @Nullable
    private static WrightportBlockEntity mine(ServerPlayer player, GlobalPos at) {
        if (WrightsConfig.refuse(player, WrightsConfig.allowScan())) {
            return null;
        }
        if (!ControllerItem.isReady(player)) {
            Messages.actionBar(player, "menu.wrights.controller_needed");
            return null;
        }
        WrightportBlockEntity port = port(player, at);
        if (port == null) {
            Messages.actionBar(player, "message.wrights.survey_not_loaded");
        }
        return port;
    }

    public static void survey(ServerPlayer player, OrePayloads.MapSurvey payload) {
        GlobalPos at = payload.port().orElseGet(() -> ports(player).stream().map(OreBoard::at).filter(java.util.Objects::nonNull).findFirst().orElse(null));
        if (at == null) {
            Messages.actionBar(player, "menu.wrights.ore_map_no_port");
            return;
        }
        WrightportBlockEntity port = mine(player, at);
        if (port == null) {
            return;
        }
        if (!payload.on()) {
            SurveyFleet.stop(player.level().getServer(), at);
            return;
        }
        var no = SurveyFleet.start(player, port);
        if (no != null) {
            Messages.actionBar(player, no);
        }
    }

    /** Sends the wrights to every chunk on the map that has the picked ores, round that port and those it works with. False when it did not start. */
    public static boolean mine(ServerPlayer player, OrePayloads.MapMine payload) {
        if (mine(player, payload.port()) == null) {
            return false;
        }
        List<String> picks = OreSight.picked(player);
        if (picks.isEmpty()) {
            Messages.actionBar(player, "message.wrights.ore_map_no_pick");
            return false;
        }
        List<ChunkPos> chunks = chunks(player, payload.port(), picks, SurveyFleet.reach(player, payload.port()));
        if (chunks.isEmpty()) {
            Messages.actionBar(player, "message.wrights.ore_map_none");
            return false;
        }
        var wish = new OreDig.Wish(picks, DigMode.at(payload.mode()), Math.max(0, payload.drones()), Integer.MAX_VALUE,
                com.wrights.crew.CrewBook.get(player.level().getServer()).takeAnswer(player, com.wrights.crew.JobType.ORES), false);
        return OreDig.start(player, payload.port(), wish, chunks, job -> {
        }, outcome -> tell(player, outcome));
    }

    private static void tell(ServerPlayer player, OreDig.Outcome outcome) {
        if (outcome.full()) {
            // Said already, with how many jobs there may be.
            return;
        }
        if (outcome.jobs() > 0) {
            Messages.actionBar(player, outcome.away() > 0 ? "message.wrights.ore_map_mining_some" : "message.wrights.ore_map_mining", outcome.blocks(), outcome.jobs(), outcome.away());
        } else {
            Messages.actionBar(player, outcome.away() > 0 ? "message.wrights.survey_not_loaded" : "message.wrights.ore_map_none");
        }
    }

    /** The chunks of that area that have one of those kinds on the player's map, in the same order. */
    static List<ChunkPos> chunks(ServerPlayer player, GlobalPos port, List<String> kinds, List<ChunkPos> area) {
        UUID id = player.getUUID();
        Map<OrePlace, OreChunk> map = OreLedger.get(player.level().getServer()).map(id);
        return area.stream().filter(chunk -> {
            OreChunk ores = map.get(OrePlace.of(port.dimension(), Chunks.key(chunk)));
            return ores != null && kinds.stream().anyMatch(ores.counts()::containsKey);
        }).toList();
    }

    /** With the Deep Lens: looks for the ore in that place of the player's inventory too. Nothing is taken. */
    public static boolean add(ServerPlayer player, OrePayloads.MapAdd payload) {
        var bag = player.getInventory();
        ItemStack stack = payload.slot() < 0 || payload.slot() >= bag.getContainerSize() ? ItemStack.EMPTY : bag.getItem(payload.slot());
        Block block = Block.byItem(stack.getItem());
        String kind = stack.isEmpty() ? null : OreKinds.of(block.defaultBlockState());
        if (kind == null || OreSight.level(player) < OreLens.DEEP.level()) {
            Messages.actionBar(player, "message.wrights.ore_map_no_ore");
            return false;
        }
        return OreSight.picked(player).contains(kind) || OreSight.pick(player, kind);
    }
}
