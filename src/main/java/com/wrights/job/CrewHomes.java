package com.wrights.job;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.dig.DigGear;
import com.wrights.drone.PortMoves;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.item.FreeWork;
import com.wrights.schematic.SchematicLibrary;

/**
 * Where the wrights of a job live while they do it. When one is sent out it moves to the port nearest the work, among those that
 * work together with its own: that port must cover the work and have a free place, power, something to build with and a clear way
 * up. When there is none it stays where it lives. One whose own port cannot send it, as it has no power or nothing to build with,
 * takes any port of the network that can.
 *
 * <p>Made anew each time something is looked up, because it remembers what it found.
 */
final class CrewHomes {
    /** Another port must be able to pay for this many blocks, so that nobody flies to and fro between two that are almost dry. */
    private static final int BLOCKS = 8;
    /** How often one that waits at home looks for a better port. */
    private static final int LOOK_TICKS = 20;
    /** How long one that moved while it was out stays with that port. */
    private static final int STAY_TICKS = 100;

    /** A loaded port, how it lies to the work, and how many can move in. */
    private record Option(WrightportBlockEntity port, BlockPos pos, boolean covers, double away, int room) {
    }

    /** The loaded ports that work together. Those that cover the work come first, and then the nearest. */
    private static final class Net {
        private final List<Option> options;
        private final Map<BlockPos, Option> at = new HashMap<>();
        /** For each price of a block, how many of the first options are of no use to anyone. Nothing makes one useful again while this is kept. */
        private final Map<Integer, Integer> useless = new HashMap<>();

        private Net(List<Option> options) {
            this.options = options;
            options.forEach(option -> at.put(option.pos, option));
        }
    }

    private final ServerPlayer player;
    private final ServerLevel level;
    private final BuildJob job;
    private final UUID owner;
    private final BlockPos[] box;
    private final boolean moves;
    /** Energy for one block, before the parts of the wright count. */
    private final int base;
    private final Map<BlockPos, Net> nets = new HashMap<>();
    private final Map<BlockPos, Boolean> serves = new HashMap<>();
    private final Map<BlockPos, Integer> promised = new HashMap<>();
    private final Map<UUID, BlockPos> helped = new HashMap<>();
    @Nullable
    private Boolean free;

    CrewHomes(ServerPlayer player, @Nullable ServerLevel level, BuildJob job) {
        this.player = player;
        this.level = level;
        this.job = job;
        this.owner = player.getUUID();
        this.box = JobManager.jobBox(job);
        // Taking back goes to where the blocks came from.
        this.moves = level != null && !job.undoing() && !JobManager.instant(player);
        this.base = WrightsConfig.energyCost(job, false, CellPlacement.mirrorPlace(job));
    }

    // ------------------------------------------------------------------ which port

    /** Whether a wright whose own port cannot send it can go from another one. Its place there is kept for it in what is asked after this. */
    boolean helps(Swarm.Unit unit, @Nullable BlockPos from) {
        return from != null && moves && !helped.computeIfAbsent(unit.id(), id -> {
            BlockPos to = home(unit, from, false);
            if (!to.equals(from)) {
                promised.merge(to, 1, Integer::sum);
            }
            return to;
        }).equals(from);
    }

    /** The port that a wright moves to whose own port sleeps, or null when no port that is awake can take it and send it out. */
    @Nullable
    BlockPos landing(Swarm.Unit unit, BlockPos from) {
        Net net = moves ? net(from) : null;
        int cost = cost(unit);
        return net == null ? null : net.options.stream().filter(option -> PortMoves.runs(level, option.pos) && option.room > promised.getOrDefault(option.pos, 0) && pays(cost, option.port, BLOCKS)
                && WrightHomes.canLaunch(level, option.pos) && serves(option.pos)).findFirst().map(Option::pos).orElse(null);
    }

    /** @param here whether the port it lives in can send it */
    private BlockPos home(Swarm.Unit unit, BlockPos from, boolean here) {
        Net net = moves ? net(from) : null;
        Option own = net == null ? null : net.at.get(from);
        if (own == null || net.options.size() < 2 || CrewBook.get(level.getServer()).stays(owner, unit.id())) {
            return from;
        }
        int cost = cost(unit);
        int first = net.useless.getOrDefault(cost, 0);
        for (int i = first; i < net.options.size(); i++) {
            Option option = net.options.get(i);
            if (here && (!option.covers || own.covers && option.away >= own.away)) {
                return from;
            }
            boolean good = option.room > promised.getOrDefault(option.pos, 0) && pays(cost, option.port, BLOCKS) && WrightHomes.canLaunch(level, option.pos) && serves(option.pos);
            if (good && option != own) {
                return option.pos;
            }
            if (!good && i == first) {
                net.useless.put(cost, ++first);
            }
        }
        return from;
    }

    /** The ports that port works with, itself among them. Null when it works alone. */
    @Nullable
    private Net net(BlockPos from) {
        List<BlockPos> with = PortMoves.with(level, owner, from);
        return with.size() < 2 ? null : nets.computeIfAbsent(with.getFirst(), first -> new Net(with.stream().filter(pos -> PortMoves.sends(level, pos)).map(pos -> PortMoves.port(level, owner, pos)).filter(Objects::nonNull)
                .map(port -> new Option(port, port.getBlockPos().immutable(), WrightHomes.portCoversArea(level.dimension(), port.getBlockPos(), level.dimension(), box[0], box[1]),
                        PortMoves.away(port.getBlockPos(), box[0], box[1]), port.swarm().room()))
                .sorted(Comparator.comparing((Option option) -> !option.covers).thenComparingDouble(Option::away)).toList()));
    }

    /** Whether no other port that is loaded works with that one. */
    private boolean alone(BlockPos port) {
        Net net = net(port);
        return net == null || net.options.size() < 2;
    }

    /** Whether that port has something its wrights can go on with, and room for what they bring. */
    private boolean serves(BlockPos pos) {
        return serves.computeIfAbsent(pos, port -> JobSupply.portReady(level, player, job, port) && !DropRoom.full(level, job, port) && CrewRoster.canPay(player, level, job, port, owed()));
    }

    /** What the job still lacks. Going through all of it takes time, so one answer is used for a while. */
    @Nullable
    private DroneFleet.Owed owed() {
        long now = level.getGameTime();
        if (now >= job.owedUntil || job.owedUntil > now + LOOK_TICKS) {
            job.owedLately = CrewRoster.owedFor(SchematicLibrary.get(level.getServer()), level, job);
            job.owedUntil = now + LOOK_TICKS;
        }
        if (job.owedLately != null) {
            job.owedLately.look();
        }
        return job.owedLately;
    }

    /** Whether that port has power for so many blocks. One that cannot hold that much is enough when full. */
    private boolean pays(int cost, WrightportBlockEntity port, int blocks) {
        if (free == null) {
            free = FreeWork.of(player);
        }
        return cost <= 0 || free || port.energyStored() >= Math.max(cost, Math.min(port.energyCapacity(), (long) cost * blocks));
    }

    /** Energy for one block of the job with that wright. */
    private int cost(Swarm.Unit unit) {
        return WrightTier.energyCost(price(unit), unit.rotor(), unit.fabricator(), unit.core());
    }

    /** Energy for one block of the job, before the parts of the wright count. */
    int price(Swarm.Unit unit) {
        return !job.mining() || job.digMode() == null ? base : WrightsConfig.digEnergy(job.digMode(), DigGear.level(WrightModules.of(unit), job.digMode()));
    }

    // ------------------------------------------------------------------ moving

    /** The port a wright at home leaves from: the one it moved away from without having left it yet, or else the one it lives in. */
    @Nullable
    static BlockPos door(@Nullable ServerLevel level, BuildJob.Hand hand) {
        return hand.leaves != null && level != null && level.isLoaded(hand.leaves) && level.getBlockEntity(hand.leaves) instanceof WrightportBlockEntity ? hand.leaves : hand.homePort;
    }

    /** Those at home whose own port cannot send them move to one that can. Before the others, which can also go from where they are. */
    static void relieve(ServerLevel level, ServerPlayer player, BuildJob job) {
        long now = level.getGameTime();
        CrewHomes homes = null;
        for (int i = 0; i < Math.min(job.hands().size(), job.crewUnits().size()); i++) {
            BuildJob.Hand hand = job.hands().get(i);
            boolean first = hand.lookAt == 0;
            if (hand.entityId != null || hand.homePort == null || hand.idle && !first || !first && now < hand.lookAt && hand.lookAt <= now + LOOK_TICKS) {
                continue;
            }
            WrightportBlockEntity port = free(level, player, job, i);
            if (port == null || !WrightHomes.canLaunch(level, door(level, hand))) {
                continue;
            }
            hand.lookAt = now + LOOK_TICKS;
            Swarm.Unit unit = port.swarm().unit(job.crewUnits().get(i));
            homes = homes == null ? new CrewHomes(player, level, job) : homes;
            if (unit == null || homes.alone(hand.homePort)) {
                continue;
            }
            if (!homes.pays(homes.cost(unit), port, hand.charging > 0 ? BLOCKS : 1) || (first || hand.awaitingItems) && !homes.serves(hand.homePort)) {
                homes.shift(hand, unit, false, null);
            }
        }
    }

    /** Those whose port has no room for what they bring move to one that has, at home or out. Where there is none they wait. */
    static void toRoom(ServerLevel level, ServerPlayer player, BuildJob job) {
        CrewHomes homes = new CrewHomes(player, level, job);
        for (int i = 0; i < Math.min(job.hands().size(), job.crewUnits().size()); i++) {
            BuildJob.Hand hand = job.hands().get(i);
            WrightportBlockEntity port = job.portWaits.containsKey(hand.homePort) ? free(level, player, job, i) : null;
            Swarm.Unit unit = port == null ? null : port.swarm().unit(job.crewUnits().get(i));
            DroneEntity out = hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone && drone.isAlive() ? drone : null;
            if (unit == null || out == null && (hand.entityId != null || !WrightHomes.canLaunch(level, door(level, hand)))) {
                continue;
            }
            if (homes.shift(hand, unit, false, out)) {
                hand.noRoom = false;
                hand.movedAt = out == null ? hand.movedAt : level.getGameTime();
            }
        }
    }

    /** One at home is about to leave. */
    static void leave(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand) {
        int index = job.hands().indexOf(hand);
        WrightportBlockEntity port = free(level, player, job, index);
        Swarm.Unit unit = port == null ? null : port.swarm().unit(job.crewUnits().get(index));
        if (unit != null) {
            new CrewHomes(player, level, job).shift(hand, unit, true, null);
        }
    }

    /** One that is out was given this job. */
    static void turn(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, DroneEntity drone) {
        int index = job.hands().indexOf(hand);
        WrightportBlockEntity port = free(level, player, job, index);
        Swarm.Unit unit = port == null ? null : port.swarm().unit(job.crewUnits().get(index));
        if (unit != null) {
            CrewHomes homes = new CrewHomes(player, level, job);
            homes.shift(hand, unit, homes.alone(hand.homePort) || homes.pays(homes.cost(unit), port, 1) && homes.serves(hand.homePort), drone);
        }
    }

    /**
     * The port of one that is out cannot pay for its next block.
     *
     * @return whether it moved to one that can, and goes on
     */
    static boolean refuel(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand) {
        long now = level.getGameTime();
        int index = job.hands().indexOf(hand);
        if (hand.movedAt != 0 && now - hand.movedAt < STAY_TICKS || hand.entityId == null || !(level.getEntity(hand.entityId) instanceof DroneEntity drone) || !drone.isAlive()) {
            return false;
        }
        WrightportBlockEntity port = free(level, player, job, index);
        Swarm.Unit unit = port == null ? null : port.swarm().unit(job.crewUnits().get(index));
        if (unit == null || !new CrewHomes(player, level, job).shift(hand, unit, false, drone)) {
            return false;
        }
        hand.movedAt = now;
        return true;
    }

    /** The port that wright of the job lives in, when it may move from it now. */
    @Nullable
    private static WrightportBlockEntity free(ServerLevel level, ServerPlayer player, BuildJob job, int index) {
        BuildJob.Hand hand = index < 0 || index >= job.crewUnits().size() ? null : job.hands().get(index);
        boolean away = hand == null || hand.homePort == null || hand.sheltering || hand.stranded || hand.entityId == null && WrightFlights.isReturning(job.crewUnits().get(index));
        return away ? null : PortMoves.port(level, player.getUUID(), hand.homePort);
    }

    private boolean shift(BuildJob.Hand hand, Swarm.Unit unit, boolean here, @Nullable DroneEntity out) {
        BlockPos from = hand.homePort;
        BlockPos to = home(unit, from, here);
        if (to.equals(from) || !PortMoves.move(level, owner, unit.id(), from, to)) {
            return false;
        }
        promised.merge(to, 1, Integer::sum);
        hand.homePort = to;
        if (out != null) {
            hand.leaves = null;
            out.setHomePort(to);
        } else if (hand.leaves == null) {
            hand.leaves = from;
        }
        job.refreshCrewSource();
        SchematicLibrary.get(level.getServer()).setDirty();
        return true;
    }
}
