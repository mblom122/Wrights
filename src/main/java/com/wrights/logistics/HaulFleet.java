package com.wrights.logistics;

import java.util.HashSet;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.PortWake;
import com.wrights.drone.PortalTrip;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightLedger;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;

/**
 * Flies the hauls the planner started. A wright leaves its port, takes the items out of the source chest
 * when it gets there, puts them in the target chest when it gets there, and flies home.
 * <p>
 * The chest index is never trusted here: both chests are opened and checked on arrival. Items that a
 * target will not take go to another chest that wants them, else back to where they came from, else to
 * the owner, else onto the ground at the port. They are never deleted.
 * <p>
 * A haul to or from the owner's digital storage network flies to the block the network is bound at. What the
 * network does not take, or cannot take because it went dark on the way, stays with the wright like any other cargo.
 */
public final class HaulFleet {
    /** How close to the spot above a chest counts as being there. */
    private static final double ARRIVE_SQR = 0.36D;
    private static final double HOVER = 1.15D;

    /** Wrights sent straight on to a next load this tick. No more of them a tick than the planner starts hauls. */
    private static int chained;

    private HaulFleet() {
    }

    /** True while {@code entity} is the wright flying this haul. A flyer of a haul that is over removes itself. */
    public static boolean flies(ServerLevel level, UUID trip, UUID entity) {
        HaulTrip found = StorageLedger.get(level.getServer()).trip(trip);
        return found != null && entity.equals(found.entityId());
    }

    /** Moves every haul one step. Called once a tick, also while sorting is off, so open hauls are put away. */
    public static void tick(MinecraftServer server) {
        StorageLedger ledger = StorageLedger.get(server);
        if (ledger.trips().isEmpty()) {
            return;
        }
        chained = 0;
        for (HaulTrip trip : List.copyOf(ledger.trips())) {
            step(server, ledger, trip);
        }
    }

    /**
     * Ends every haul that fetches from or carries to this chest, for when the chest is taken away. What a wright
     * already carries is put away as {@link #end} does. A haul whose port is not loaded is left: it finds the chest gone
     * when it gets there.
     */
    public static void endAt(MinecraftServer server, GlobalPos chest) {
        StorageLedger ledger = StorageLedger.get(server);
        for (HaulTrip trip : List.copyOf(ledger.trips())) {
            if (!trip.source().equals(chest) && !trip.target().equals(chest)) {
                continue;
            }
            ServerLevel level = server.getLevel(trip.port().dimension());
            if (level != null && level.isLoaded(trip.port().pos())) {
                end(server, ledger, level, trip);
            }
        }
    }

    private static void step(MinecraftServer server, StorageLedger ledger, HaulTrip trip) {
        ServerLevel level = server.getLevel(trip.port().dimension());
        BlockPos home = trip.port().pos();
        if (level == null || !level.isLoaded(home)) {
            // The port is not loaded. The trip keeps what it carries until it is, but it does not hold on to the chests
            // for ever: other ports may share them. After the time a haul may take, what it carries waits at the port.
            if (level != null && level.getGameTime() - trip.started() > WrightsConfig.haulTripTicks()) {
                keep(ledger, level, trip);
            }
            return;
        }
        WrightportBlockEntity port = level.getBlockEntity(home) instanceof WrightportBlockEntity found ? found : null;
        Swarm.Unit wright = port == null ? null : unit(port, trip.unit());
        if (wright == null || !WrightsConfig.chestSorting() || level.getGameTime() - trip.started() > WrightsConfig.haulTripTicks()
                || HaulPlanner.onJob(server, port.owner(), trip.unit())) {
            // The port or the wright is gone, the haul took too long, or a build took the wright.
            end(server, ledger, level, trip);
            return;
        }
        DroneEntity drone = trip.entityId() != null && level.getEntity(trip.entityId()) instanceof DroneEntity flyer && flyer.isAlive() ? flyer : null;
        if (drone == null) {
            launch(level, trip, wright);
            return;
        }
        if (drone.launching()) {
            return;
        }
        GlobalPos chest = trip.phase() == HaulTrip.Phase.TO_TARGET ? trip.target() : trip.source();
        if (trip.phase() == HaulTrip.Phase.TO_TARGET && !trip.cargo().isEmpty() && !level.isPositionEntityTicking(chest.pos()) && asleep(ledger, level, port, trip, drone)) {
            return;
        }
        if (!ChestSpots.loaded(level, chest.pos())) {
            // Never into a chunk that is not loaded: the chest counts as gone.
            arrived(server, ledger, level, port, trip, drone);
            return;
        }
        Vec3 above = Vec3.atCenterOf(chest.pos()).add(0.0D, HOVER, 0.0D);
        double distance = drone.distanceToSqr(above);
        if (distance > ARRIVE_SQR) {
            double step = WrightTier.flyClose(drone.rotor());
            drone.travel(above, distance > 64.0D ? step * 2.1D : step);
            return;
        }
        arrived(server, ledger, level, port, trip, drone);
    }

    /**
     * A chest in a chunk where nothing runs. The wright cannot fly there, so it waits where it is for as long as the way there and
     * back takes. Then the chunk is woken for a moment and the chest is filled.
     *
     * @return whether it still waits
     */
    private static boolean asleep(StorageLedger ledger, ServerLevel level, WrightportBlockEntity port, HaulTrip trip, DroneEntity drone) {
        BlockPos chest = trip.target().pos();
        ChestTag tag = ledger.tag(trip.target());
        if (tag == null || !NetStock.wakes(tag) || !PortWake.may(level, port.owner(), chest)) {
            return false;
        }
        long now = level.getGameTime();
        if (trip.farUntil == 0) {
            trip.farUntil = now + 2L * PortalTrip.flight(Math.sqrt(drone.distanceToSqr(Vec3.atCenterOf(chest))), drone.rotor());
        }
        if (now < trip.farUntil) {
            return true;
        }
        PortWake.Answer answer = PortWake.ask(level, port.owner(), chest);
        boolean waits = answer == PortWake.Answer.LOADING || answer == PortWake.Answer.IN_LINE;
        if (waits && PortWake.waited(level, chest) > NetStock.WAIT_TICKS) {
            PortWake.giveUp(level, chest);
            return false;
        }
        return waits;
    }

    /** Ends a haul whose port is not loaded, without waking it: what the wright carries is laid with what waits at the port. */
    private static void keep(StorageLedger ledger, ServerLevel level, HaulTrip trip) {
        trip.cargo().forEach(stack -> ledger.hold(trip.port(), stack));
        trip.cargo().clear();
        ledger.removeTrip(trip.id());
        if (trip.entityId() != null && level.getEntity(trip.entityId()) instanceof DroneEntity drone) {
            drone.discard();
        }
    }

    private static Swarm.Unit unit(WrightportBlockEntity port, UUID id) {
        for (Swarm.Unit unit : port.swarm().units()) {
            if (unit.id().equals(id)) {
                return unit;
            }
        }
        return null;
    }

    /** Every haul leaves from the port, also one that carries on after the server was stopped. */
    private static void launch(ServerLevel level, HaulTrip trip, Swarm.Unit wright) {
        DroneEntity drone = new DroneEntity(ModEntities.DRONE.get(), level);
        drone.assignUnit(wright.id());
        drone.setParts(wright.parts());
        drone.setHaulTrip(trip.id());
        trip.entityId(drone.getUUID());
        level.addFreshEntity(drone);
        GlobalPos first = trip.phase() == HaulTrip.Phase.TO_TARGET ? trip.target() : trip.source();
        // Where nothing runs it would be lost, so then it waits over its port.
        BlockPos to = level.isPositionEntityTicking(first.pos()) ? first.pos() : trip.port().pos().above(2);
        drone.departFromBlock(trip.port().pos(), Vec3.atCenterOf(to).add(0.0D, HOVER, 0.0D), 0, 1);
        show(trip, drone);
    }

    private static void show(HaulTrip trip, DroneEntity drone) {
        drone.setCarried(trip.cargo().isEmpty() ? ItemStack.EMPTY : trip.cargo().getFirst().copyWithCount(Math.max(1, trip.carried())));
    }

    private static void arrived(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port,
            HaulTrip trip, DroneEntity drone) {
        if (trip.phase() != HaulTrip.Phase.TO_SOURCE && trip.cargo().isEmpty()) {
            // It has delivered and waited a tick over the chest for its turn to be planned.
            onward(server, ledger, level, port, trip, drone);
            return;
        }
        switch (trip.phase()) {
            case TO_SOURCE -> {
                if (!pickUp(server, ledger, level, port, trip)) {
                    end(server, ledger, level, trip);
                    return;
                }
                // Loaded: on to the chest the haul was planned for.
                trip.phase(HaulTrip.Phase.TO_TARGET);
                ledger.setDirty();
                show(trip, drone);
                return;
            }
            case TO_TARGET -> {
                int had = trip.carried();
                deliver(server, ledger, level, trip, trip.target(), true);
                trip.tried().add(trip.target());
                if (trip.carried() < had) {
                    ChestTag from = ledger.tag(trip.source());
                    ChestTag to = ledger.tag(trip.target());
                    ledger.routes().count(server, trip, HaulKind.of(from == null ? ChestRole.STORAGE : from.role(), to == null ? ChestRole.STORAGE : to.role()));
                }
            }
            case BACK -> {
                deliver(server, ledger, level, trip, trip.source(), false);
                trip.tried().add(trip.source());
            }
        }
        ledger.setDirty();
        show(trip, drone);
        if (trip.cargo().isEmpty()) {
            onward(server, ledger, level, port, trip, drone);
        } else if (!redirect(ledger, level, trip)) {
            end(server, ledger, level, trip);
        }
    }

    /**
     * A wright that has delivered everything goes for the next load of its net from where it is, with no flight
     * home in between. The new load is a haul of its own: reserved, paid for at its pick-up and timed like any
     * other. With nothing more to carry the haul ends and the wright flies home.
     */
    private static void onward(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port, HaulTrip trip,
            DroneEntity drone) {
        Swarm.Unit wright = port == null ? null : unit(port, trip.unit());
        if (wright != null && chained >= WrightsConfig.haulTripsPerTick()) {
            // Planning is spread over the ticks. It hovers where it is and is planned on one of the next.
            return;
        }
        HaulPlanner.Move move = wright == null ? null : HaulPlanner.onward(server, ledger, level, port, wright);
        if (move == null) {
            end(server, ledger, level, trip);
            return;
        }
        chained++;
        ledger.removeTrip(trip.id());
        HaulTrip next = new HaulTrip(UUID.randomUUID(), trip.port(), trip.unit(), move.source().pos(), move.target().pos(), move.item(), move.count(),
                level.getGameTime(), move.route());
        next.entityId(drone.getUUID());
        ledger.addTrip(next);
        drone.setHaulTrip(next.id());
        show(next, drone);
    }

    /** Takes the items out of the source chest and pays for the haul. False when there is nothing to carry. */
    private static boolean pickUp(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port, HaulTrip trip) {
        // What the player has said since it left holds here: nothing is taken for what is paused or taken away.
        int most = trip.route() == null ? trip.count() : routeTakes(server, ledger, level, port, trip);
        if (most <= 0) {
            return false;
        }
        ChestTag source = ledger.tag(trip.source());
        ChestTag target = ledger.tag(trip.target());
        if (source != null && !PortStorage.mayUse(server, ledger, trip.port(), source) || target != null && !PortStorage.mayUse(server, ledger, trip.port(), target)) {
            // The player has picked another storage for the port since. Nothing is taken.
            return false;
        }
        if (HeldCargo.from(trip)) {
            return pickUpHeld(server, ledger, level, port, trip, target);
        }
        HaulKind kind = HaulKind.of(source == null ? ChestRole.STORAGE : source.role(), target == null ? ChestRole.STORAGE : target.role());
        if (trip.route() == null && ledger.routes().paused(server, trip.port(), kind)) {
            return false;
        }
        if (source == null) {
            return pickUpDigital(ledger, level, port, trip, target, most);
        }
        ItemAccess access = source == null || !ChestSpots.loaded(level, trip.source().pos()) ? null
                : source.sided() ? ItemAccess.anySide(level, trip.source().pos()) : ItemAccess.at(level, trip.source().pos());
        // The digital network takes what a storage chest would.
        boolean known = target != null || DigitalStore.at(server, ledger, level, trip.port(), trip.target()) != null;
        // The tags may have changed since the haul was planned. An untagged chest is never opened.
        if (access == null || !known || trip.route() == null && !SideWork.carries(level, source, target, trip.item())) {
            return false;
        }
        HaulRoute leg = leg(route(ledger, level, trip), trip);
        int straight = leg == null ? 0 : HaulRoutes.outOf(level, leg, source);
        boolean machine = source.role() == ChestRole.MACHINE || straight != 0;
        if (machine) {
            // What a machine has made cannot be put back into it, so the port is asked before anything is taken.
            if (!port.energyStorage().canPay(WrightsConfig.haulEnergy(most))) {
                return false;
            }
            if (straight != 0) {
                SideWork.take(SideWork.through(level, source, straight), trip, most);
            } else {
                SideWork.take(level, source, trip, most, trip.route() != null || target != null && (target.sided() || target.role() == ChestRole.REQUEST));
            }
        }
        if (!machine && trip.route() == null && source.role() == ChestRole.DUMP && (target == null || target.role() == ChestRole.STORAGE)) {
            int load = load(server, ledger, level, port, trip, source, target);
            most = load > most && port.energyStorage().canPay(WrightsConfig.haulEnergy(load)) ? load : most;
        }
        if (!machine && source.gives() && source.out() != null) {
            // Never more than the player lets it give, also when the list was changed while the wright flew.
            SideWork.take(SideWork.given(source, access), trip, most);
        }
        int want = machine || source.gives() && source.out() != null ? 0 : most;
        for (int slot = 0; slot < access.slots() && want > 0; slot++) {
            // A slot gives a stack at a time, and one of the mod's own chests may hold more than one in a slot.
            while (want > 0 && access.stack(slot).is(trip.item())) {
                ItemStack taken = access.extract(slot, want);
                if (taken.isEmpty()) {
                    break;
                }
                want -= taken.getCount();
                trip.load(taken);
            }
        }
        if (trip.cargo().isEmpty()) {
            // Someone emptied it first. Looked at again now, so that no other wright is sent for what is not there.
            StorageIndex.look(server, ledger, trip.source());
            return false;
        }
        if (!port.energyStorage().consume(WrightsConfig.haulEnergy(trip.carried())) && !machine) {
            // The port ran out of energy on the way. Everything goes straight back in.
            putBack(trip, access);
        }
        access.changed();
        StorageIndex.look(server, ledger, trip.source());
        return !trip.cargo().isEmpty();
    }

    /** As many as the wright can carry of what lies in a Dump chest now, that no other is on its way for and that there is room for where it goes. */
    private static int load(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port, HaulTrip trip, ChestTag source, @Nullable ChestTag target) {
        Swarm.Unit wright = unit(port, trip.unit());
        if (wright == null) {
            return 0;
        }
        StorageIndex.look(server, ledger, trip.source());
        Reservation.Book others = new Reservation.Book(ledger.trips().stream().filter(other -> other != trip).toList());
        long room;
        if (target != null) {
            StorageIndex.look(server, ledger, trip.target());
            room = others.room(trip.target(), StorageIndex.of(trip.target()), trip.item());
        } else {
            DigitalStore.Spot digital = DigitalStore.at(server, ledger, level, trip.port(), trip.target());
            room = digital == null ? 0L : digital.room(trip.item()) - others.incoming(trip.target(), trip.item());
        }
        long lies = SideWork.lies(source, StorageIndex.of(trip.source()).counts(), trip.item()) - others.taken(trip.source(), trip.item());
        return (int) Math.clamp(Math.min(room, lies), 0L, WrightsConfig.haulCarry(wright.fabricator()));
    }

    /** The route the haul is for, as it is now. Null when it is for none, or the player has deleted it. */
    @Nullable
    private static HaulRoute route(StorageLedger ledger, ServerLevel level, HaulTrip trip) {
        return trip.route() == null ? null
                : ledger.routes().route(WrightLedger.get(level.getServer()).owner(trip.port().dimension(), trip.port().pos()), trip.route());
    }

    /** The part of the route from where the haul fetches to where it goes, or null when the route no longer goes there. */
    @Nullable
    private static HaulRoute leg(@Nullable HaulRoute route, HaulTrip trip) {
        return route == null ? null : route.leg(trip.source(), trip.target());
    }

    /** How many a wright that has come to fetch for a route may take now, with both chests looked at again. 0 when the route is paused, changed or gone. */
    private static int routeTakes(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port, HaulTrip trip) {
        HaulRoute route = leg(route(ledger, level, trip), trip);
        if (route == null || route.paused() || !route.carries(trip.item())) {
            return 0;
        }
        StorageIndex.look(server, ledger, trip.source());
        StorageIndex.look(server, ledger, trip.target());
        HaulRound round = new HaulRound(ledger, level, PortStorage.hauls(server, ledger, trip.port()), ledger.trips().stream().filter(other -> other != trip).toList());
        ChestTag to = ledger.tag(trip.target());
        DigitalStore.Spot digital = round.digital();
        ChestTag from = ledger.tag(trip.source());
        from = from == null && digital != null && digital.pos().equals(trip.source()) ? digital.tag() : from;
        if (from == null || to == null || !round.routes().contains(route) || !ChestSpots.loaded(level, trip.target().pos())
                || route.from() == null && from.role() != ChestRole.STORAGE) {
            return 0;
        }
        HaulPlanner.Move move = HaulRoutes.part(round, route, from, to, trip.item(), trip.count(), false).move();
        return move == null ? 0 : move.count();
    }

    /** Takes what waits at the port itself, to carry it to a chest that takes it now. False when it is gone or the port cannot pay. */
    private static boolean pickUpHeld(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port, HaulTrip trip,
            @Nullable ChestTag target) {
        boolean known = target != null || DigitalStore.at(server, ledger, level, trip.port(), trip.target()) != null;
        if (!known || !port.energyStorage().canPay(WrightsConfig.haulEnergy(trip.count()))) {
            return false;
        }
        for (ItemStack taken : ledger.takeHeld(trip.port(), trip.item(), trip.count())) {
            trip.load(taken);
        }
        if (trip.cargo().isEmpty()) {
            return false;
        }
        port.energyStorage().consume(WrightsConfig.haulEnergy(trip.carried()));
        return true;
    }

    /** Takes the items out of the digital network, for a request chest or a route. False when it gave nothing or is not there. */
    private static boolean pickUpDigital(StorageLedger ledger, ServerLevel level, WrightportBlockEntity port, HaulTrip trip, @Nullable ChestTag target, int most) {
        DigitalStore.Spot digital = DigitalStore.at(level.getServer(), ledger, level, trip.port(), trip.source());
        if (digital == null || target == null || trip.route() == null && target.role() != ChestRole.REQUEST
                && !(target.sided() && SideWork.asked(level, target, trip.item()))) {
            return false;
        }
        // A network that reaches into tagged chests may give what lies in one of them: in the request chest itself,
        // or in another, which this haul would only empty. All of them are counted before and after, which moves nothing.
        List<ItemAccess> read = new ArrayList<>();
        for (ChestTag chest : ledger.all()) {
            if (chest.pos().dimension().equals(level.dimension()) && ChestSpots.loaded(level, chest.pos().pos())
                    && (chest.pos().equals(target.pos()) || DigitalSeen.sees(digital, chest))) {
                ItemAccess access = ItemAccess.at(level, chest.pos().pos());
                if (access != null) {
                    read.add(access);
                }
            }
        }
        long before = 0L;
        for (ItemAccess access : read) {
            before += access.count(trip.item());
        }
        digital.take(trip.item(), most).forEach(trip::load);
        long after = 0L;
        for (ItemAccess access : read) {
            after += access.count(trip.item());
        }
        if (after < before) {
            // It did: no chest is fuller for this haul. Everything goes back into the network, what the network
            // does not take stays with the wright, and the two are left alone.
            DigitalSeen.ring(target.pos(), digital.pos(), level.getGameTime());
            putIn(trip, digital, false);
            StorageIndex.look(level.getServer(), ledger, target.pos());
            if (trip.cargo().isEmpty()) {
                return false;
            }
        }
        if (trip.cargo().isEmpty()) {
            // It said it had some and gave none. Left alone for a while, so no wright keeps trying.
            HaulPlanner.refused(trip.source(), level.getGameTime());
            return false;
        }
        if (!port.energyStorage().consume(WrightsConfig.haulEnergy(trip.carried()))) {
            putIn(trip, digital, false);
        }
        return !trip.cargo().isEmpty();
    }

    /**
     * Puts what the trip carries into the digital network, as far as the network takes it. The rest stays cargo.
     *
     * @param asTarget true to follow the network's filter; false to return items it gave out
     */
    private static void putIn(HaulTrip trip, DigitalStore.Spot digital, boolean asTarget) {
        for (Iterator<ItemStack> cargo = trip.cargo().iterator(); cargo.hasNext();) {
            ItemStack stack = cargo.next();
            if (asTarget && !digital.member().filter().matches(stack)) {
                continue;
            }
            digital.put(stack);
            if (stack.isEmpty()) {
                cargo.remove();
            }
        }
    }

    private static void putBack(HaulTrip trip, ItemAccess access) {
        for (Iterator<ItemStack> cargo = trip.cargo().iterator(); cargo.hasNext();) {
            if (insert(access, cargo.next(), Integer.MAX_VALUE)) {
                cargo.remove();
            }
        }
    }

    /**
     * Puts what the trip carries into a chest, as far as the chest's tag and its room allow.
     *
     * @param asTarget true to follow the tag's rules; false to return items to the chest they came from
     */
    private static void deliver(MinecraftServer server, StorageLedger ledger, ServerLevel level, HaulTrip trip, GlobalPos pos, boolean asTarget) {
        ChestTag chest = ledger.tag(pos);
        if (chest == null) {
            DigitalStore.Spot digital = DigitalStore.at(server, ledger, level, trip.port(), pos);
            if (digital != null) {
                int before = trip.carried();
                // If the network sees the chest these came from, it may lay them straight back into it. Counted before and after.
                ItemAccess came = asTarget && ledger.tag(trip.source()) != null && ChestSpots.loaded(level, trip.source().pos())
                        ? ItemAccess.at(level, trip.source().pos()) : null;
                long lay = came == null ? 0L : came.count(trip.item());
                putIn(trip, digital, asTarget);
                if (asTarget && trip.carried() == before) {
                    HaulPlanner.refused(pos, level.getGameTime());
                }
                if (came != null) {
                    long lies = came.count(trip.item());
                    long now = level.getGameTime();
                    if (lies > lay) {
                        DigitalSeen.ring(trip.source(), pos, now);
                        StorageIndex.look(server, ledger, trip.source());
                    } else if (before > trip.carried()
                            && DigitalSeen.carried(trip.source(), pos, trip.item(), before - trip.carried(), lies, digital.count(trip.item()), now)) {
                        StorageIndex.look(server, ledger, trip.source());
                    }
                }
            }
            return;
        }
        if (!pos.dimension().equals(level.dimension()) || !ChestSpots.loaded(level, pos.pos())
                || asTarget && !PortStorage.mayUse(server, ledger, trip.port(), chest)) {
            return;
        }
        ItemAccess access = chest.sided() ? ItemAccess.anySide(level, pos.pos()) : ItemAccess.at(level, pos.pos());
        if (access == null) {
            // Broken or blocked since the haul was planned. Looking again takes it out of the plans.
            StorageIndex.look(server, ledger, pos);
            return;
        }
        // A route that keeps a number there brings no more than is lacking, whatever has been put in since it was planned.
        HaulRoute whole = asTarget ? route(ledger, level, trip) : null;
        HaulRoute route = whole == null || !whole.carries(trip.item()) ? null : whole.legs().stream().filter(leg -> leg.to().equals(pos)).findFirst().orElse(null);
        boolean keeps = route != null && route.much() == HaulRoute.Much.KEEP;
        // When the player has changed the route since the wright took off, it is no fault of this block that it takes nothing.
        boolean told = trip.route() == null || route != null;
        int straight = route == null ? 0 : HaulRoutes.into(level, route, chest, trip.item());
        if (straight != 0) {
            int had = trip.carried();
            SideWork.put(level, chest, straight, trip, keeps ? route.count() : Integer.MAX_VALUE, HaulRoutes.line(route, trip.item()));
            StorageIndex.look(server, ledger, pos);
            if (trip.carried() == had && !keeps) {
                HaulPlanner.refused(pos, level.getGameTime());
            }
            return;
        }
        if (chest.role() == ChestRole.MACHINE) {
            // Into its own sides only, and nothing is ever returned to a machine: what it made does not go back in.
            int had = trip.carried();
            if (asTarget) {
                SideWork.put(level, chest, trip, keeps ? route.count() : Integer.MAX_VALUE);
                StorageIndex.look(server, ledger, pos);
                if (trip.carried() == had && !keeps && told) {
                    HaulPlanner.refused(pos, level.getGameTime());
                }
            }
            return;
        }
        int before = trip.carried();
        boolean asked = false;
        for (Iterator<ItemStack> cargo = trip.cargo().iterator(); cargo.hasNext();) {
            ItemStack stack = cargo.next();
            int allowed = Integer.MAX_VALUE;
            if (asTarget) {
                // A request chest takes what its lines ask for; a storage chest what its filter lets in.
                if ((chest.role() == ChestRole.STORAGE || chest.role() == ChestRole.SUPPLY) && !chest.filter().matches(stack)) {
                    continue;
                }
                allowed = switch (chest.role()) {
                    // A request is filled to its count and not past it.
                    case REQUEST -> (int) Math.max(0L, chest.filter().wanted(
                            net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())) - access.count(stack.getItem()));
                    case STORAGE -> Integer.MAX_VALUE;
                    // Only a route brings anything here, and only while the player has it.
                    case DUMP, SUPPLY -> route != null ? Integer.MAX_VALUE : 0;
                    case MACHINE -> 0;
                };
                if (keeps) {
                    allowed = (int) Math.clamp(route.count() - HaulRoutes.count(access, HaulRoutes.line(route, trip.item())), 0L, allowed);
                }
            }
            asked |= allowed > 0;
            if (insert(access, stack, allowed)) {
                cargo.remove();
            }
        }
        access.changed();
        StorageIndex.look(server, ledger, pos);
        if (asTarget && trip.carried() == before && (asked || trip.route() == null)) {
            // It took nothing though the plan said it would. Left alone for a while, so no wright keeps trying.
            HaulPlanner.refused(pos, level.getGameTime());
        }
    }

    /** Moves up to {@code limit} of the stack into the chest, a stack at a time. True when all of it went in. */
    private static boolean insert(ItemAccess access, ItemStack stack, int limit) {
        int left = Math.min(limit, stack.getCount());
        while (left > 0) {
            int part = Math.min(left, stack.getMaxStackSize());
            int rest = access.insert(stack.copyWithCount(part)).getCount();
            stack.shrink(part - rest);
            left -= part;
            if (rest > 0) {
                break;
            }
        }
        return stack.isEmpty();
    }

    /** Picks where a wright that still carries items flies next. False when no chest is left to try. */
    private static boolean redirect(StorageLedger ledger, ServerLevel level, HaulTrip trip) {
        if (trip.route() != null && back(ledger, level, trip)) {
            // What the player wanted there and nowhere else goes back to where it lay.
            return true;
        }
        Set<GlobalPos> skip = new HashSet<>(trip.tried());
        skip.add(trip.source());
        HaulPlanner.Target next = HaulPlanner.target(ledger, level, PortStorage.hauls(level.getServer(), ledger, trip.port()), trip.item(), skip, trip.source());
        if (next != null) {
            trip.retarget(next.chest().pos());
            trip.phase(HaulTrip.Phase.TO_TARGET);
            return true;
        }
        return back(ledger, level, trip);
    }

    /** Sends it back to the chest the items came from. False when that one is gone or has been tried. */
    private static boolean back(StorageLedger ledger, ServerLevel level, HaulTrip trip) {
        ChestTag from = ledger.tag(trip.source());
        // Never back to a machine: what it made does not go in again.
        if (!trip.tried().contains(trip.source()) && (from != null && from.role() != ChestRole.MACHINE
                || from == null && DigitalStore.at(level.getServer(), ledger, level, trip.port(), trip.source()) != null)) {
            trip.phase(HaulTrip.Phase.BACK);
            return true;
        }
        return false;
    }

    /**
     * Ends a haul now. Whatever the wright still carries is put away without flying: the target, any other
     * chest that wants it, the chest it came from, and last it waits at the port, in the ledger. Nothing is ever
     * put on the ground or given to chance, but for a port that is no longer there: what its wrights carried
     * falls where it stood, with what waited at it.
     */
    private static void end(MinecraftServer server, StorageLedger ledger, ServerLevel level, HaulTrip trip) {
        BlockPos home = trip.port().pos();
        WrightportBlockEntity port = level.getBlockEntity(home) instanceof WrightportBlockEntity found ? found : null;
        ServerPlayer owner = port == null || port.owner() == null ? null : server.getPlayerList().getPlayer(port.owner());
        if (!trip.cargo().isEmpty()) {
            Set<GlobalPos> skip = new HashSet<>(trip.tried());
            skip.add(trip.source());
            if (!skip.contains(trip.target())) {
                deliver(server, ledger, level, trip, trip.target(), true);
                skip.add(trip.target());
            }
            if (trip.route() != null && !trip.cargo().isEmpty() && trip.tried().add(trip.source())) {
                deliver(server, ledger, level, trip, trip.source(), false);
            }
            StorageNet net = PortStorage.hauls(server, ledger, trip.port());
            for (int tries = 0; tries < 16 && !trip.cargo().isEmpty(); tries++) {
                HaulPlanner.Target next = HaulPlanner.target(ledger, level, net, trip.item(), skip, trip.source());
                if (next == null) {
                    break;
                }
                deliver(server, ledger, level, trip, next.chest().pos(), true);
                skip.add(next.chest().pos());
            }
            if (!trip.cargo().isEmpty() && !trip.tried().contains(trip.source())) {
                deliver(server, ledger, level, trip, trip.source(), false);
            }
            for (ItemStack stack : trip.cargo()) {
                if (port == null) {
                    spill(level, home, stack);
                } else {
                    ledger.hold(trip.port(), stack);
                }
            }
            trip.cargo().clear();
        }
        ledger.removeTrip(trip.id());
        if (trip.entityId() != null && level.getEntity(trip.entityId()) instanceof DroneEntity drone && drone.isAlive()) {
            drone.setHaulTrip(null);
            drone.setCarried(ItemStack.EMPTY);
            if (port != null && owner != null && owner.level() == level && !HaulPlanner.onJob(server, port.owner(), trip.unit())) {
                // The same flight home and dock as after a job. A job waits for it before it sends the wright out.
                drone.flyHome(owner, 0, 1, home);
            } else {
                // Nobody to fly home to, or a job has the wright now and sends it out itself.

                drone.discard();
            }
        }
    }

    /** The port is gone, taken away by a player or by something else: what its wright carried falls where it stood. */
    private static void spill(ServerLevel level, BlockPos home, ItemStack stack) {
        while (!stack.isEmpty()) {
            ItemStack part = stack.split(stack.getMaxStackSize());
            Vec3 at = WrightHomes.lip(home);
            ItemEntity dropped = new ItemEntity(level, at.x, at.y, at.z, part);
            dropped.setDeltaMovement(Vec3.ZERO);
            level.addFreshEntity(dropped);
        }
    }
}
