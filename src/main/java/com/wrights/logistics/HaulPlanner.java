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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.ManageLock;
import com.wrights.drone.Swarm;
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
 * The owner's digital storage network, when they switched it on, counts as one more storage chest that takes
 * what its filter lets in, and a request is filled from it after every chest.
 */
public final class HaulPlanner {
    /** One haul worth doing. */
    public record Move(ChestTag source, ChestTag target, Item item, int count) {
    }

    /** A chest that would take an item, and about how many. */
    public record Target(ChestTag chest, int room) {
    }

    /** A net with nothing to do is not asked again for this long. */
    private static final int REST_TICKS = 20;
    private static final Map<NetKey, Long> RESTING = new HashMap<>();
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

    /** Lets a net that rests be asked again at once, for when something about it changed. */
    static void wake(NetKey key) {
        RESTING.remove(key);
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
        List<NetKey> nets = HaulDispatch.get().ports(ledger);
        if (nets.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        int budget = WrightsConfig.haulTripsPerTick();
        for (int i = 0; i < nets.size() && budget > 0; i++) {
            NetKey key = nets.get(Math.floorMod(cursor + i, nets.size()));
            Long rest = RESTING.get(key);
            if (rest != null && rest > now) {
                continue;
            }
            if (plan(server, ledger, key)) {
                budget--;
            } else {
                RESTING.put(key, now + REST_TICKS);
            }
        }
        cursor++;
    }

    /** Sends one idle wright of this port on a haul, when there is one to do. */
    static boolean plan(MinecraftServer server, StorageLedger ledger, NetKey key) {
        ServerLevel level = server.getLevel(key.port().dimension());
        BlockPos home = key.port().pos();
        if (level == null || !level.isLoaded(home) || !level.isPositionEntityTicking(home)
                || !(level.getBlockEntity(home) instanceof WrightportBlockEntity port)) {
            return false;
        }
        // A job that waits for wrights does not hold hauling back: it may wait for ever, for supplies or for a
        // player who is away. The job takes the wright it wants, and that ends the wright's haul at once.
        HaulDispatch dispatch = HaulDispatch.get();
        Set<GlobalPos> asked = new java.util.HashSet<>();
        for (Swarm.Unit wright : dispatch.carriers(server, ledger, level, port)) {
            // The haul belongs to the port that pays: the wright lives there, and its chests are the ones it carries
            // between. One question for each such port, so a port with nothing to do costs one look at its net.
            WrightportBlockEntity payer = dispatch.payer(level, port, wright);
            GlobalPos from = GlobalPos.of(level.dimension(), payer.getBlockPos());
            if (!asked.add(from)) {
                continue;
            }
            Move move = next(server, ledger, level, HaulDispatch.netOf(ledger, from), WrightsConfig.haulCarry(wright.fabricator()));
            if (move != null && payer.energyStorage().canPay(WrightsConfig.haulEnergy(move.count()))) {
                ledger.addTrip(new HaulTrip(UUID.randomUUID(), from, wright.id(), move.source().pos(), move.target().pos(),
                        move.item(), move.count(), level.getGameTime()));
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
                || port.owner() != null && !com.wrights.crew.CrewBook.get(server).choice(port.owner(), com.wrights.crew.JobType.HAUL).allows(wright.id())) {
            return null;
        }
        // The port is the one that paid for the last haul: a wright works for the port it lives in.
        Move move = next(server, ledger, level, HaulDispatch.netOf(ledger, GlobalPos.of(level.dimension(), port.getBlockPos())),
                WrightsConfig.haulCarry(wright.fabricator()));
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

    /** Every idle wright of the port that may carry, in the order they are sent: see {@link #idleWright}. */
    public static List<Swarm.Unit> idleWrights(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port) {
        if (!com.wrights.drone.WrightHomes.canLaunch(level, port.getBlockPos())) {
            return List.of();
        }
        ServerPlayer owner = port.owner() == null ? null : server.getPlayerList().getPlayer(port.owner());
        com.wrights.crew.CrewChoice choice = port.owner() == null ? com.wrights.crew.CrewChoice.EVERYONE
                : com.wrights.crew.CrewBook.get(server).choice(port.owner(), com.wrights.crew.JobType.HAUL);
        List<Swarm.Unit> idle = new ArrayList<>();
        for (Swarm.Unit unit : port.swarm().units()) {
            if (!unit.parts().complete() || Reservation.flying(ledger.trips(), unit.id()) || WrightFlights.isReturning(unit.id()) || SurveyFleet.out(server, unit.id())
                    || onJob(server, port.owner(), unit.id()) || owner != null && ManageLock.blocks(owner, unit.id()) || !choice.allows(unit.id())) {
                continue;
            }
            idle.add(unit);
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
        Collection<HaulTrip> trips = ledger.trips();
        GlobalPos home = net.key().port();
        // What waits at the port because no chest took it goes first of all, and while a kind waits there no
        // other haul of that kind starts: it cannot pile up.
        Set<Item> waiting = new java.util.LinkedHashSet<>();
        for (ItemStack stack : ledger.held(home)) {
            waiting.add(stack.getItem());
        }
        for (Item item : waiting) {
            int there = ledger.heldCount(home, item) - Reservation.taken(trips, home, item);
            Target target = there <= 0 ? null : target(ledger, level, net, item, Set.of(), null);
            if (target != null) {
                UUID owner = level.getBlockEntity(home.pos()) instanceof WrightportBlockEntity port ? port.owner() : null;
                return new Move(HeldCargo.tag(home, owner), target.chest(), item, Math.min(Math.min(there, target.room()), carry));
            }
        }
        if (HeldCargo.full(ledger, home)) {
            return null;
        }
        DigitalStore.Spot digital = DigitalStore.of(server, ledger, level, net.key().port());
        // A request that is short comes first, and may also be filled from storage and supply.
        for (ChestTag request : ordered(net.withRole(ChestRole.REQUEST))) {
            if (!usable(level, request) || refusing(level, request.pos())) {
                continue;
            }
            StorageIndex.Entry held = StorageIndex.of(request.pos());
            for (Map.Entry<ResourceLocation, Integer> line : request.filter().wanted().entrySet()) {
                Item item = BuiltInRegistries.ITEM.get(line.getKey());
                if (item == Items.AIR || waiting.contains(item)) {
                    continue;
                }
                long shortOf = Math.min(line.getValue() - held.count(item) - Reservation.incoming(trips, request.pos(), item), held.room(item));
                if (shortOf <= 0) {
                    continue;
                }
                ChestTag source = source(level, net, trips, request, item);
                if (source != null) {
                    int there = StorageIndex.of(source.pos()).count(item) - Reservation.taken(trips, source.pos(), item);
                    return new Move(source, request, item, (int) Math.min(Math.min(shortOf, there), carry));
                }
                // No chest has it: the digital network comes last.
                if (digital != null && !refusing(level, digital.pos())) {
                    long there = digital.count(item) - Reservation.taken(trips, digital.pos(), item);
                    // A network counts what lies in every chest it reads. That is no stock to fill a chest with:
                    // not this chest's own, and not another's, which the haul would only empty.
                    if (there > 0) {
                        there -= read(ledger, level, digital, item);
                    }
                    if (there > 0 && !DigitalSeen.resting(request.pos(), digital.pos(), level.getGameTime())) {
                        return new Move(digital.tag(), request, item, (int) Math.min(Math.min(shortOf, there), carry));
                    }
                }
            }
        }
        for (ChestTag dump : ordered(net.withRole(ChestRole.DUMP))) {
            if (!usable(level, dump)) {
                continue;
            }
            for (Map.Entry<Item, Integer> held : StorageIndex.of(dump.pos()).counts().entrySet()) {
                Item item = held.getKey();
                int there = held.getValue() - Reservation.taken(trips, dump.pos(), item);
                if (there <= 0 || waiting.contains(item)) {
                    continue;
                }
                Target target = target(ledger, level, net, item, Set.of(dump.pos()), dump.pos());
                if (target != null) {
                    return new Move(dump, target.chest(), item, Math.min(Math.min(there, target.room()), carry));
                }
            }
        }
        // Then the machines: what they have made is carried out before more is put in.
        Move machine = MachineFeed.fetch(ledger, level, net, carry, waiting);
        machine = machine != null ? machine : MachineFeed.feed(ledger, level, net, waiting);
        return machine == null ? null : new Move(machine.source(), machine.target(), machine.item(), Math.min(machine.count(), carry));
    }

    /**
     * What lies in the net's dump chests and no chest takes, by kind: the items the planner passes over. They
     * stay where they are until a chest is told to take them or one gets room.
     */
    public static Map<Item, Integer> stuck(StorageLedger ledger, ServerLevel level, StorageNet net) {
        Collection<HaulTrip> trips = ledger.trips();
        Map<Item, Integer> waiting = new java.util.LinkedHashMap<>();
        for (ChestTag dump : net.withRole(ChestRole.DUMP)) {
            if (!usable(level, dump)) {
                continue;
            }
            for (Map.Entry<Item, Integer> held : StorageIndex.of(dump.pos()).counts().entrySet()) {
                int there = held.getValue() - Reservation.taken(trips, dump.pos(), held.getKey());
                if (there > 0 && target(ledger, level, net, held.getKey(), Set.of(dump.pos()), dump.pos()) == null && !stored(ledger, level, net, dump.pos(), held.getKey())
                        && !MachineFeed.wanted(ledger, level, net, held.getKey())) {
                    waiting.merge(held.getKey(), there, Integer::sum);
                }
            }
        }
        return waiting;
    }

    /** Where a request's item is fetched from: a dump first, then storage, then supply. */
    @Nullable
    static ChestTag source(ServerLevel level, StorageNet net, Collection<HaulTrip> trips, ChestTag request, Item item) {
        List<ChestTag> found = new ArrayList<>();
        for (ChestTag chest : net.chests()) {
            if (chest.pos().equals(request.pos()) || HaulRules.sourceRank(chest.role(), true) == HaulRules.NOT_USED || !usable(level, chest)) {
                continue;
            }
            if (StorageIndex.of(chest.pos()).count(item) - Reservation.taken(trips, chest.pos(), item) > 0) {
                found.add(chest);
            }
        }
        found.sort(HaulRules.order(chest -> HaulRules.sourceRank(chest.role(), true), ChestTag::priority));
        return found.isEmpty() ? null : found.getFirst();
    }

    /**
     * The best chest in the net to deliver this item to, with room left after what is already on its way.
     *
     * @param skip chests that must not be chosen: where the items come from, and where delivery was tried
     */
    @Nullable
    public static Target target(StorageLedger ledger, ServerLevel level, StorageNet net, Item item, Set<GlobalPos> skip) {
        return target(ledger, level, net, item, skip, null);
    }

    /** True when the digital network of this net takes the item and already holds what lies in this chest. */
    static boolean stored(StorageLedger ledger, ServerLevel level, StorageNet net, GlobalPos chest, Item item) {
        DigitalStore.Spot digital = DigitalStore.of(level.getServer(), ledger, level, net.key().port());
        ChestTag tag = ledger.tag(chest);
        return digital != null && tag != null && digital.member().filter().matches(new ItemStack(item)) && DigitalSeen.sees(digital, tag);
    }

    /**
     * How many of the item lie in tagged chests that this network reads, whoever tagged them and whatever net they
     * are in: the network counts them as its own, and they are not there to be hauled out of it. As last looked at.
     */
    static long read(StorageLedger ledger, ServerLevel level, DigitalStore.Spot digital, Item item) {
        long total = 0L;
        for (ChestTag chest : ledger.all()) {
            if (!chest.pos().dimension().equals(level.dimension())) {
                continue;
            }
            int held = StorageIndex.of(chest.pos()).count(item);
            if (held > 0 && DigitalSeen.sees(digital, chest)) {
                total += held;
            }
        }
        return total;
    }

    /**
     * @param from the tagged chest the items lie in or came from, or null. A digital network that sees that chest
     *             holds them already and is never chosen: carrying them there moves nothing
     */
    @Nullable
    public static Target target(StorageLedger ledger, ServerLevel level, StorageNet net, Item item, Set<GlobalPos> skip, @Nullable GlobalPos from) {
        return target(ledger, level, net, item, skip, from, false);
    }

    /** @param refusedToo true to count the chests that took nothing a short while ago as well, to tell of them */
    @Nullable
    static Target target(StorageLedger ledger, ServerLevel level, StorageNet net, Item item, Set<GlobalPos> skip, @Nullable GlobalPos from, boolean refusedToo) {
        record Ranked(ChestTag chest, int rank, int room) {
            /** The digital network counts as the farthest, so a chest that is otherwise equal comes before it. */
            double distance(@Nullable GlobalPos from, @Nullable DigitalStore.Spot digital) {
                return digital != null && chest.pos().equals(digital.pos()) ? Double.MAX_VALUE : from == null ? 0.0D : chest.pos().pos().distSqr(from.pos());
            }
        }
        ItemStack sample = new ItemStack(item);
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        List<Ranked> found = new ArrayList<>();
        for (ChestTag chest : net.chests()) {
            if (skip.contains(chest.pos()) || !usable(level, chest) || !refusedToo && refusing(level, chest.pos())) {
                continue;
            }
            StorageIndex.Entry held = StorageIndex.of(chest.pos());
            int incoming = Reservation.incoming(ledger.trips(), chest.pos(), item);
            int shortOf = chest.filter().wanted(id) - held.count(item) - incoming;
            ChestFilter.Match match = chest.role() != ChestRole.REQUEST ? chest.filter().match(sample)
                    : chest.filter().wanted(id) > 0 ? ChestFilter.Match.EXACT : ChestFilter.Match.NONE;
            int rank = HaulRules.targetRank(chest.role(), match, held.count(item) > 0, shortOf);
            if (rank == HaulRules.NOT_USED) {
                continue;
            }
            long room = held.room(item) - incoming;
            if (chest.role() == ChestRole.REQUEST) {
                room = Math.min(room + incoming, shortOf);
            }
            if (room > 0) {
                found.add(new Ranked(chest, rank, (int) Math.min(Integer.MAX_VALUE, room)));
            }
        }
        // The digital network stands last, so a chest that is otherwise equal comes before it.
        DigitalStore.Spot digital = DigitalStore.of(level.getServer(), ledger, level, net.key().port());
        if (digital != null && !skip.contains(digital.pos()) && (refusedToo || !refusing(level, digital.pos()))) {
            ChestFilter filter = digital.member().filter();
            int rank = HaulRules.targetRank(ChestRole.STORAGE, filter.mode(), filter.matches(sample), false, 0);
            long room = rank == HaulRules.NOT_USED ? 0L : digital.room(item) - Reservation.incoming(ledger.trips(), digital.pos(), item);
            ChestTag came = from == null ? null : ledger.tag(from);
            if (room > 0 && (came == null || !DigitalSeen.sees(digital, came))) {
                found.add(new Ranked(digital.tag(), rank, (int) Math.min(Integer.MAX_VALUE, room)));
            }
        }
        found.sort(HaulRules.targetOrder(Ranked::rank, ranked -> ranked.chest().priority(), ranked -> ranked.distance(from, digital)));
        return found.isEmpty() ? null : new Target(found.getFirst().chest(), found.getFirst().room());
    }

    /** A chest a wright can fly to now: looked at, open, and in a chunk where things move. */
    static boolean usable(ServerLevel level, ChestTag chest) {
        BlockPos pos = chest.pos().pos();
        return chest.pos().dimension().equals(level.dimension()) && StorageIndex.of(chest.pos()).reachable()
                && ChestSpots.loaded(level, pos) && level.isPositionEntityTicking(pos);
    }

    private static List<ChestTag> ordered(List<ChestTag> chests) {
        chests.sort(java.util.Comparator.comparingInt(ChestTag::priority).reversed());
        return chests;
    }
}
