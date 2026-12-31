package com.wrights.tidy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.PortMoves;
import com.wrights.drone.PortalTrip;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.drone.Wrightports;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.job.CrewRoster;
import com.wrights.logistics.HaulPlanner;
import com.wrights.logistics.OwnStorage;
import com.wrights.logistics.SafeGive;
import com.wrights.network.BlueprintNetwork;
import com.wrights.platform.Players;
import com.wrights.tidy.InventoryTidy.Plan;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.InventoryTidy.Wish;
import com.wrights.tidy.TidyCrew.Wright;
import com.wrights.tidy.TidyTrip.Step;

/**
 * Flies the wrights that tidy a player's inventory. One leaves the port the player wears, or a placed port around them, carries things to
 * the storage and brings back what is missing, load after load, and goes home. It takes no energy.
 *
 * <p>When a wright cannot fly on, as when the player logs out, dies, goes to another dimension or takes the port off, what it holds is put
 * where it belongs at once: see {@link TidyWork#settle}. After a crash the flight goes on when the player is back.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class TidyFleet {
    /** Blocks over a chest. */
    private static final double HOVER = 1.15;
    private static final double ARRIVE_SQR = 0.36;
    /** The player moves, so there it need not come as close. */
    private static final double AT_PLAYER_SQR = 9;
    /** It stays for a moment, so that it is seen what it does. */
    private static final int PAUSE = 5;
    /** Ahead of the player, as the cosine of how far it is to the side. */
    private static final double IN_VIEW = 0.65;
    /** So near behind the player it rises to pass over them. */
    private static final double OVERHEAD_SQR = 16;
    /** How often it is looked at whether the wright may still fly. */
    private static final int CHECK = 5;
    /** As far as a place in another dimension is counted, in blocks. */
    private static final double OTHER_WORLD = 64;

    /** @param more something is left that nobody has taken on yet */
    record Sent(int launched, TidyWait why, boolean more) {
    }

    private TidyFleet() {
    }

    // ------------------------------------------------------------------ what others ask

    /** Whether that wright is out to tidy. */
    public static boolean out(MinecraftServer server, UUID unit) {
        for (TidyTrip trip : TidyTrips.get(server).all()) {
            if (trip.unit.equals(unit)) {
                return true;
            }
        }
        return false;
    }

    /** True while {@code entity} is the wright on that flight. One whose flight is over removes itself. */
    public static boolean flies(MinecraftServer server, UUID unit, UUID entity) {
        for (TidyTrip trip : TidyTrips.get(server).all()) {
            if (trip.unit.equals(unit) && entity.equals(trip.entity)) {
                return true;
            }
        }
        return false;
    }

    /** This player's wrights that are out to tidy now. */
    public static List<DroneEntity> flyers(MinecraftServer server, UUID owner) {
        List<DroneEntity> flyers = new ArrayList<>();
        for (TidyTrip trip : TidyTrips.get(server).of(owner)) {
            DroneEntity drone = drone(server.getLevel(trip.dimension), trip);
            if (drone != null) {
                flyers.add(drone);
            }
        }
        return flyers;
    }

    // ------------------------------------------------------------------ out they go

    /**
     * Sends wrights for what the player wishes.
     *
     * @param asked  the player asked for it, so as many go as there is work for. Else one goes, and not one that a job waits for
     * @param report told what is in the way
     */
    static Sent send(ServerPlayer player, Wish wish, boolean asked, TidyReport report) {
        TidyRules rules = TidyBook.get(player.level().getServer()).open(player);
        OwnStorage storage = OwnStorage.of(player);
        Trouble whole = InventoryTidy.whole(storage);
        report.whole(whole);
        if (whole != Trouble.NONE) {
            wish.picks().forEach(slot -> report.trouble(slot, whole, rules.place(slot).item()));
            return new Sent(0, TidyWait.NONE, false);
        }
        InventoryTidy.gather(player, rules, wish);
        TidyTrips book = TidyTrips.get(player.level().getServer());
        TidyCrew crew = TidyCrew.of(player, !asked);
        int launched = 0;
        for (Wright wright : crew.free()) {
            Plan plan = InventoryTidy.plan(player, rules, wish, wright.carry(), storage, book.of(player.getUUID()), report);
            if (plan.isEmpty()) {
                return new Sent(launched, TidyWait.NONE, plan.more());
            }
            TidyTrip trip = new TidyTrip(player.getUUID(), wright.unit().id(), wright.home(), player.level().dimension(), asked).load(plan);
            book.add(trip);
            launch(player, trip, wright.unit(), report);
            launched++;
            if (!asked || !plan.more()) {
                return new Sent(launched, TidyWait.NONE, plan.more());
            }
        }
        Plan left = InventoryTidy.plan(player, rules, wish, Integer.MAX_VALUE, storage, book.of(player.getUUID()), report);
        boolean more = !left.isEmpty() || left.more();
        return new Sent(launched, left.isEmpty() ? TidyWait.NONE : launched > 0 ? TidyWait.BUSY : crew.why(), more);
    }

    private static void launch(ServerPlayer player, TidyTrip trip, Swarm.Unit unit, TidyReport report) {
        ServerLevel level = Players.level(player);
        TidyWork work = work(player, trip, report);
        if (trip.home == null && trip.step() == Step.TAKE) {
            // It leaves from the player's own back, so it has them with it.
            work.take();
            TidyTrips.get(player.level().getServer()).setDirty();
        }
        OwnStorage.Stop stop = work.stop();
        if (trip.since < 0) {
            trip.since = level.getGameTime();
        }
        if (trip.step() == Step.DONE) {
            // The player changed their mind before it was out of the port.
            over(player, trip, null);
            return;
        }
        DroneEntity drone = new DroneEntity(ModEntities.DRONE.get(), level);
        drone.assignUnit(unit.id());
        drone.setParts(unit.parts());
        drone.setTidying(true);
        drone.setCarried(trip.shown());
        trip.entity = drone.getUUID();
        level.addFreshEntity(drone);
        Vec3 to = stop == null ? beside(player, trip) : reaches(level, stop) ? above(stop.at().pos()) : player.position().add(0, player.getBbHeight() + 3, 0);
        if (trip.home == null) {
            drone.departFromPlayer(player, to, 0, 1);
        } else {
            drone.departFromBlock(trip.home, to, 0, 1);
        }
        BlueprintNetwork.syncJobs(player);
    }

    // ------------------------------------------------------------------ each tick

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        TidyTrips book = TidyTrips.get(event.getServer());
        if (book.all().isEmpty()) {
            return;
        }
        for (TidyTrip trip : List.copyOf(book.all())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(trip.owner);
            // After a crash it goes on when the player is back. Until then the world keeps what it holds.
            if (player != null) {
                step(player, book, trip);
            }
        }
    }

    private static void step(ServerPlayer player, TidyTrips book, TidyTrip trip) {
        ServerLevel level = Players.level(player);
        if (!here(player) || !level.dimension().equals(trip.dimension)) {
            settle(player, trip);
            return;
        }
        long now = level.getGameTime();
        DroneEntity drone = drone(level, trip);
        if (drone == null || now % CHECK == 0) {
            Swarm.Unit unit = unit(player, trip);
            if (unit == null || HaulPlanner.onJob(player.level().getServer(), trip.owner, trip.unit) || trip.since >= 0 && now - trip.since > WrightsConfig.haulTripTicks()) {
                // The port or the wright is gone, a job took it, or it does not get there.
                settle(player, trip);
                return;
            }
            if (drone == null) {
                launch(player, trip, unit, TidyPort.report(player, trip.asked));
                return;
            }
        }
        if (drone.launching()) {
            return;
        }
        if (trip.pause > 0) {
            trip.pause--;
            return;
        }
        TidyWork work = work(player, trip, TidyPort.report(player, trip.asked));
        Step step = trip.step();
        if (step == Step.STORE || step == Step.FETCH) {
            Step before = step;
            OwnStorage.Stop stop = trip.stop;
            if (stop == null) {
                stop = work.stop();
                book.setDirty();
                trip.until = stop == null || reaches(level, stop) ? 0 : now + 2L * PortalTrip.flight(away(drone, stop), drone.rotor());
            }
            step = trip.step();
            if (stop == null || step != before) {
                TidyPort.changed(player);
                return;
            }
            if (trip.until > 0 ? now < trip.until : !flown(drone, above(stop.at().pos()), ARRIVE_SQR)) {
                return;
            }
            work.arrive();
        } else if (step != Step.DONE) {
            if (!atPlayer(player, drone, beside(player, trip)) || step == Step.TAKE && !trip.asked && TidyPort.occupied(player)) {
                return;
            }
            if (step == Step.TAKE) {
                work.take();
            } else {
                work.hand();
            }
        } else {
            onward(player, trip, drone);
            return;
        }
        trip.since = now;
        trip.pause = PAUSE;
        drone.setCarried(trip.shown());
        book.setDirty();
        TidyPort.changed(player);
    }

    /** One that is done goes for the next load from where it is, or else home. */
    private static void onward(ServerPlayer player, TidyTrip trip, DroneEntity drone) {
        Swarm.Unit unit = unit(player, trip);
        Plan next = unit == null || CrewRoster.wanted(player, trip.unit, trip.home) ? null : TidyPort.next(player, trip, new Wright(unit, trip.home).carry());
        if (next == null || next.isEmpty()) {
            over(player, trip, drone);
            return;
        }
        trip.load(next);
        trip.tried.clear();
        trip.since = player.level().getGameTime();
        TidyTrips.get(player.level().getServer()).setDirty();
        TidyPort.changed(player);
    }

    /** The flight is over, and nothing is held any more. */
    private static void over(ServerPlayer player, TidyTrip trip, @Nullable DroneEntity drone) {
        TidyTrips.get(player.level().getServer()).remove(trip);
        if (drone != null) {
            drone.setTidying(false);
            drone.setCarried(ItemStack.EMPTY);
            boolean lives = trip.home == null ? player.level() == drone.level() : drone.level() instanceof ServerLevel level && PortMoves.port(level, trip.owner, trip.home) != null;
            if (lives && here(player) && !player.hasDisconnected() && unit(player, trip) != null && !HaulPlanner.onJob(player.level().getServer(), trip.owner, trip.unit)) {
                drone.flyHome(player, 0, 1, trip.home);
            } else {
                // Nobody sees it, or a job has the wright now and sends it out itself.
                drone.discard();
            }
        }
        TidyPort.over(player, trip);
        TidyPort.changed(player);
        BlueprintNetwork.syncJobs(player);
    }

    // ------------------------------------------------------------------ when it cannot fly on

    private static boolean here(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator();
    }

    private static void settle(ServerPlayer player, TidyTrip trip) {
        work(player, trip, TidyPort.report(player, trip.asked)).settle(here(player));
        over(player, trip, drone(player.level().getServer().getLevel(trip.dimension), trip));
    }

    static void settleAll(ServerPlayer player) {
        TidyTrips.get(player.level().getServer()).of(player.getUUID()).forEach(trip -> settle(player, trip));
    }

    /** Before the player is saved, so that what they get is saved with them. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            settleAll(player);
        }
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        event.getServer().getPlayerList().getPlayers().forEach(TidyFleet::settleAll);
    }

    /** Gives the player what waited for room. */
    static void unload(ServerPlayer player) {
        TidyTrips book = TidyTrips.get(player.level().getServer());
        if (book.pile(player.getUUID()).isEmpty() || !here(player)) {
            return;
        }
        for (ItemStack stack : book.takePile(player.getUUID())) {
            book.keep(player.getUUID(), SafeGive.give(player, stack));
        }
    }

    // ------------------------------------------------------------------ small things

    private static TidyWork work(ServerPlayer player, TidyTrip trip, TidyReport report) {
        TidyTrips book = TidyTrips.get(player.level().getServer());
        return new TidyWork(player, TidyBook.get(player.level().getServer()).open(player), trip, report, stack -> book.keep(player.getUUID(), stack));
    }

    @Nullable
    private static DroneEntity drone(@Nullable ServerLevel level, TidyTrip trip) {
        return level != null && trip.entity != null && level.getEntity(trip.entity) instanceof DroneEntity drone && drone.isAlive() ? drone : null;
    }

    /** The wright, when it still lives where it came from. */
    @Nullable
    private static Swarm.Unit unit(ServerPlayer player, TidyTrip trip) {
        WrightportBlockEntity port = trip.home == null ? null : PortMoves.port(Players.level(player), trip.owner, trip.home);
        Swarm swarm = trip.home == null ? Wrightports.swarm(player) : port == null ? Swarm.EMPTY : port.swarm();
        return swarm.units().stream().filter(unit -> unit.id().equals(trip.unit) && unit.parts().complete()).findFirst().orElse(null);
    }

    /** Whether it can fly there. */
    private static boolean reaches(ServerLevel level, OwnStorage.Stop stop) {
        return level.dimension().equals(stop.at().dimension()) && level.isPositionEntityTicking(stop.at().pos());
    }

    private static double away(DroneEntity drone, OwnStorage.Stop stop) {
        return drone.level().dimension().equals(stop.at().dimension()) ? Math.sqrt(drone.distanceToSqr(Vec3.atCenterOf(stop.at().pos()))) : OTHER_WORLD;
    }

    private static Vec3 above(BlockPos pos) {
        return Vec3.atCenterOf(pos).add(0, HOVER, 0);
    }

    /**
     * In front of the player, a little to one side, so that they see what it takes and brings. Several do not fly into each other.
     * In a narrow place it is this side of the wall.
     */
    private static Vec3 beside(ServerPlayer player, TidyTrip trip) {
        int place = Math.floorMod(trip.unit.hashCode(), 8);
        float side = (place % 2 == 0 ? 1 : -1) * (place / 2 % 2 == 0 ? 24F : 40F);
        Vec3 eyes = player.getEyePosition();
        Vec3 way = Vec3.directionFromRotation(0F, player.getYRot() + side).scale(place < 4 ? 2.2 : 3.2).add(0, 0.3, 0);
        var wall = player.level().clip(new ClipContext(eyes, eyes.add(way), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double free = wall.getType() == HitResult.Type.MISS ? way.length() : Math.max(0, wall.getLocation().distanceTo(eyes) - 0.6);
        return eyes.add(way.normalize().scale(free));
    }

    /** Flies on to the player, and tells whether it is there. One that comes from behind goes on over their head until they see it. */
    private static boolean atPlayer(ServerPlayer player, DroneEntity drone, Vec3 spot) {
        Vec3 from = drone.position().subtract(player.getEyePosition());
        double ahead = from.multiply(1, 0, 1).normalize().dot(Vec3.directionFromRotation(0F, player.getYRot()));
        if (ahead > IN_VIEW && from.lengthSqr() <= AT_PLAYER_SQR && player.hasLineOfSight(drone) || drone.distanceToSqr(spot) <= ARRIVE_SQR) {
            return true;
        }
        flown(drone, ahead < 0 && from.horizontalDistanceSqr() < OVERHEAD_SQR ? spot.add(0, 1.4, 0) : spot, 0);
        return false;
    }

    /** Flies on, and tells whether it is there. */
    private static boolean flown(DroneEntity drone, Vec3 to, double near) {
        double distance = drone.distanceToSqr(to);
        if (distance <= near) {
            return true;
        }
        double step = WrightTier.flyClose(drone.rotor());
        drone.travel(to, distance > 64 ? step * 2.1 : step);
        return false;
    }
}
