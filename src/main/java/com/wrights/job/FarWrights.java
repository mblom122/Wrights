package com.wrights.job;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.drone.PortMoves;
import com.wrights.drone.PortWake;
import com.wrights.drone.PortalTrip;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightLedger;
import com.wrights.ore.OreOrders;
import com.wrights.schematic.SchematicLibrary;

/**
 * Fetches wrights from ports of the network that lie in chunks that are not loaded, when nobody nearer can do the work. The port
 * is woken for a moment, one wright moves to a port that is awake, and the chunk is let go in the same tick. The wright needs as
 * long as the way takes before it does anything there. From then on that port pays for it.
 */
public final class FarWrights {
    /** Somebody nearer often gets free by then. */
    static final int FIRST_TICKS = 100;
    /** How often a job looks again. */
    private static final int LOOK_TICKS = 10;
    /** A call that nobody repeats is over. */
    private static final int FORGET_TICKS = 100;

    /** One job, order or survey that wants somebody. */
    private static final class Call {
        private int since;
        private int asked;
        @Nullable
        private UUID wright;
        @Nullable
        private Component says;
    }

    private static final Map<Object, Call> CALLS = new HashMap<>();
    /** When each wright that is on its way gets there. */
    private static final Map<UUID, Integer> TRAVELS = new HashMap<>();

    private FarWrights() {
    }

    public static void reset() {
        CALLS.clear();
        TRAVELS.clear();
    }

    /** Whether that wright is still on its way from a far port to the one it lives in now. */
    public static boolean travels(net.minecraft.server.MinecraftServer server, UUID wright) {
        Integer until = TRAVELS.isEmpty() ? null : TRAVELS.get(wright);
        if (until != null && server.getTickCount() >= until) {
            TRAVELS.remove(wright);
            return false;
        }
        return until != null;
    }

    /** What a job, order or survey says about the far wright it called, or null. */
    @Nullable
    static Component says(ServerPlayer player, Object key) {
        Call call = CALLS.get(key);
        return call == null || player.level().getServer().getTickCount() - call.asked > FORGET_TICKS ? null : call.says;
    }

    // ------------------------------------------------------------------ who calls

    /** A job in the queue that nobody can go on now. */
    static void forJob(ServerPlayer player, SchematicLibrary library, BuildJob job, @Nullable ServerLevel level) {
        if (level == null || Math.floorMod(player.level().getServer().getTickCount() + job.id().hashCode(), LOOK_TICKS) != 0 || job.undoing() || JobManager.instant(player) || job.crewSource() == 1 || job.crewSource() == 3) {
            return;
        }
        BlockPos[] box = JobManager.jobBox(job);
        fetch(player, level, job.id(), PortMoves.asleep(level, player.getUUID(), box[0], box[1]), () -> {
            // An order knows only the wrights that are awake.
            CrewChoice choice = OreOrders.started(player.level().getServer(), job.id()) ? CrewBook.get(player.level().getServer()).going(player.getUUID(), JobType.ORES, null) : CrewRoster.choiceFor(player, library, job);
            return unit -> choice.allows(unit.id()) && CrewRoster.suits(job, unit) && CrewRoster.tooWeak(library, job, unit) == null;
        }, () -> new CrewHomes(player, level, job)::landing, () -> WrightHomes.reach(player, level, box[0], box[1], WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]), id -> true));
    }

    /** Whether a job there could get a wright from a port that sleeps. */
    static boolean any(ServerPlayer player, @Nullable ServerLevel level, BlockPos min, BlockPos max) {
        return level != null && PortWake.may(player.level().getServer(), player.getUUID()) && PortMoves.asleep(level, player.getUUID(), min, max).stream()
                .anyMatch(port -> lives(level, player, port, unit -> true));
    }

    /** Whether an order or a survey of that port could get such a wright from one that sleeps. */
    public static boolean any(ServerPlayer player, ServerLevel level, BlockPos port, Predicate<Swarm.Unit> able) {
        return PortWake.may(player.level().getServer(), player.getUUID()) && PortMoves.with(level, player.getUUID(), port).stream()
                .anyMatch(pos -> !PortMoves.runs(level, pos) && lives(level, player, pos, able));
    }

    /**
     * An order or a survey of that port that has nobody.
     *
     * @param cost what the port that the wright moves to must be able to pay
     * @return what to tell the player, or null when there is no wright to call
     */
    @Nullable
    public static Component forPort(ServerPlayer player, ServerLevel level, String what, BlockPos port, Predicate<Swarm.Unit> able, java.util.function.ToIntFunction<Swarm.Unit> cost) {
        UUID owner = player.getUUID();
        List<BlockPos> asleep = PortMoves.with(level, owner, port).stream().filter(pos -> !PortMoves.runs(level, pos)).sorted(Comparator.comparingDouble(port::distSqr)).toList();
        return fetch(player, level, List.of(what, GlobalPos.of(level.dimension(), port)), asleep, () -> able, () -> {
            List<WrightportBlockEntity> awake = PortMoves.awake(level, owner, port);
            return (unit, from) -> awake.stream().filter(to -> to.swarm().room() > 0 && WrightHomes.canLaunch(level, to.getBlockPos())
                    && (com.wrights.item.FreeWork.of(player) || to.energyStorage().canPay(cost.applyAsInt(unit)))).findFirst().map(to -> to.getBlockPos().immutable()).orElse(null);
        }, () -> null);
    }

    // ------------------------------------------------------------------ the call

    /** @param near who else there is, or null when it is known that there is nobody */
    @Nullable
    private static Component fetch(ServerPlayer player, ServerLevel level, Object key, List<BlockPos> asleep, java.util.function.Supplier<Predicate<Swarm.Unit>> ables,
            java.util.function.Supplier<BiFunction<Swarm.Unit, BlockPos, BlockPos>> landings, java.util.function.Supplier<WrightHomes.Reach> near) {
        int now = player.level().getServer().getTickCount();
        Call call = CALLS.get(key);
        if (call == null || now - call.asked > FORGET_TICKS || call.asked > now) {
            if (asleep.isEmpty()) {
                return null;
            }
            CALLS.values().removeIf(old -> now - old.asked > FORGET_TICKS || old.asked > now);
            call = new Call();
            call.since = now;
            CALLS.put(key, call);
        }
        call.asked = now;
        call.says = look(player, level, call, asleep, ables, landings, near, now);
        return call.says;
    }

    private static Component text(String key) {
        return Component.translatable("message.wrights.far_" + key);
    }

    @Nullable
    private static Component look(ServerPlayer player, ServerLevel level, Call call, List<BlockPos> asleep, java.util.function.Supplier<Predicate<Swarm.Unit>> ables,
            java.util.function.Supplier<BiFunction<Swarm.Unit, BlockPos, BlockPos>> landings, java.util.function.Supplier<WrightHomes.Reach> near, int now) {
        if (call.wright != null) {
            if (travels(player.level().getServer(), call.wright)) {
                return text("way");
            }
            // It is there, and is sent out like any other. Only if that does not happen another one is called.
            call.wright = null;
            call.since = now;
        }
        if (now - call.since < FIRST_TICKS || asleep.isEmpty()) {
            return null;
        }
        Predicate<Swarm.Unit> able = ables.get();
        List<BlockPos> ports = asleep.stream().filter(port -> lives(level, player, port, able)).toList();
        if (ports.isEmpty()) {
            return null;
        }
        if (!PortWake.may(player.level().getServer(), player.getUUID())) {
            return nobody(near) ? text("off") : null;
        }
        BiFunction<Swarm.Unit, BlockPos, BlockPos> landing = landings.get();
        boolean room = false;
        for (BlockPos port : ports) {
            Swarm known = PortWake.sleeping(level, port);
            if (known != null && goes(level, player, known, port, able, landing) == null) {
                continue;
            }
            room = true;
            switch (PortWake.ask(level, player.getUUID(), port)) {
                case LOADING -> {
                    return text("calls");
                }
                case IN_LINE -> {
                    return text("line");
                }
                case READY -> {
                    boolean moved = move(player, level, call, port, able, landing, now);
                    PortWake.done(level, port);
                    if (moved) {
                        return text("way");
                    }
                }
                case NO -> {
                }
            }
        }
        return !room && nobody(near) ? text("room") : null;
    }

    /** Nobody who is awake could come later, so it is worth telling why the far ones do not. */
    private static boolean nobody(java.util.function.Supplier<WrightHomes.Reach> near) {
        WrightHomes.Reach reach = near.get();
        return reach == null || reach.portWrights() == 0 && (!reach.playerNear() || reach.personal() == 0);
    }

    /** Whether a wright that may be lent lives in that port, as far as is known without waking it. */
    private static boolean lives(ServerLevel level, ServerPlayer player, BlockPos port, Predicate<Swarm.Unit> able) {
        if (WrightLedger.get(level.getServer()).units(level.dimension(), port) <= 0) {
            return false;
        }
        Swarm known = PortWake.sleeping(level, port);
        return known == null || known.units().stream().anyMatch(unit -> lent(level, player, unit) && able.test(unit));
    }

    /** Whole, idle, and not set to stay at its port. */
    private static boolean lent(ServerLevel level, ServerPlayer player, Swarm.Unit unit) {
        return unit.parts().complete() && !CrewBook.get(level.getServer()).stays(player.getUUID(), unit.id()) && CrewRoster.idle(player, unit.id());
    }

    private record Way(UUID wright, BlockPos to, int rotor) {
    }

    @Nullable
    private static Way goes(ServerLevel level, ServerPlayer player, Swarm swarm, BlockPos port, Predicate<Swarm.Unit> able, BiFunction<Swarm.Unit, BlockPos, BlockPos> landing) {
        for (Swarm.Unit unit : swarm.units()) {
            BlockPos to = lent(level, player, unit) && able.test(unit) ? landing.apply(unit, port) : null;
            if (to != null) {
                return new Way(unit.id(), to, unit.rotor());
            }
        }
        return null;
    }

    private static boolean move(ServerPlayer player, ServerLevel level, Call call, BlockPos from, Predicate<Swarm.Unit> able, BiFunction<Swarm.Unit, BlockPos, BlockPos> landing, int now) {
        WrightportBlockEntity port = PortMoves.port(level, player.getUUID(), from);
        Way way = port == null ? null : goes(level, player, port.swarm(), from, able, landing);
        if (way == null || !PortMoves.move(level, player.getUUID(), way.wright, from, way.to)) {
            return false;
        }
        TRAVELS.put(way.wright, now + Math.max(1, PortalTrip.flight(Math.sqrt(from.distSqr(way.to)), way.rotor)));
        call.wright = way.wright;
        return true;
    }
}
