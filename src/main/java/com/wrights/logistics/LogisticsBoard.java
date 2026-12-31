package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightLedger;
import com.wrights.item.ControllerItem;
import com.wrights.network.LogisticsPayloads;
import com.wrights.network.LogisticsPayloads.RoutesControl;
import com.wrights.platform.Players;

/** What the Logistics page shows a player, and what they change from it. Every change is checked here, whatever the page sent. */
public final class LogisticsBoard {
    /** What became of a route the player saved. */
    public enum Saved {
        OK,
        /** The player may not change it: the message has been given. */
        REFUSED,
        /** One of the ends is no tagged chest of the player's. */
        NOT_TAGGED,
        SAME_CHEST,
        /** The ends are not in the storage of one network of ports. */
        APART,
        /** No port of the player's has the chests. */
        NO_PORT,
        TOO_MANY,
        /** The route that was changed has been deleted. It is not made again. */
        GONE,
        /** It carries something the game does not know. */
        UNKNOWN;

        public String key() {
            return "message.wrights.route_" + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private LogisticsBoard() {
    }

    // ------------------------------------------------------------------ networks

    /** The ports that work with that one, itself among them, in the ledger's order. None when it is not the player's. */
    private static List<GlobalPos> network(ServerPlayer player, @Nullable GlobalPos port) {
        if (port == null || !player.getUUID().equals(WrightLedger.get(player.level().getServer()).owner(port.dimension(), port.pos()))) {
            return List.of();
        }
        List<BlockPos> with = SharedNets.with(player.level().getServer(), port);
        return with.isEmpty() ? List.of(port) : with.stream().map(pos -> GlobalPos.of(port.dimension(), pos)).toList();
    }

    /** The network a route is listed under: where it goes to, else where it comes from, else where it was made. */
    private static List<GlobalPos> network(ServerPlayer player, StorageLedger ledger, HaulRoute route) {
        for (HaulRoute.End end : java.util.stream.Stream.concat(route.targets().stream(), route.sources().stream()).toList()) {
            ChestTag chest = ledger.tag(end.pos());
            if (chest != null) {
                List<GlobalPos> network = network(player, port(player, ledger, chest));
                if (!network.isEmpty()) {
                    return network;
                }
            }
        }
        return network(player, route.home());
    }

    /** The player's own port the chest belongs to, or one of theirs it is bound to. */
    @Nullable
    private static GlobalPos port(ServerPlayer player, StorageLedger ledger, ChestTag chest) {
        WrightLedger ports = WrightLedger.get(player.level().getServer());
        if (chest.port() != null && player.getUUID().equals(ports.owner(chest.port().dimension(), chest.port().pos()))) {
            return chest.port();
        }
        return ledger.portsBoundTo(chest).stream().filter(port -> player.getUUID().equals(ports.owner(port.dimension(), port.pos()))).findFirst().orElse(null);
    }

    /** The first port of each network that has a chest or a route of the player's, the nearest first. */
    private static List<GlobalPos> nets(ServerPlayer player, StorageLedger ledger) {
        Set<GlobalPos> with = new LinkedHashSet<>();
        for (ChestTag chest : ledger.ownedBy(player.getUUID())) {
            GlobalPos port = port(player, ledger, chest);
            if (port != null) {
                with.add(port);
            }
        }
        ledger.routes().routes(player.getUUID()).forEach(route -> with.addAll(network(player, ledger, route)));
        List<GlobalPos> near = new ArrayList<>(with);
        near.sort(Comparator.comparing((GlobalPos at) -> !at.dimension().equals(player.level().dimension())).thenComparingDouble(at -> at.pos().distSqr(player.blockPosition())));
        List<GlobalPos> nets = new ArrayList<>();
        Set<GlobalPos> seen = new HashSet<>();
        for (GlobalPos port : near) {
            if (!seen.contains(port)) {
                nets.add(port);
                seen.add(port);
                seen.addAll(network(player, port));
            }
        }
        return List.copyOf(nets.subList(0, Math.min(StorageBoard.MAX_NETS, nets.size())));
    }

    // ------------------------------------------------------------------ what is shown

    /** Sends the player the network that port is in, or the nearest when they asked for none. */
    public static LogisticsPayloads.View ask(ServerPlayer player, Optional<GlobalPos> port) {
        LogisticsPayloads.View view = view(player, port);
        PacketDistributor.sendToPlayer(player, view);
        return view;
    }

    public static LogisticsPayloads.View view(ServerPlayer player, Optional<GlobalPos> asked) {
        MinecraftServer server = player.level().getServer();
        StorageLedger ledger = StorageLedger.get(server);
        List<GlobalPos> nets = !WrightsConfig.chestSorting() || !StorageEdits.unlocked(player) ? List.of() : nets(player, ledger);
        // The one asked for may be shown by another of its ports now.
        List<GlobalPos> wanted = network(player, asked.orElse(null));
        GlobalPos port = nets.stream().filter(wanted::contains).findFirst().orElse(nets.isEmpty() ? null : nets.getFirst());
        if (port == null) {
            return new LogisticsPayloads.View(Optional.empty(), List.of(), List.of(), List.of(), List.of(), 0, 0);
        }
        List<GlobalPos> network = network(player, port);
        List<ChestTag> chests = chests(player, ledger, network);

        List<LogisticsPayloads.KindLine> kinds = new ArrayList<>();
        for (HaulKind kind : HaulKind.values()) {
            RouteBook.Rule rule = ledger.routes().rule(server, port, kind);
            int count = 0;
            int waiting = 0;
            Component why = Component.empty();
            for (ChestTag chest : chests) {
                if (chest.role() != kind.role()) {
                    continue;
                }
                count++;
                StorageWaits.Wait wait = ledger.stopped(chest.pos()) ? new StorageWaits.Wait(WaitReason.STOPPED, null) : StorageWaits.of(chest.pos());
                if (wait != null && wait.reason().warns()) {
                    why = waiting++ > 0 ? why : Component.translatable(wait.reason().key(), wait.reason().namesTime() ? Component.literal(String.valueOf(wait.minutes()))
                            : wait.item() == null ? Component.empty() : name(wait.item()));
                }
            }
            kinds.add(new LogisticsPayloads.KindLine(kind, rule.paused(), rule.who(), count, ledger.routes().trips(server, port, kind), waiting, why));
        }

        List<LogisticsPayloads.RouteLine> lines = new ArrayList<>();
        Set<GlobalPos> ends = new LinkedHashSet<>();
        Rounds rounds = new Rounds(player, ledger);
        for (HaulRoute route : routes(player, ledger, network)) {
            HaulRoutes.Look look = rounds.look(route);
            lines.add(new LogisticsPayloads.RouteLine(route, text(look), look.state().tone(), ledger.routes().trips(server, route.id())));
            route.targets().forEach(end -> ends.add(end.pos()));
            route.sources().forEach(end -> ends.add(end.pos()));
        }

        int carrying = 0;
        int wrights = 0;
        Set<UUID> out = new HashSet<>();
        ledger.trips().forEach(trip -> out.add(trip.unit()));
        ServerLevel level = server.getLevel(port.dimension());
        for (GlobalPos at : network) {
            if (level != null && level.isLoaded(at.pos()) && level.getBlockEntity(at.pos()) instanceof WrightportBlockEntity home) {
                for (Swarm.Unit unit : home.swarm().units()) {
                    wrights++;
                    carrying += out.contains(unit.id()) ? 1 : 0;
                }
            }
        }
        // Those a route uses come first, so that none of them is left out of a very long list.
        chests.sort(Comparator.comparing((ChestTag chest) -> !ends.contains(chest.pos())).thenComparing(ChestTag::role).thenComparing(ChestTag::name));
        return new LogisticsPayloads.View(Optional.of(port), nets, kinds, lines, chests.stream().limit(LogisticsPayloads.MAX_CHESTS).map(chest -> new LogisticsPayloads.Chest(chest.pos(),
                Optional.ofNullable(chest.other()), chest.role(), chest.name(), StorageBoards.block(server, chest.pos()))).toList(), carrying, wrights);
    }

    private static List<ChestTag> chests(ServerPlayer player, StorageLedger ledger, List<GlobalPos> network) {
        Map<GlobalPos, ChestTag> chests = new LinkedHashMap<>();
        for (GlobalPos port : network) {
            for (ChestTag chest : ledger.net(NetKey.placed(port)).chests()) {
                if (chest.ownedBy(player.getUUID())) {
                    chests.put(chest.pos(), chest);
                }
            }
        }
        return new ArrayList<>(chests.values());
    }

    private static List<HaulRoute> routes(ServerPlayer player, StorageLedger ledger, List<GlobalPos> network) {
        return ledger.routes().routes(player.getUUID()).stream().filter(route -> network(player, ledger, route).stream().anyMatch(network::contains)).toList();
    }

    private static Component name(Item item) {
        return new ItemStack(item).getHoverName();
    }

    /** The sentence for how a route is doing. */
    static Component text(HaulRoutes.Look look) {
        return switch (look.state()) {
            case RUNNING -> Component.translatable(look.number() == 1 ? look.state().key() + "_one" : look.state().key(), look.number());
            case RESTS, LEFT -> Component.translatable(look.state().key(), look.number());
            case CIRCLE -> Component.translatable(look.state().key(), look.item() == null ? Component.empty() : name(look.item()), look.other());
            case NOTHING, REFUSES, NO_SIDE, FULL, WAITS, CIRCLE_DUMP -> look.item() == null ? Component.translatable(look.state().key() + "_any")
                    : Component.translatable(look.state().key(), name(look.item()));
            default -> Component.translatable(look.state().key());
        };
    }

    /** How that route of the player's is doing. */
    public static HaulRoutes.Look look(ServerPlayer player, HaulRoute route) {
        return new Rounds(player, StorageLedger.get(player.level().getServer())).look(route);
    }

    /** One look at the player's routes. What is there to carry is asked for as the planner does it, once for each net and not once for each route. */
    private static final class Rounds {
        private final ServerPlayer player;
        private final StorageLedger ledger;
        private final Map<GlobalPos, HaulRound> rounds = new HashMap<>();

        Rounds(ServerPlayer player, StorageLedger ledger) {
            this.player = player;
            this.ledger = ledger;
        }

        /** Of a route with several ends: that something is carried or can be, or else the worst that keeps one pair of them. */
        HaulRoutes.Look look(HaulRoute route) {
            if (route.paused()) {
                return HaulRoutes.Look.of(HaulRoutes.State.PAUSED);
            }
            HaulRoutes.Look told = null;
            for (HaulRoute leg : route.legs()) {
                HaulRoutes.Look look = leg(leg);
                if (look.state() == HaulRoutes.State.RUNNING || look.state() == HaulRoutes.State.READY) {
                    return look;
                }
                told = look.or(told);
            }
            return told;
        }

        private HaulRoutes.Look leg(HaulRoute route) {
            MinecraftServer server = player.level().getServer();
            ChestTag to = ledger.tag(route.to());
            ChestTag from = ledger.tag(route.from());
            if (to == null || !to.ownedBy(route.owner())) {
                return HaulRoutes.Look.of(HaulRoutes.State.TO_GONE);
            }
            if (route.from() != null && (from == null || !from.ownedBy(route.owner()))) {
                return HaulRoutes.Look.of(HaulRoutes.State.FROM_GONE);
            }
            int running = HaulRoutes.running(ledger, route.id());
            if (running > 0) {
                return HaulRoutes.Look.of(HaulRoutes.State.RUNNING, running);
            }
            List<List<GlobalPos>> teams = own(SharedNets.serving(server, ledger, to), route.owner());
            if (teams.isEmpty() || from != null && own(SharedNets.serving(server, ledger, from), route.owner()).isEmpty()) {
                return HaulRoutes.Look.of(HaulRoutes.State.NOT_USED);
            }
            if (from != null) {
                teams = teams.stream().filter(team -> PortStorage.mayUse(server, ledger, team.getFirst(), from)).toList();
                if (teams.isEmpty()) {
                    return HaulRoutes.Look.of(HaulRoutes.State.APART);
                }
            }
            ServerLevel level = server.getLevel(teams.getFirst().getFirst().dimension());
            if (level == null) {
                return HaulRoutes.Look.of(HaulRoutes.State.TO_AWAY);
            }
            StorageWaits.Crew crew = StorageWaits.crew(server, level, teams,
                    (port, wright) -> route.who().allows(wright) && HaulRoutes.lets(server, ledger, route, port, wright), 1);
            HaulRoutes.Look told = null;
            for (List<GlobalPos> team : teams) {
                HaulRound round = rounds.computeIfAbsent(team.getFirst(), port -> new HaulRound(ledger, level, PortStorage.hauls(server, ledger, port)));
                HaulRoutes.Look look = HaulRoutes.look(round, route, WrightsConfig.haulCarry(0));
                told = look.or(told);
            }
            if (told.move() == null) {
                return told;
            }
            // There is something to carry. Is there anybody to do it?
            HaulRoutes.State lacks = !crew.loaded() ? null : crew.wrights() <= 0 ? HaulRoutes.State.NO_WRIGHTS
                    : !crew.allowed() ? crew.otherWork(server, ledger, level) ? HaulRoutes.State.OTHER_WORK : HaulRoutes.State.NOT_ALLOWED
                    : !crew.leaves() ? HaulRoutes.State.PORT_BLOCKED : !crew.power() ? HaulRoutes.State.NO_POWER
                    : !crew.idle(server, ledger, level) ? HaulRoutes.State.BUSY : null;
            return lacks == null ? told : HaulRoutes.Look.of(lacks);
        }

        private List<List<GlobalPos>> own(List<List<GlobalPos>> teams, UUID owner) {
            WrightLedger ports = WrightLedger.get(player.level().getServer());
            return teams.stream().filter(team -> owner.equals(ports.owner(team.getFirst().dimension(), team.getFirst().pos()))).toList();
        }
    }

    // ------------------------------------------------------------------ changes

    /** Whether the player may change anything on the page now. Tells them why not. */
    private static boolean may(ServerPlayer player) {
        StorageNets.Outcome outcome = player.isSpectator() ? StorageNets.Outcome.LOOK_ONLY : !WrightsConfig.chestSorting() ? StorageNets.Outcome.DISABLED
                : !StorageEdits.unlocked(player) ? StorageNets.Outcome.NEEDS_RESEARCH : null;
        if (outcome != null) {
            Players.tell(player, StorageEdits.message(outcome), true);
            return false;
        }
        if (!ControllerItem.isCarried(player)) {
            Players.tell(player, Component.translatable("message.wrights.need_controller_carried"), true);
            return false;
        }
        return true;
    }

    /** Pauses or starts one kind of what goes on by itself in the player's network of ports, and sets who does it. */
    public static boolean kind(ServerPlayer player, LogisticsPayloads.KindSet ask) {
        List<GlobalPos> network = may(player) ? network(player, ask.port()) : List.of();
        if (network.isEmpty()) {
            return false;
        }
        MinecraftServer server = player.level().getServer();
        StorageLedger ledger = StorageLedger.get(server);
        ledger.routes().setRule(server, ask.port(), ask.kind(), new RouteBook.Rule(ask.paused(), ask.who()));
        HaulPlanner.wake(server, ask.port());
        // The chests say at once that they are left alone, or no longer are.
        for (ChestTag chest : chests(player, ledger, network)) {
            if (chest.role() == ask.kind().role()) {
                StorageIndex.look(server, ledger, chest.pos());
            }
        }
        StorageSync.sendWaits(player, true);
        return true;
    }

    /** Saves a route the player wrote or changed. A changed one keeps its place in the order. */
    public static Saved save(ServerPlayer player, HaulRoute asked) {
        Saved saved = may(player) ? put(player, asked) : Saved.REFUSED;
        if (saved != Saved.OK && saved != Saved.REFUSED) {
            Players.tell(player, Component.translatable(saved.key(), RouteBook.MOST), true);
        }
        return saved;
    }

    private static Saved put(ServerPlayer player, HaulRoute asked) {
        MinecraftServer server = player.level().getServer();
        StorageLedger ledger = StorageLedger.get(server);
        HaulRoute old = ledger.routes().route(player.getUUID(), asked.id());
        if (old == null && !asked.id().equals(new UUID(0L, 0L))) {
            return Saved.GONE;
        }
        List<HaulRoute.End> targets = ends(player, ledger, asked.targets());
        List<HaulRoute.End> sources = ends(player, ledger, asked.sources());
        if (targets == null || sources == null) {
            return Saved.NOT_TAGGED;
        }
        if (sources.stream().anyMatch(from -> targets.stream().anyMatch(to -> to.pos().equals(from.pos())))) {
            return Saved.SAME_CHEST;
        }
        List<ChestTag> into = targets.stream().map(end -> ledger.tag(end.pos())).toList();
        List<ChestTag> out = sources.stream().map(end -> ledger.tag(end.pos())).toList();
        for (ChestTag chest : java.util.stream.Stream.concat(into.stream(), out.stream()).toList()) {
            StorageNets.Result may = StorageBoards.mine(player, chest.pos());
            if (!may.ok()) {
                Players.tell(player, StorageEdits.message(may.outcome()), true);
                return Saved.REFUSED;
            }
        }
        List<GlobalPos> network = network(player, port(player, ledger, into.getFirst()));
        if (network.isEmpty()) {
            return Saved.NO_PORT;
        }
        // One port must have both ends of every pair.
        for (ChestTag to : into) {
            if (network.stream().noneMatch(port -> SharedNets.has(server, ledger, port, to))
                    || out.stream().anyMatch(from -> network.stream().noneMatch(port -> SharedNets.has(server, ledger, port, to) && SharedNets.has(server, ledger, port, from)))) {
                return Saved.APART;
            }
        }
        for (ChestFilter.Rule rule : asked.what()) {
            if (!rule.take() || (rule.tag() ? !StorageEdits.knownTags(List.of(rule.id())) : BuiltInRegistries.ITEM.get(rule.id()) == Items.AIR)) {
                return Saved.UNKNOWN;
            }
        }
        List<HaulRoute> there = routes(player, ledger, network);
        if (there.stream().noneMatch(route -> route.id().equals(asked.id())) && there.size() >= RouteBook.MOST) {
            return Saved.TOO_MANY;
        }
        // A route has an id of the server's own, so that nobody names one that is there.
        ledger.routes().put(new HaulRoute(old == null ? UUID.randomUUID() : old.id(), player.getUUID(), StorageBoards.cleanName(asked.name()), sources, targets,
                asked.what().stream().distinct().toList(), asked.much(), asked.count(), asked.who(), asked.most(), asked.paused(), network.getFirst()));
        // What a block refused before may go in now, by another side or as another item.
        ServerLevel level = server.getLevel(network.getFirst().dimension());
        targets.forEach(end -> HaulPlanner.forgive(end.pos(), level == null ? 0L : level.getGameTime()));
        HaulPlanner.wake(server, network.getFirst());
        return Saved.OK;
    }

    /**
     * The ends of a route as they are kept: each block once, with all the sides that were named for it. Sides are for blocks where
     * it matters which is used. Null when one of them is no tagged block of the player's.
     */
    @Nullable
    private static List<HaulRoute.End> ends(ServerPlayer player, StorageLedger ledger, List<HaulRoute.End> asked) {
        Map<GlobalPos, Integer> ends = new LinkedHashMap<>();
        for (HaulRoute.End end : asked) {
            ChestTag chest = end(player, ledger, end.pos());
            if (chest == null) {
                return null;
            }
            ServerLevel level = player.level().getServer().getLevel(chest.pos().dimension());
            boolean sided = level != null && (!level.isLoaded(chest.pos().pos()) || MachineAccess.sided(level, chest.pos().pos()));
            ends.merge(chest.pos(), sided ? end.sides() : SideTag.ALL, (one, other) -> one | other);
        }
        return ends.entrySet().stream().map(end -> new HaulRoute.End(end.getKey(), end.getValue())).toList();
    }

    /** The player's tagged chest at a block, by either half of a double one. */
    @Nullable
    private static ChestTag end(ServerPlayer player, StorageLedger ledger, GlobalPos pos) {
        ChestTag chest = ledger.tag(pos);
        ServerLevel level = chest != null ? null : player.level().getServer().getLevel(pos.dimension());
        chest = level != null && level.isLoaded(pos.pos()) ? StorageNets.tagAt(level, pos.pos()) : chest;
        return chest != null && chest.ownedBy(player.getUUID()) ? chest : null;
    }

    /** Pauses, starts, deletes or moves the player's own routes. Those of others are passed over. */
    public static void control(ServerPlayer player, RoutesControl ask) {
        if (!may(player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        StorageLedger ledger = StorageLedger.get(server);
        RouteBook book = ledger.routes();
        UUID owner = player.getUUID();
        for (UUID id : new LinkedHashSet<>(ask.routes())) {
            HaulRoute route = book.route(owner, id);
            if (route == null) {
                continue;
            }
            List<GlobalPos> network = network(player, ledger, route);
            switch (ask.action()) {
                case RoutesControl.PAUSE -> book.put(route.withPaused(true));
                case RoutesControl.RESUME -> book.put(route.withPaused(false));
                case RoutesControl.DELETE -> book.remove(owner, id);
                case RoutesControl.UP, RoutesControl.DOWN -> {
                    // Among those shown with it: one of another network in between is no step.
                    List<UUID> order = routes(player, ledger, network).stream().map(HaulRoute::id).toList();
                    int at = order.indexOf(id);
                    if (ask.action() == RoutesControl.UP && at > 0) {
                        book.before(owner, id, order.get(at - 1));
                    } else if (ask.action() == RoutesControl.DOWN && at >= 0 && at < order.size() - 1) {
                        book.before(owner, order.get(at + 1), id);
                    }
                }
                default -> {
                }
            }
            if (!network.isEmpty()) {
                HaulPlanner.wake(server, network.getFirst());
            }
        }
    }
}
