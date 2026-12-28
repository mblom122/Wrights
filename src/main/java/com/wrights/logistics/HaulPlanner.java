package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewChoice;
import com.wrights.drone.ManageLock;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightLedger;
import com.wrights.job.BuildJob;
import com.wrights.job.WrightFlights;
import com.wrights.ore.SurveyFleet;
import com.wrights.schematic.SchematicLibrary;

/**
 * Decides what the idle wrights of a placed port carry next. It plans from the chest index, a few hauls a
 * tick, and leaves the checking of the real chests to the wright that gets there.
 * <p>
 * A dump chest is always emptied. A request chest is filled from a dump first, then from storage, then
 * from supply. Items go to a request that is short, else to storage set aside for them, else to storage
 * that already holds them, else to storage that takes anything. Nothing is moved from storage to storage.
 * <p>
 * A machine comes last: what it has made is carried to storage, then it is fed from dump and storage chests.
 * <p>
 * After the request chests come the routes the player wrote themselves, from the top: see {@link HaulRoutes}. Each kind
 * of what goes on by itself can be paused, and has its own choice of who carries: see {@link RouteBook}.
 * <p>
 * The owner's digital storage network, when they switched it on, counts as one more storage chest that takes
 * what its filter lets in, and a request is filled from it after every chest.
 */
public final class HaulPlanner {
    /**
     * One haul worth doing.
     *
     * @param route the player's own route it is for, or null for what goes on by itself
     * @param who   who may fly it, of those that carry at all
     */
    public record Move(ChestTag source, ChestTag target, Item item, int count, @Nullable UUID route, CrewChoice who) {
        public Move(ChestTag source, ChestTag target, Item item, int count) {
            this(source, target, item, count, null, CrewChoice.EVERYONE);
        }
    }

    /** A chest that would take an item, and about how many. */
    public record Target(ChestTag chest, int room) {
    }

    /** Ports with nothing to do are not asked again for this long. */
    private static final int REST_TICKS = 20;
    private static final Map<List<GlobalPos>, Long> RESTING = new HashMap<>();
    /** A chest that took nothing from a wright is not planned as a target again for this long. */
    private static final int REFUSED_TICKS = 1200;
    private static final Map<GlobalPos, Long> REFUSED = new HashMap<>();
    private static int cursor;

    private HaulPlanner() {
    }

    public static void reset() {
        RESTING.clear();
        REFUSED.clear();
        DigitalStore.reset();
        DigitalSeen.reset();
        MachineFeed.reset();
        cursor = 0;
    }

    /** Lets the ports that share storage with this one be asked again at once, for when something about them changed. */
    static void wake(MinecraftServer server, @Nullable GlobalPos port) {
        if (port != null) {
            List<net.minecraft.core.BlockPos> with = SharedNets.with(server, port);
            RESTING.keySet().removeIf(team -> team.contains(port) || team.getFirst().dimension().equals(port.dimension()) && with.contains(team.getFirst().pos()));
        }
    }

    /** Notes that this chest took nothing from a wright that was sent to it. */
    static void refused(GlobalPos chest, long now) {
        REFUSED.put(chest, now + REFUSED_TICKS);
    }

    /** Forgets that this chest took nothing: a player has just had it open, and may have made room. */
    static void forgive(GlobalPos chest, long now) {
        REFUSED.remove(chest);
        DigitalSeen.forgive(chest, now);
    }

    static boolean refusing(ServerLevel level, GlobalPos chest) {
        Long until = REFUSED.get(chest);
        if (until != null && until <= level.getGameTime()) {
            REFUSED.remove(chest);
            return false;
        }
        return until != null;
    }

    /** How many ticks are left before a chest that took nothing is tried again, or 0 when it is not kept out. */
    static long refusedLeft(ServerLevel level, GlobalPos chest) {
        return refusing(level, chest) ? REFUSED.get(chest) - level.getGameTime() : 0L;
    }

    /** Starts at most a few new hauls, taking the ports in turn. Called once a tick. */
    public static void tick(MinecraftServer server) {
        StorageLedger ledger = StorageLedger.get(server);
        // Ports that share all their storage are asked as one: what there is to do for one is there for all of them.
        List<List<GlobalPos>> teams = SharedNets.teams(server, ledger);
        if (!ledger.heldPorts().isEmpty()) {
            // What waits at a port is carried by its own wrights, before all else and wherever the port may store.
            teams = new ArrayList<>(teams);
            for (GlobalPos port : ledger.heldPorts()) {
                teams.add(List.of(port));
            }
        }
        if (teams.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        int budget = WrightsConfig.haulTripsPerTick();
        // All have their turn within one rest, and never all in the same tick: on a big server that would be felt.
        int looks = teams.size() / REST_TICKS + 1 + budget;
        for (int i = 0; i < teams.size() && budget > 0 && looks > 0; i++) {
            List<GlobalPos> team = teams.get(Math.floorMod(cursor + i, teams.size()));
            Long rest = RESTING.get(team);
            if (rest != null && rest > now) {
                continue;
            }
            looks--;
            if (plan(server, ledger, team)) {
                budget--;
            } else {
                RESTING.put(team, now + REST_TICKS);
            }
        }
        cursor++;
        if (RESTING.size() > teams.size() * 2) {
            // Left from before ports came, went or were set to use something else.
            RESTING.values().removeIf(rest -> rest <= now);
        }
    }

    /** A wright that is free to carry, and the port it lives in. */
    private record Free(WrightportBlockEntity port, UUID wright, boolean first, int carry) {
        /** Whether this one may do what those are let do. One that stays in its port does a route only when an end of it is there. */
        boolean may(MinecraftServer server, CrewChoice who, @Nullable HaulRoute route) {
            return who.allows(wright) && (route == null || HaulRoutes.lets(server, StorageLedger.get(server), route, port, wright));
        }

        double distance(GlobalPos source) {
            return port.getBlockPos().distSqr(source.pos());
        }
    }

    /** Sends one idle wright of these ports on a haul, when there is one to do. The port it lives in pays. */
    private static boolean plan(MinecraftServer server, StorageLedger ledger, List<GlobalPos> team) {
        ServerLevel level = server.getLevel(team.getFirst().dimension());
        if (level == null) {
            return false;
        }
        // A job that waits for wrights does not hold hauling back: it may wait for ever, for supplies or for a
        // player who is away. A wright that such a job wants ends the load it carries and then goes to the job.
        List<Free> free = new ArrayList<>();
        Reservation.Book book = new Reservation.Book(ledger.trips());
        for (GlobalPos at : team) {
            // A port where something waits is asked alone, and not with the others: it has less it may start.
            if (team.size() > 1 && ledger.heldPorts().contains(at) || !level.isLoaded(at.pos()) || !level.isPositionEntityTicking(at.pos())
                    || !(level.getBlockEntity(at.pos()) instanceof WrightportBlockEntity port)) {
                continue;
            }
            CrewChoice choice = going(server, port);
            for (Swarm.Unit wright : idleWrights(server, book, level, port)) {
                free.add(new Free(port, wright.id(), choice.first(wright.id()), WrightsConfig.haulCarry(wright.fabricator())));
            }
        }
        if (free.isEmpty()) {
            return false;
        }
        java.util.Comparator<Free> order = java.util.Comparator.<Free, Boolean>comparing(one -> !one.first()).thenComparing(java.util.Comparator.comparingInt(Free::carry).reversed());
        // Every port here sees the same chests, so any of them can be asked for.
        GlobalPos home = GlobalPos.of(level.dimension(), free.getFirst().port().getBlockPos());
        Move move = new HaulRound(ledger, level, PortStorage.hauls(server, ledger, home)).next((who, route) -> free.stream().filter(one -> one.may(server, who, route))
                .min(java.util.Comparator.<Free, Boolean>comparing(one -> !who.first(one.wright())).thenComparing(order)).map(Free::carry).orElse(0));
        if (move == null) {
            return false;
        }
        HaulRoute route = move.route() == null ? null : ledger.routes().route(WrightLedger.get(server).owner(home.dimension(), home.pos()), move.route());
        free.removeIf(one -> !one.may(server, move.who(), route));
        free.sort(java.util.Comparator.<Free, Boolean>comparing(one -> !move.who().first(one.wright())).thenComparing(order).thenComparingDouble(one -> one.distance(move.source().pos())));
        for (Free one : free) {
            int count = Math.min(move.count(), one.carry());
            if (one.port().energyStorage().canPay(WrightsConfig.haulEnergy(count))) {
                ledger.addTrip(new HaulTrip(UUID.randomUUID(), GlobalPos.of(level.dimension(), one.port().getBlockPos()), one.wright(), move.source().pos(),
                        move.target().pos(), move.item(), count, level.getGameTime(), move.route()));
                return true;
            }
        }
        return false;
    }

    /**
     * The next haul for a wright that has just delivered and is still out, from where it is. Null when it should
     * fly home: its net has nothing more to carry, it is no longer whole, a job or its owner has taken it, or the
     * port cannot pay for another load.
     */
    @Nullable
    static Move onward(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port, Swarm.Unit wright) {
        ServerPlayer owner = port.owner() == null ? null : server.getPlayerList().getPlayer(port.owner());
        if (!WrightsConfig.chestSorting() || !wright.parts().complete() || onJob(server, port.owner(), wright.id())
                || owner != null && ManageLock.blocks(owner, wright.id())
                // A wright its owner has kept out of carrying on the crew page since it left carries no more.
                || port.owner() != null && !com.wrights.crew.CrewBook.get(server).going(port.owner(), com.wrights.crew.JobType.HAUL, null).allows(wright.id())
                || com.wrights.job.CrewRoster.wanted(owner, wright.id(), port.getBlockPos())) {
            return null;
        }
        // The port is the one that paid for the last haul: a wright works for the port it lives in.
        Free one = new Free(port, wright.id(), false, WrightsConfig.haulCarry(wright.fabricator()));
        Move move = new HaulRound(ledger, level, PortStorage.hauls(server, ledger, GlobalPos.of(level.dimension(), port.getBlockPos())))
                .next((who, route) -> one.may(server, who, route) ? one.carry() : 0);
        return move == null || !port.energyStorage().canPay(WrightsConfig.haulEnergy(move.count())) ? null : move;
    }

    /**
     * The idle wright that carries the most: in the port, whole, and not out on a job, a haul or its way home. What
     * the port's owner chose for carrying on the crew page comes first: a wright they keep out of it never goes, with
     * "only these" no other goes, and the chosen go before the others.
     */
    @Nullable
    public static Swarm.Unit idleWright(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port) {
        List<Swarm.Unit> idle = idleWrights(server, ledger, level, port);
        return idle.isEmpty() ? null : idle.getFirst();
    }

    /** Who of that port may carry: without the ones its owner keeps out of it and the ones that are set to other work. */
    static CrewChoice going(MinecraftServer server, WrightportBlockEntity port) {
        return port.owner() == null ? CrewChoice.EVERYONE
                : com.wrights.crew.CrewBook.get(server).going(port.owner(), com.wrights.crew.JobType.HAUL, null);
    }

    /** Every idle wright of the port that may carry, in the order they are sent: see {@link #idleWright}. */
    public static List<Swarm.Unit> idleWrights(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port) {
        return idleWrights(server, new Reservation.Book(ledger.trips()), level, port);
    }

    /** Whether wrights of the port are free and may carry, but are all set to other work. */
    static boolean freeAreSetToOther(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port) {
        Reservation.Book book = new Reservation.Book(ledger.trips());
        return port.owner() != null && idleWrights(server, book, level, port).isEmpty()
                && !idleWrights(server, book, level, port, com.wrights.crew.CrewBook.get(server).choice(port.owner(), com.wrights.crew.JobType.HAUL)).isEmpty();
    }

    private static List<Swarm.Unit> idleWrights(MinecraftServer server, Reservation.Book book, ServerLevel level, WrightportBlockEntity port) {
        return idleWrights(server, book, level, port, going(server, port));
    }

    private static List<Swarm.Unit> idleWrights(MinecraftServer server, Reservation.Book book, ServerLevel level, WrightportBlockEntity port, CrewChoice choice) {
        List<Swarm.Unit> idle = new ArrayList<>();
        ServerPlayer owner = port.owner() == null ? null : server.getPlayerList().getPlayer(port.owner());
        for (Swarm.Unit unit : port.swarm().units()) {
            if (!unit.parts().complete() || book.flying(unit.id()) || WrightFlights.isReturning(unit.id()) || !choice.allows(unit.id()) || SurveyFleet.out(server, unit.id())
                    || com.wrights.tidy.TidyFleet.out(server, unit.id())
                    || com.wrights.job.FarWrights.travels(server, unit.id())
                    || onJob(server, port.owner(), unit.id()) || owner != null && ManageLock.blocks(owner, unit.id())) {
                continue;
            }
            idle.add(unit);
        }
        // Asked last: it reads the blocks above the port, and most ports have all their wrights out or none at all.
        if (idle.isEmpty() || !com.wrights.drone.WrightHomes.canLaunch(level, port.getBlockPos())) {
            return List.of();
        }
        // The owner's chosen ones first, then the one that carries the most. Equal wrights keep the port's order.
        idle.sort(java.util.Comparator.<Swarm.Unit, Boolean>comparing(unit -> !choice.first(unit.id()))
                .thenComparing(java.util.Comparator.<Swarm.Unit>comparingInt(unit -> WrightsConfig.haulCarry(unit.fabricator())).reversed()));
        return idle;
    }

    /** True when an unfinished job has this wright on its crew. */
    public static boolean onJob(MinecraftServer server, @Nullable UUID owner, UUID unit) {
        for (BuildJob job : jobs(server, owner)) {
            if (!job.finished() && !job.awaitingDrones() && job.crewUnits().contains(unit)) {
                return true;
            }
        }
        return false;
    }

    private static Collection<BuildJob> jobs(MinecraftServer server, @Nullable UUID owner) {
        SchematicLibrary library = SchematicLibrary.get(server);
        return owner == null ? library.jobs() : library.jobsFor(owner);
    }

    /** The next haul for this net, for a wright that carries {@code carry} items. Null when there is nothing to do. */
    @Nullable
    public static Move next(MinecraftServer server, StorageLedger ledger, ServerLevel level, StorageNet net, int carry) {
        return new HaulRound(ledger, level, net).next(carry);
    }

    /**
     * What lies in the net's dump chests and no chest takes, by kind: the items the planner passes over. They
     * stay where they are until a chest is told to take them or one gets room.
     */
    public static Map<Item, Integer> stuck(StorageLedger ledger, ServerLevel level, StorageNet net) {
        return new HaulRound(ledger, level, net).stuck(net.chests());
    }

    /**
     * The best chest in the net to deliver this item to, with room left after what is already on its way.
     *
     * @param skip chests that must not be chosen: where the items come from, and where delivery was tried
     * @param from the chest the items came from: see {@link HaulRound#target}
     */
    @Nullable
    public static Target target(StorageLedger ledger, ServerLevel level, StorageNet net, Item item, Set<GlobalPos> skip, @Nullable GlobalPos from) {
        return new HaulRound(ledger, level, net).target(item, skip, from, from, false);
    }

    /** A chest a wright can fly to now: looked at, open, and in a chunk where things move. */
    static boolean usable(ServerLevel level, ChestTag chest) {
        BlockPos pos = chest.pos().pos();
        return chest.pos().dimension().equals(level.dimension()) && StorageIndex.of(chest.pos()).reachable()
                && ChestSpots.loaded(level, pos) && level.isPositionEntityTicking(pos);
    }
}
