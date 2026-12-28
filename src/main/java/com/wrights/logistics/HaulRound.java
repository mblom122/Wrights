package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.PortWake;
import com.wrights.crew.CrewChoice;
import com.wrights.drone.WrightLedger;

/**
 * One look at what there is to carry in a net. What has been found out about a chest or an item is kept for the rest of
 * the look, so that a net of hundreds of chests is gone through once and not once for each item. Never kept longer: it
 * is old as soon as a haul starts or a chest changes.
 */
final class HaulRound {
    /** A chest with what it held when it was last looked at. */
    private record Shelf(ChestTag chest, StorageIndex.Entry held) {
    }

    /** A chest that takes an item. {@code refusing}: it took nothing a short while ago. */
    private record Place(ChestTag chest, int rank, int room, boolean refusing) {
    }

    final StorageLedger ledger;
    final ServerLevel level;
    final StorageNet net;
    final Reservation.Book book;
    private final GlobalPos home;
    /** Kinds that wait at the port because no chest took them. */
    private final Set<Item> waiting = new LinkedHashSet<>();
    private boolean digitalAsked;
    @Nullable
    private DigitalStore.Spot digital;
    @Nullable
    private List<ChestTag> usable;
    private final Map<Item, List<Place>> places = new HashMap<>();
    /** Storage chests with an empty slot, those without one by what still fits on a stack in them, and request chests by what they ask for. */
    @Nullable
    private List<Shelf> open;
    private final Map<Item, List<Shelf>> stacks = new HashMap<>();
    private final Map<Item, List<Shelf>> asking = new HashMap<>();
    /** Chests a request can be filled from, by what lies in them. */
    @Nullable
    private Map<Item, List<ChestTag>> holding;
    private final Map<Item, Long> read = new HashMap<>();
    @Nullable
    private List<MachineFeed.Source> sources;
    /** Blocks whose Supply or Dump tags give something, by what they give, the highest priority first. */
    @Nullable
    private Map<Item, List<Giving>> giving;
    /** Storage chests in chunks where nothing runs that may be woken, the highest priority first. */
    @Nullable
    private List<ChestTag> asleep;
    @Nullable
    private Set<GlobalPos> reach;
    @Nullable
    private List<HaulRoute> routes;
    /** What {@link HaulRoutes} has found out about routes that go in a circle, by item. */
    final Map<Item, Map<HaulRoute, String>> circles = new HashMap<>();
    /** How many a route could take of one of its lines, by the route and the line. */
    final Map<List<Object>, Long> totals = new HashMap<>();
    @Nullable
    private Set<GlobalPos> storages;

    HaulRound(StorageLedger ledger, ServerLevel level, StorageNet net) {
        this(ledger, level, net, ledger.trips());
    }

    HaulRound(StorageLedger ledger, ServerLevel level, StorageNet net, Collection<HaulTrip> trips) {
        this.ledger = ledger;
        this.level = level;
        this.net = net;
        this.book = new Reservation.Book(trips);
        this.home = net.key().port();
        if (home != null) {
            ledger.held(home).forEach(stack -> waiting.add(stack.getItem()));
        }
    }

    Set<Item> waiting() {
        return waiting;
    }

    /** The digital storage of the net's port, or null. */
    @Nullable
    DigitalStore.Spot digital() {
        if (!digitalAsked) {
            digitalAsked = true;
            digital = DigitalStore.of(level.getServer(), ledger, level, home);
        }
        return digital;
    }

    /** The chests of the net a wright can fly to now. */
    List<ChestTag> usable() {
        if (usable == null) {
            usable = net.chests().stream().filter(chest -> HaulPlanner.usable(level, chest)).toList();
        }
        return usable;
    }

    /** The usable chests of a role, the highest priority first. */
    List<ChestTag> usable(ChestRole role) {
        List<ChestTag> found = new ArrayList<>();
        for (ChestTag chest : usable()) {
            if (chest.role() == role) {
                found.add(chest);
            }
        }
        found.sort(Comparator.comparingInt(ChestTag::priority).reversed());
        return found;
    }

    /** Whether the chest is one of the net's, wherever it stands and whether it can be reached or not. */
    boolean in(ChestTag chest) {
        if (reach == null) {
            reach = new HashSet<>();
            net.chests().forEach(each -> reach.add(each.pos()));
        }
        return reach.contains(chest.pos());
    }

    /**
     * The routes of the port's owner, in the order they are tried, each as {@link HaulRoute#legs} from one block to one, and of
     * those the ones whose ends are both in this net. Paused ones too.
     */
    List<HaulRoute> routes() {
        if (routes == null) {
            UUID owner = home == null ? null : WrightLedger.get(level.getServer()).owner(home.dimension(), home.pos());
            routes = ledger.routes().routes(owner).stream().flatMap(route -> route.legs().stream()).filter(route -> end(route.to(), owner) && (route.from() == null || end(route.from(), owner))).toList();
        }
        return routes;
    }

    private boolean end(GlobalPos pos, UUID owner) {
        ChestTag chest = ledger.tag(pos);
        return chest != null && chest.ownedBy(owner) && in(chest);
    }

    /** Every place that counts as Storage. */
    Set<GlobalPos> storages() {
        if (storages == null) {
            storages = new HashSet<>();
            for (ChestTag chest : net.chests()) {
                if (chest.role() == ChestRole.STORAGE) {
                    storages.add(chest.pos());
                }
            }
            if (digital() != null) {
                storages.add(digital().pos());
            }
        }
        return storages;
    }

    /** Who there is to send. */
    interface Crew {
        /** How much the first of them who may go carries, or 0 when nobody may. {@code route} is null for what goes on by itself. */
        int carry(CrewChoice who, @Nullable HaulRoute route);
    }

    RouteBook.Rule rule(HaulKind kind) {
        return ledger.routes().rule(level.getServer(), home, kind);
    }

    /** The next haul for a wright that carries {@code carry} items, whoever it is. Null when there is nothing to do. */
    @Nullable
    HaulPlanner.Move next(int carry) {
        return next((who, route) -> carry);
    }

    /** The next haul for one of the crew. Null when there is nothing to do that one of them may do. */
    @Nullable
    HaulPlanner.Move next(Crew crew) {
        int carry = crew.carry(CrewChoice.EVERYONE, null);
        // What waits at the port because no chest took it goes first of all, and while a kind waits there no
        // other haul of that kind starts: it cannot pile up.
        for (Item item : waiting) {
            int there = ledger.heldCount(home, item) - book.taken(home, item);
            HaulPlanner.Target target = there <= 0 || carry <= 0 ? null : target(item, Set.of(), null, home, false);
            if (target != null) {
                UUID owner = level.getBlockEntity(home.pos()) instanceof WrightportBlockEntity port ? port.owner() : null;
                return new HaulPlanner.Move(HeldCargo.tag(home, owner), target.chest(), item, Math.min(Math.min(there, target.room()), carry));
            }
        }
        if (!waiting.isEmpty() && HeldCargo.full(ledger, home)) {
            return null;
        }
        HaulPlanner.Move move = turn(HaulKind.REQUEST, crew, most -> request());
        // The player's own routes, from the top.
        move = move != null ? move : HaulRoutes.next(this, crew);
        move = move != null ? move : turn(HaulKind.DUMP, crew, most -> dump(crew, most));
        // Then the machines: what they have made is carried out before more is put in.
        return move != null ? move : turn(HaulKind.MACHINE, crew, most -> {
            HaulPlanner.Move made = MachineFeed.fetch(this, most);
            return made != null ? made : MachineFeed.feed(this);
        });
    }

    /** One kind of what goes on by itself, unless the player has paused it or nobody they let do it is free. */
    @Nullable
    private HaulPlanner.Move turn(HaulKind kind, Crew crew, java.util.function.IntFunction<HaulPlanner.Move> look) {
        RouteBook.Rule rule = rule(kind);
        int carry = rule.paused() ? 0 : crew.carry(rule.who(), null);
        HaulPlanner.Move move = carry <= 0 ? null : look.apply(carry);
        if (move == null) {
            return null;
        }
        // Set already when a Dump chest is emptied into a Request chest, which those who fill Request chests do.
        CrewChoice who = move.who().equals(CrewChoice.EVERYONE) ? rule.who() : move.who();
        return new HaulPlanner.Move(move.source(), move.target(), move.item(), Math.min(move.count(), who == rule.who() ? carry : crew.carry(who, null)), null, who);
    }

    /** A request that is short comes first, and may also be filled from storage and supply. */
    @Nullable
    private HaulPlanner.Move request() {
        for (ChestTag request : usable(ChestRole.REQUEST)) {
            if (HaulPlanner.refusing(level, request.pos())) {
                continue;
            }
            StorageIndex.Entry held = StorageIndex.of(request.pos());
            for (Map.Entry<ResourceLocation, Integer> line : request.filter().wanted().entrySet()) {
                Item item = BuiltInRegistries.ITEM.get(line.getKey());
                if (item == Items.AIR || waiting.contains(item)) {
                    continue;
                }
                long shortOf = Math.min(line.getValue() - held.count(item) - book.incoming(request.pos(), item), book.room(request.pos(), held, item));
                if (shortOf <= 0) {
                    continue;
                }
                HaulPlanner.Move move = bring(request, item, (int) Math.min(Integer.MAX_VALUE, shortOf));
                if (move != null) {
                    return move;
                }
            }
        }
        return null;
    }

    /**
     * A haul that brings up to {@code most} of the item to a chest or a block that asks for it: from a chest, then from
     * a block with a tag that gives it, then from the digital network. Null when none has it.
     */
    @Nullable
    HaulPlanner.Move bring(ChestTag request, Item item, int most) {
        ChestTag source = source(request, item);
        if (source != null) {
            return new HaulPlanner.Move(source, request, item, Math.min(most, there(source, item)));
        }
        for (Giving from : giving().getOrDefault(item, List.of())) {
            // To another block goes also what is to be emptied out of this one: the two may stand with no chest between.
            int there = from.block().pos().equals(request.pos()) ? 0 : Math.max(from.supplied(), request.sided() ? from.dumped() : 0) - book.taken(from.block().pos(), item);
            if (there > 0) {
                return new HaulPlanner.Move(from.block(), request, item, Math.min(most, there));
            }
        }
        // No chest has it: the digital network comes last.
        DigitalStore.Spot spot = digital();
        if (spot != null && !HaulPlanner.refusing(level, spot.pos())) {
            long there = spot.count(item) - book.taken(spot.pos(), item);
            // A network counts what lies in every chest it reads. That is no stock to fill a chest with:
            // not this chest's own, and not another's, which the haul would only empty.
            if (there > 0) {
                there -= read(item);
            }
            if (there > 0 && !DigitalSeen.resting(request.pos(), spot.pos(), level.getGameTime())) {
                return new HaulPlanner.Move(spot.tag(), request, item, (int) Math.min(most, there));
            }
        }
        return null;
    }

    /** What a block with tags for its sides gives of one item now: through its Supply tags, and through its Dump tags. */
    private record Giving(ChestTag block, int supplied, int dumped) {
    }

    /** The blocks are read once for a round, however many places ask. */
    private Map<Item, List<Giving>> giving() {
        if (giving == null) {
            giving = new HashMap<>();
            for (ChestTag block : usable(ChestRole.MACHINE)) {
                if (block.sided()) {
                    Map<Item, Integer> supplied = SideWork.gives(level, block, ChestRole.SUPPLY);
                    Map<Item, Integer> dumped = SideWork.gives(level, block, ChestRole.DUMP);
                    Set<Item> kinds = new java.util.LinkedHashSet<>(supplied.keySet());
                    kinds.addAll(dumped.keySet());
                    kinds.forEach(kind -> giving.computeIfAbsent(kind, one -> new ArrayList<>()).add(new Giving(block, supplied.getOrDefault(kind, 0), dumped.getOrDefault(kind, 0))));
                }
            }
        }
        return giving;
    }

    /** Whether there is any of the item to bring, wherever it lies. Asked first, for it costs nothing. */
    boolean anywhere(Item item) {
        return holding().containsKey(item) || giving().containsKey(item) || digital() != null && digital().count(item) > 0;
    }

    @Nullable
    private HaulPlanner.Move dump(Crew crew, int carry) {
        for (ChestTag dump : usable(ChestRole.DUMP)) {
            for (Item item : StorageIndex.of(dump.pos()).counts().keySet()) {
                int there = there(dump, item);
                // The wright that is on its way takes all it can, so another flies only for a load of its own.
                if (waiting.contains(item) || !MachineFeed.another(item, book.taken(dump.pos(), item), there, carry)) {
                    continue;
                }
                HaulPlanner.Target target = target(item, Set.of(dump.pos()), dump.pos(), dump.pos(), false);
                if (target != null) {
                    CrewChoice who = target.chest().role() == ChestRole.REQUEST ? rule(HaulKind.REQUEST).who() : CrewChoice.EVERYONE;
                    if (crew.carry(who, null) > 0) {
                        return new HaulPlanner.Move(dump, target.chest(), item, Math.min(there, target.room()), null, who);
                    }
                }
            }
        }
        return null;
    }

    /** What lies in the net's dump chests and no chest takes, by kind. */
    Map<Item, Integer> stuck(List<ChestTag> dumps) {
        Map<Item, Integer> stuck = new LinkedHashMap<>();
        for (ChestTag dump : dumps) {
            if (dump.role() != ChestRole.DUMP || !HaulPlanner.usable(level, dump)) {
                continue;
            }
            for (Item item : StorageIndex.of(dump.pos()).counts().keySet()) {
                int there = there(dump, item);
                if (there > 0 && target(item, Set.of(dump.pos()), dump.pos(), dump.pos(), false) == null && !stored(dump.pos(), item)
                        && !MachineFeed.wanted(this, item)) {
                    stuck.merge(item, there, Integer::sum);
                }
            }
        }
        return stuck;
    }

    /** How many of the item lie in the chest that no wright is on its way for. Of a Dump or Supply chest only what it gives, and is to be fetched now. */
    int there(ChestTag chest, Item item) {
        return ripe(chest, item) - book.taken(chest.pos(), item);
    }

    /** How many of the item the chest gives now, those that wrights are on their way for too. */
    int ripe(ChestTag chest, Item item) {
        Map<Item, Integer> counts = StorageIndex.of(chest.pos()).counts();
        int lies = SideWork.lies(chest, counts, item);
        if (lies <= 0 || chest.role() != ChestRole.DUMP || chest.out() == null) {
            return lies;
        }
        MachineFeed.only(chest.pos(), MachineFeed.OWN, counts.keySet());
        return MachineFeed.due(chest.pos(), MachineFeed.OWN, item, lies, chest.out().waits(new ItemStack(item)), level.getGameTime()) ? lies : 0;
    }

    /** Where a request's item is fetched from: a dump first, then storage, then supply. Then by priority, and the nearest. */
    @Nullable
    ChestTag source(ChestTag request, Item item) {
        return holding().getOrDefault(item, List.of()).stream().filter(chest -> !chest.pos().equals(request.pos()) && there(chest, item) > 0)
                .min(HaulRules.<ChestTag>order(chest -> HaulRules.sourceRank(chest.role(), true), ChestTag::priority)
                        .thenComparingDouble(chest -> chest.pos().pos().distSqr(request.pos().pos())))
                .orElse(null);
    }

    /** The dump, storage and supply chests, by what lies in them. */
    Map<Item, List<ChestTag>> holding() {
        if (holding == null) {
            holding = new HashMap<>();
            for (ChestTag chest : usable()) {
                if (HaulRules.sourceRank(chest.role(), true) != HaulRules.NOT_USED) {
                    StorageIndex.of(chest.pos()).counts().keySet().stream().filter(kind -> chest.out() == null || ripe(chest, kind) > 0)
                            .forEach(kind -> holding.computeIfAbsent(kind, one -> new ArrayList<>()).add(chest));
                }
            }
        }
        return holding;
    }

    /** True when the digital network of this net takes the item and already holds what lies in this chest. */
    boolean stored(GlobalPos chest, Item item) {
        ChestTag tag = ledger.tag(chest);
        return digital() != null && tag != null && digital().member().filter().matches(new ItemStack(item)) && DigitalSeen.sees(digital(), tag);
    }

    /**
     * How many of the item lie in tagged chests that this network reads, whoever tagged them and whatever net they
     * are in: the network counts them as its own, and they are not there to be hauled out of it. As last looked at.
     */
    long read(Item item) {
        return read.computeIfAbsent(item, kind -> {
            long total = 0L;
            for (ChestTag chest : ledger.all()) {
                int held = chest.pos().dimension().equals(level.dimension()) ? StorageIndex.of(chest.pos()).count(kind) : 0;
                if (held > 0 && DigitalSeen.sees(digital(), chest)) {
                    total += held;
                }
            }
            return total;
        });
    }

    /** What the net's chests hold for its machines. */
    List<MachineFeed.Source> sources() {
        if (sources == null) {
            sources = MachineFeed.sources(this);
        }
        return sources;
    }

    /** Sorts the chests by what they have room for, so that a full one costs nothing when an item looks for a place. */
    private List<Shelf> open() {
        if (open == null) {
            open = new ArrayList<>();
            boolean fill = !rule(HaulKind.REQUEST).paused();
            for (ChestTag chest : usable()) {
                Shelf shelf = new Shelf(chest, StorageIndex.of(chest.pos()));
                if (chest.role() == ChestRole.REQUEST && !fill) {
                    continue;
                }
                if (chest.role() == ChestRole.REQUEST) {
                    chest.filter().wanted().keySet().forEach(id -> asking.computeIfAbsent(BuiltInRegistries.ITEM.get(id), kind -> new ArrayList<>()).add(shelf));
                } else if (chest.role() == ChestRole.STORAGE && shelf.held().emptySlots() > 0) {
                    open.add(shelf);
                } else if (chest.role() == ChestRole.STORAGE) {
                    shelf.held().roomInStacks().keySet().forEach(kind -> stacks.computeIfAbsent(kind, one -> new ArrayList<>()).add(shelf));
                }
            }
        }
        return open;
    }

    /** Every usable chest that takes the item and has room, in no order. */
    private List<Place> places(Item item) {
        List<Place> found = places.get(item);
        if (found == null) {
            found = new ArrayList<>();
            places.put(item, found);
            ItemStack sample = new ItemStack(item);
            for (Shelf shelf : open()) {
                place(shelf, item, shelf.chest().filter().match(sample), found);
            }
            for (Shelf shelf : stacks.getOrDefault(item, List.of())) {
                place(shelf, item, shelf.chest().filter().match(sample), found);
            }
            for (Shelf shelf : asking.getOrDefault(item, List.of())) {
                place(shelf, item, ChestFilter.Match.EXACT, found);
            }
        }
        return found;
    }

    private void place(Shelf shelf, Item item, ChestFilter.Match match, List<Place> found) {
        ChestTag chest = shelf.chest();
        boolean request = chest.role() == ChestRole.REQUEST;
        int held = shelf.held().count(item);
        int shortOf = request ? chest.filter().wanted(BuiltInRegistries.ITEM.getKey(item)) - held - book.incoming(chest.pos(), item) : 0;
        int rank = HaulRules.targetRank(chest.role(), match, held > 0, shortOf);
        long room = rank == HaulRules.NOT_USED ? 0L : book.room(chest.pos(), shelf.held(), item);
        room = request ? Math.min(room, shortOf) : room;
        if (room > 0) {
            found.add(new Place(chest, rank, (int) Math.min(Integer.MAX_VALUE, room), HaulPlanner.refusing(level, chest.pos())));
        }
    }

    /**
     * The best chest in the net to deliver this item to, with room left after what is already on its way.
     *
     * @param skip       chests that must not be chosen: where the items come from, and where delivery was tried
     * @param from       the tagged chest the items lie in or came from, or null. A digital network that sees that chest
     *                   holds them already and is never chosen: carrying them there moves nothing
     * @param near       where the wright picks them up: between chests that are otherwise equal the nearest is chosen
     * @param refusedToo true to count the chests that took nothing a short while ago as well, to tell of them
     */
    @Nullable
    HaulPlanner.Target target(Item item, Set<GlobalPos> skip, @Nullable GlobalPos from, @Nullable GlobalPos near, boolean refusedToo) {
        Comparator<Place> order = HaulRules.targetOrder(Place::rank, place -> place.chest().priority(),
                place -> near == null ? 0.0D : place.chest().pos().pos().distSqr(near.pos()));
        Place best = null;
        for (Place place : places(item)) {
            if (!skip.contains(place.chest().pos()) && (refusedToo || !place.refusing()) && (best == null || order.compare(place, best) < 0)) {
                best = place;
            }
        }
        Place network = network(item, skip, from, refusedToo);
        // The digital network counts as the farthest, so a chest that is otherwise equal comes before it.
        if (network != null && (best == null || HaulRules.<Place>targetOrder(Place::rank, place -> place.chest().priority(), place -> 0.0D).compare(network, best) < 0)) {
            best = network;
        }
        Place far = best != null && best.rank() == HaulRules.TARGET_REQUEST ? null : asleep(item, skip, best, refusedToo);
        best = far == null ? best : far;
        return best == null ? null : new HaulPlanner.Target(best.chest(), best.room());
    }

    /** A storage chest in a chunk where nothing runs, when it comes before the best of the others. The nearest to the port of those with the highest priority. */
    @Nullable
    private Place asleep(Item item, Set<GlobalPos> skip, @Nullable Place best, boolean refusedToo) {
        if (asleep == null) {
            java.util.UUID owner = home == null || !level.isLoaded(home.pos()) || !(level.getBlockEntity(home.pos()) instanceof WrightportBlockEntity port) ? null : port.owner();
            asleep = !PortWake.may(level.getServer(), owner) ? List.of() : net.chests().stream().filter(chest -> NetStock.wakes(chest) && chest.pos().dimension().equals(level.dimension())
                    && !level.isPositionEntityTicking(chest.pos().pos()) && PortWake.may(level, owner, chest.pos().pos()))
                    .sorted(Comparator.comparingInt(ChestTag::priority).reversed().thenComparingDouble(chest -> chest.pos().pos().distSqr(home.pos()))).toList();
        }
        for (ChestTag chest : asleep) {
            if (best != null && chest.priority() <= best.chest().priority()) {
                return null;
            }
            StorageIndex.Entry held = StorageIndex.of(chest.pos());
            ChestFilter.Match match = chest.filter().match(new ItemStack(item));
            boolean refusing = HaulPlanner.refusing(level, chest.pos());
            // What a chest holds that nobody has looked at is not known, so only a little is sent.
            long room = held.slots() == 0 ? item.getDefaultMaxStackSize() - book.incoming(chest.pos(), item) : book.room(chest.pos(), held, item);
            if (match.taken() && room > 0 && !skip.contains(chest.pos()) && (refusedToo || !refusing)) {
                return new Place(chest, HaulRules.targetRank(ChestRole.STORAGE, match, held.count(item) > 0, 0), (int) Math.min(Integer.MAX_VALUE, room), refusing);
            }
        }
        return null;
    }

    @Nullable
    private Place network(Item item, Set<GlobalPos> skip, @Nullable GlobalPos from, boolean refusedToo) {
        DigitalStore.Spot spot = digital();
        if (spot == null || skip.contains(spot.pos()) || !refusedToo && HaulPlanner.refusing(level, spot.pos())) {
            return null;
        }
        ChestFilter filter = spot.member().filter();
        int rank = HaulRules.targetRank(ChestRole.STORAGE, filter.mode(), filter.matches(new ItemStack(item)), false, 0);
        long room = rank == HaulRules.NOT_USED ? 0L : spot.room(item) - book.incoming(spot.pos(), item);
        ChestTag came = from == null ? null : ledger.tag(from);
        return room <= 0 || came != null && DigitalSeen.sees(spot, came) ? null : new Place(spot.tag(), rank, (int) Math.min(Integer.MAX_VALUE, room), false);
    }
}
