package com.wrights.logistics;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;

/**
 * Finds out what there is to carry for the player's own routes, and when there is nothing, why.
 * <p>
 * A route is one more demand beside those of the chests' roles, and never stronger than they are: a chest takes only
 * what its own rules let in, a Request chest keeps the number it asks for and is filled to it and not past it, and a
 * machine gives only what it has made. Routes are tried from the top. One that would carry an item in a circle with
 * those above it, or with the emptying of Dump chests, does not carry that item.
 */
public final class HaulRoutes {
    /** How a route is doing. In the order the player is told of them, when different items are kept by different things. */
    public enum State {
        PAUSED(Tone.QUIET),
        RUNNING(Tone.GOOD),
        /** There is something to carry, and its turn comes. */
        READY(Tone.QUIET),
        FROM_GONE(Tone.PROBLEM),
        TO_GONE(Tone.PROBLEM),
        /** The ends are not in the storage of one and the same port. */
        APART(Tone.PROBLEM),
        /** No port that uses its network's storage reaches an end. */
        NOT_USED(Tone.PROBLEM),
        FROM_AWAY(Tone.PROBLEM),
        TO_AWAY(Tone.PROBLEM),
        FROM_BLOCKED(Tone.PROBLEM),
        TO_BLOCKED(Tone.PROBLEM),
        /** The chest took nothing a short while ago. Tells in how many minutes it is tried again. */
        RESTS(Tone.PROBLEM),
        /** Names the item, and the route above it. */
        CIRCLE(Tone.PROBLEM),
        /** The same, with the emptying of Dump chests. */
        CIRCLE_DUMP(Tone.PROBLEM),
        FULL(Tone.PROBLEM),
        REFUSES(Tone.PROBLEM),
        /** Every side the route may use has been asked, and none of them takes the item. */
        NO_SIDE(Tone.PROBLEM),
        /** Some of the item waits at the port because no chest took it. */
        WAITS(Tone.PROBLEM),
        NOTHING(Tone.PROBLEM),
        NOT_HALF(Tone.QUIET),
        LEFT(Tone.QUIET),
        ENOUGH(Tone.QUIET),
        NO_WRIGHTS(Tone.PROBLEM),
        NOT_ALLOWED(Tone.PROBLEM),
        OTHER_WORK(Tone.PROBLEM),
        NO_POWER(Tone.PROBLEM),
        PORT_BLOCKED(Tone.PROBLEM),
        BUSY(Tone.QUIET);

        private final Tone tone;

        State(Tone tone) {
            this.tone = tone;
        }

        public Tone tone() {
            return tone;
        }

        public String key() {
            return "menu.wrights.route_state_" + name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Tone {
        QUIET, GOOD, PROBLEM;

        public static Tone at(int index) {
            return index >= 0 && index < values().length ? values()[index] : QUIET;
        }
    }

    /**
     * What there is to do for a route.
     *
     * @param move   the next haul, or null
     * @param item   the item the state is about, or null
     * @param other  the route it would go in a circle with
     * @param number wrights, items or minutes
     */
    public record Look(@Nullable HaulPlanner.Move move, State state, @Nullable Item item, String other, int number) {
        static Look of(State state) {
            return new Look(null, state, null, "", 0);
        }

        static Look of(State state, @Nullable Item item) {
            return new Look(null, state, item, "", 0);
        }

        static Look of(State state, int number) {
            return new Look(null, state, null, "", number);
        }

        /** The one of the two to tell of. */
        Look or(@Nullable Look other) {
            return other == null || state.ordinal() <= other.state.ordinal() ? this : other;
        }
    }

    private HaulRoutes() {
    }

    /** Whether that wright may carry for the route. One that is set to stay in its port does so only when an end of it belongs there. */
    static boolean lets(MinecraftServer server, StorageLedger ledger, HaulRoute route, WrightportBlockEntity port, UUID wright) {
        if (port.owner() == null || port.getLevel() == null || !CrewBook.get(server).stays(port.owner(), wright)) {
            return true;
        }
        GlobalPos at = GlobalPos.of(port.getLevel().dimension(), port.getBlockPos());
        return java.util.stream.Stream.concat(route.targets().stream(), route.sources().stream()).anyMatch(end -> belongs(ledger, end.pos(), at));
    }

    private static boolean belongs(StorageLedger ledger, GlobalPos chest, GlobalPos port) {
        ChestTag tag = ledger.tag(chest);
        return tag != null && (port.equals(tag.port()) || ledger.binding(port) != null && tag.standsAt(ledger.binding(port)));
    }

    /** How many wrights are on their way for the route: to fetch, or with something to bring. */
    public static int running(StorageLedger ledger, UUID route) {
        int running = 0;
        for (HaulTrip trip : ledger.trips()) {
            running += route.equals(trip.route()) && (trip.phase() == HaulTrip.Phase.TO_SOURCE || !trip.cargo().isEmpty()) ? 1 : 0;
        }
        return running;
    }

    /** The next haul for the player's own routes, the first of them that has something to carry and somebody to do it. */
    @Nullable
    static HaulPlanner.Move next(HaulRound round, HaulRound.Crew crew) {
        // Each of them from one block to one: a route with several ends is asked for each pair.
        for (HaulRoute route : round.routes()) {
            if (route.paused() || route.most() > 0 && running(round.ledger, route.id()) >= route.most()) {
                continue;
            }
            int carry = crew.carry(route.who(), route);
            HaulPlanner.Move move = carry <= 0 ? null : look(round, route, carry).move();
            if (move != null) {
                return move;
            }
        }
        return null;
    }

    /**
     * The sides an item goes in straight through, whatever the block's own tags say, or 0 when they see to it. Sides the
     * player chose are used as they are. With all sides a tag that takes the item keeps its number and its place, and for
     * what none of them takes each side is tried. A route that carries everything does not go past what the tags are told.
     *
     * @param leg from one block to one
     */
    static int into(net.minecraft.server.level.ServerLevel level, HaulRoute leg, ChestTag to, Item item) {
        HaulRoute.End end = leg.targets().getFirst();
        if (!end.chosen() && to.role() != ChestRole.MACHINE || !MachineAccess.sided(level, end.pos().pos())) {
            return 0;
        }
        if (end.chosen()) {
            return end.sides();
        }
        ItemStack stack = new ItemStack(item);
        boolean told = false;
        for (SideTag part : to.tags()) {
            if (part.role() == ChestRole.MACHINE ? MachineFeed.names(level, to.view(part), MachineAccess.at(level, to.pos().pos(), part.sides()), stack)
                    : part.role() == ChestRole.REQUEST && SideWork.asks(level, to, part, stack)) {
                return 0;
            }
            told |= part.brings() && !part.filter().blank();
        }
        return told && leg.everything() ? 0 : SideTag.ALL;
    }

    /**
     * The sides things come out of straight, whatever the block's own tags say, or 0 when they see to it. With all sides they
     * do so when one of them is for taking out; else what the block gives through any side is taken.
     */
    static int outOf(net.minecraft.server.level.ServerLevel level, HaulRoute leg, ChestTag from) {
        HaulRoute.End end = leg.sources().isEmpty() ? null : leg.sources().getFirst();
        if (end == null || !end.chosen() && from.role() != ChestRole.MACHINE || !MachineAccess.sided(level, end.pos().pos())) {
            return 0;
        }
        return end.chosen() ? end.sides() : from.tags().stream().anyMatch(part -> part.role() == ChestRole.MACHINE ? part.on(net.minecraft.core.Direction.DOWN) : !part.brings()) ? 0 : SideTag.ALL;
    }

    /** What the route may take out of the block it comes from now, by kind, for a block that is read by its sides; else null. */
    @Nullable
    private static Map<Item, Integer> gives(HaulRound round, HaulRoute route, ChestTag from) {
        int sides = outOf(round.level, route, from);
        return sides != 0 ? SideWork.through(round.level, from, sides).given()
                : from.role() == ChestRole.MACHINE ? made(round, from) : null;
    }

    /** What there is to do for the route in that net, for a wright that carries so many. The route must be one of the round's, from one block to one. */
    static Look look(HaulRound round, HaulRoute route, int carry) {
        ChestTag to = round.ledger.tag(route.to());
        if (to == null) {
            return Look.of(State.TO_GONE);
        }
        ChestTag from = route.from() == null ? null : round.ledger.tag(route.from());
        if (from == null && route.from() != null) {
            return Look.of(State.FROM_GONE);
        }
        if (from != null && !HaulPlanner.usable(round.level, from)) {
            return Look.of(ChestSpots.loaded(round.level, from.pos().pos()) ? State.FROM_BLOCKED : State.FROM_AWAY);
        }
        if (!HaulPlanner.usable(round.level, to)) {
            return Look.of(ChestSpots.loaded(round.level, to.pos().pos()) ? State.TO_BLOCKED : State.TO_AWAY);
        }
        if (HaulPlanner.refusing(round.level, to.pos())) {
            return Look.of(State.RESTS, minutes(HaulPlanner.refusedLeft(round.level, to.pos())));
        }
        Look told = null;
        for (Item item : kinds(round, route, from, to)) {
            if (from == null && !round.holding().containsKey(item) && (round.digital() == null || round.digital().count(item) <= 0)) {
                continue;
            }
            // Asked once for each kind and not for each chest it lies in: on a big server there are hundreds of both.
            Look wanted = wanted(round, route, to, item, carry, true);
            if (wanted.state() != State.READY) {
                told = wanted.or(told);
                continue;
            }
            for (ChestTag source : from != null ? List.of(from) : storages(round, to, item)) {
                Look look = part(round, route, source, to, item, carry, true, wanted.number());
                if (look.move() != null) {
                    return look;
                }
                told = look.or(told);
            }
        }
        return told != null && told.state() != State.NOTHING ? told : lacking(round, route, to);
    }

    private static int minutes(long ticks) {
        return (int) Math.max(1L, (ticks + 1199L) / 1200L);
    }

    /** Nothing it could carry lies where it is to come from. That is as it should be when there is enough where it goes. */
    private static Look lacking(HaulRound round, HaulRoute route, ChestTag to) {
        Item named = null;
        boolean enough = route.much() == HaulRoute.Much.KEEP && !route.everything();
        for (ChestFilter.Rule rule : route.what()) {
            boolean lacks = route.much() != HaulRoute.Much.KEEP || route.count() - lies(round, into(round, route, to, rule), to, line(rule)) - incoming(round, to, line(rule)) > 0;
            enough &= !lacks;
            named = named == null && lacks && !rule.tag() ? BuiltInRegistries.ITEM.get(rule.id()) : named;
        }
        return enough ? Look.of(State.ENOUGH) : Look.of(State.NOTHING, named);
    }

    /** {@link #into} for a line of the route: for an item tag as for the first thing in it that no tag of the block takes. */
    private static int into(HaulRound round, HaulRoute route, ChestTag to, ChestFilter.Rule rule) {
        if (!rule.tag()) {
            return into(round.level, route, to, BuiltInRegistries.ITEM.get(rule.id()));
        }
        for (var item : BuiltInRegistries.ITEM.getTagOrEmpty(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, rule.id()))) {
            int sides = into(round.level, route, to, item.value());
            if (sides != 0) {
                return sides;
            }
        }
        return 0;
    }

    /** The kinds that lie where the route comes from and that it carries. */
    private static Set<Item> kinds(HaulRound round, HaulRoute route, @Nullable ChestTag from, ChestTag to) {
        Set<Item> kinds = new LinkedHashSet<>();
        if (from != null) {
            Map<Item, Integer> gives = gives(round, route, from);
            for (Item item : gives != null ? gives.keySet() : StorageIndex.of(from.pos()).counts().keySet()) {
                if (route.carries(item)) {
                    kinds.add(item);
                }
            }
            return kinds;
        }
        if (!route.everything() && route.what().stream().noneMatch(ChestFilter.Rule::tag)) {
            // Asked for by name, in the order the player wrote them. The chests are asked for each.
            for (ChestFilter.Rule rule : route.what()) {
                Item item = BuiltInRegistries.ITEM.get(rule.id());
                if (item != Items.AIR) {
                    kinds.add(item);
                }
            }
            return kinds;
        }
        for (Item item : round.holding().keySet()) {
            if (route.carries(item)) {
                kinds.add(item);
            }
        }
        DigitalStore.Spot spot = round.digital();
        if (spot != null) {
            for (Item item : spot.kinds()) {
                if (route.carries(item)) {
                    kinds.add(item);
                }
            }
        }
        return kinds;
    }

    /** The Storage chests that hold the item, the highest priority first, then the nearest to where it goes. The digital storage comes last. */
    private static List<ChestTag> storages(HaulRound round, ChestTag to, Item item) {
        List<ChestTag> found = new ArrayList<>();
        for (ChestTag chest : round.holding().getOrDefault(item, List.of())) {
            if (chest.role() == ChestRole.STORAGE && !chest.pos().equals(to.pos()) && round.there(chest, item) > 0) {
                found.add(chest);
            }
        }
        found.sort(Comparator.comparingInt(ChestTag::priority).reversed().thenComparingDouble(chest -> chest.pos().pos().distSqr(to.pos().pos())));
        DigitalStore.Spot spot = round.digital();
        if (spot != null && spot.count(item) > 0) {
            found.add(spot.tag());
        }
        return found;
    }

    private static Map<Item, Integer> made(HaulRound round, ChestTag machine) {
        return SideWork.out(round.level, machine, true);
    }

    /**
     * How many of an item a wright takes from that chest for the route, or why none.
     *
     * @param first true when a wright is to be sent, and false for one that is already there: it does not ask whether the flight is worth it
     */
    static Look part(HaulRound round, HaulRoute route, ChestTag from, ChestTag to, Item item, int carry, boolean first) {
        Look wanted = wanted(round, route, to, item, carry, first);
        return wanted.state() != State.READY ? wanted : part(round, route, from, to, item, carry, first, wanted.number());
    }

    /** How many of the item the route wants where it goes and there is room for, wherever they come from, or why none. */
    private static Look wanted(HaulRound round, HaulRoute route, ChestTag to, Item item, int carry, boolean first) {
        if (round.waiting().contains(item)) {
            return Look.of(State.WAITS, item);
        }
        int sides = into(round.level, route, to, item);
        long need = Long.MAX_VALUE;
        if (route.much() == HaulRoute.Much.KEEP) {
            Predicate<Item> line = line(route, item);
            need = route.count() - lies(round, sides, to, line) - incoming(round, to, line);
            if (need <= 0) {
                return Look.of(State.ENOUGH, item);
            }
        }
        // What the chest it goes to takes, by its own rules.
        long room;
        StorageIndex.Entry held = StorageIndex.of(to.pos());
        switch (sides != 0 ? ChestRole.MACHINE : to.role()) {
            case MACHINE -> {
                MachineFeed.Room machine = sides != 0 ? SideWork.room(round, to, sides, item) : MachineFeed.room(round, to, item);
                if (!machine.takes()) {
                    return Look.of(sides != 0 && !round.ledger.stopped(to.pos()) ? State.NO_SIDE : State.REFUSES, item);
                }
                room = machine.room();
                // Topped up by the load and not by the piece, as when it is fed by its own rules.
                int worth = Math.min(carry, Math.max(1, Math.min(route.much() == HaulRoute.Much.KEEP ? route.count() : Integer.MAX_VALUE, item.getDefaultMaxStackSize()) / 2));
                // A slot that holds only a few is not left empty because a whole load does not go in.
                worth = Math.min(worth, Math.max(1, (machine.held() + machine.room() + 1) / 2));
                if (first && Math.min(room, need) < worth) {
                    return Look.of(State.ENOUGH, item);
                }
            }
            case REQUEST -> {
                int wanted = to.filter().wanted(BuiltInRegistries.ITEM.getKey(item));
                if (wanted <= 0) {
                    return Look.of(State.REFUSES, item);
                }
                long shortOf = wanted - held.count(item) - round.book.incoming(to.pos(), item);
                if (shortOf <= 0) {
                    return Look.of(State.ENOUGH, item);
                }
                room = Math.min(shortOf, round.book.room(to.pos(), held, item));
            }
            default -> {
                if (!takes(to, item)) {
                    return Look.of(State.REFUSES, item);
                }
                room = round.book.room(to.pos(), held, item);
            }
        }
        if (room <= 0) {
            return Look.of(State.FULL, item);
        }
        String circle = circle(round, route, item);
        if (circle != null) {
            return new Look(null, circle.isEmpty() ? State.CIRCLE_DUMP : State.CIRCLE, item, circle, 0);
        }
        return new Look(null, State.READY, item, "", (int) Math.min(Integer.MAX_VALUE, Math.min(need, room)));
    }

    /** @param wanted the most that may be brought */
    private static Look part(HaulRound round, HaulRoute route, ChestTag from, ChestTag to, Item item, int carry, boolean first, int wanted) {
        // What may be taken from where it lies.
        int sides = outOf(round.level, route, from);
        long there = there(round, route, from, item);
        DigitalStore.Spot spot = round.digital();
        if (spot != null && from.pos().equals(spot.pos())) {
            long now = round.level.getGameTime();
            if (HaulPlanner.refusing(round.level, spot.pos()) || DigitalSeen.resting(to.pos(), spot.pos(), now)) {
                return Look.of(State.RESTS, minutes(Math.max(HaulPlanner.refusedLeft(round.level, spot.pos()), DigitalSeen.restLeft(to.pos(), spot.pos(), now))));
            }
            if (there > 0 && DigitalSeen.sees(spot, to)) {
                // It counts what lies in that chest already.
                return Look.of(State.ENOUGH, item);
            }
        } else if (from.role() == ChestRole.REQUEST && sides == 0) {
            // It keeps what it asks for.
            there -= from.filter().wanted(BuiltInRegistries.ITEM.getKey(item));
        } else if (first && there > 0 && gives(round, route, from) instanceof Map<Item, Integer> gives
                && !ripe(round, from, sides, item, gives.getOrDefault(item, 0), (int) Math.min(Integer.MAX_VALUE, there), carry)) {
            return Look.of(State.NOTHING, item);
        }
        if (there <= 0) {
            return Look.of(State.NOTHING, item);
        }
        if (route.much() == HaulRoute.Much.LEAVE) {
            there = Math.min(there, total(round, route, from, to, item) - route.count());
            if (there <= 0) {
                return new Look(null, State.LEFT, item, "", route.count());
            }
        } else if (route.much() == HaulRoute.Much.HALF) {
            there = Math.min(there, over(round, route, from, item, (int) Math.min(Integer.MAX_VALUE, there)));
            if (there <= 0) {
                return Look.of(State.NOT_HALF);
            }
        }
        int count = (int) Math.min(there, Math.min(wanted, carry));
        return new Look(new HaulPlanner.Move(from, to, item, count, route.id(), route.who()), State.READY, item, "", count);
    }

    /** As when the block's own tags are served: what they wait for holds for a route too, and nobody else flies for what one is on its way for. */
    private static boolean ripe(HaulRound round, ChestTag from, int sides, Item item, int gives, int there, int carry) {
        int wait = sides != 0 ? 1 : SideWork.waits(round.level, from, item);
        return MachineFeed.due(from.pos(), sides != 0 ? sides : MachineFeed.ROUTE, item, gives, wait, round.level.getGameTime())
                && MachineFeed.another(item, round.book.taken(from.pos(), item), there, carry);
    }

    /** Whether a Dump, Storage or Supply chest lets the item in when a route brings it. */
    static boolean takes(ChestTag to, Item item) {
        return to.role() == ChestRole.DUMP || (to.role() == ChestRole.STORAGE || to.role() == ChestRole.SUPPLY) && to.filter().matches(new ItemStack(item));
    }

    /** How many of the item lie there that no wright is on its way for. Of a machine, what it has made; of the digital storage, what it does not read in a chest. */
    private static long there(HaulRound round, HaulRoute route, ChestTag from, Item item) {
        DigitalStore.Spot spot = round.digital();
        if (spot != null && from.pos().equals(spot.pos())) {
            long there = spot.count(item) - round.book.taken(spot.pos(), item);
            return there <= 0 ? 0 : there - round.read(item);
        }
        Map<Item, Integer> gives = gives(round, route, from);
        return gives != null ? gives.getOrDefault(item, 0) - round.book.taken(from.pos(), item) : round.there(from, item);
    }

    /** All the route could take of one of its lines, for what is to be left behind. From any Storage it is all of them together. */
    private static long total(HaulRound round, HaulRoute route, ChestTag from, ChestTag to, Item item) {
        Object of = route.what().stream().filter(rule -> HaulRoute.names(rule, item)).findFirst().<Object>map(rule -> rule).orElse(item);
        // Kept for the look: the same line is asked for once for each kind in it, and for each chest they lie in.
        Long known = round.totals.get(List.of(route, of));
        if (known != null) {
            return known;
        }
        Predicate<Item> line = line(route, item);
        Set<Item> kinds = new HashSet<>();
        if (route.from() != null) {
            Map<Item, Integer> gives = gives(round, route, from);
            kinds.addAll(gives != null ? gives.keySet() : StorageIndex.of(from.pos()).counts().keySet());
        } else if (route.everything()) {
            kinds.add(item);
        } else {
            kinds.addAll(round.holding().keySet());
            if (round.digital() != null) {
                kinds.addAll(round.digital().kinds());
            }
        }
        long total = 0L;
        for (Item kind : kinds) {
            if (line.test(kind)) {
                for (ChestTag source : route.from() != null ? List.of(from) : storages(round, to, kind)) {
                    total += Math.max(0L, there(round, route, source, kind));
                }
            }
        }
        round.totals.put(List.of(route, of), total);
        return total;
    }

    /**
     * How many of the item to take so that no more than half the slots of the chest are in use, or 0 when no more than half are.
     * A machine is over half full when what it has made fills more than half a stack.
     */
    private static long over(HaulRound round, HaulRoute route, ChestTag from, Item item, int there) {
        if (from.role() == ChestRole.MACHINE || outOf(round.level, route, from) != 0) {
            return there * 2L > item.getDefaultMaxStackSize() ? there : 0L;
        }
        StorageIndex.Entry held = StorageIndex.of(from.pos());
        DigitalStore.Spot spot = round.digital();
        if (spot != null && from.pos().equals(spot.pos()) || held.slots() <= 0) {
            // The digital storage has no slots to go by.
            return 0L;
        }
        long over = held.slots() - held.emptySlots() - held.slots() / 2;
        for (Map.Entry<Item, Integer> taken : round.book.taken(from.pos()).entrySet()) {
            // Slots that wrights on their way there will empty.
            int count = held.count(taken.getKey());
            over -= slots(held, taken.getKey(), count) - slots(held, taken.getKey(), Math.max(0, count - taken.getValue()));
        }
        long used = slots(held, item, there);
        return over <= 0 ? 0L : used <= over ? there : there - (used - over) * each(held, item);
    }

    private static long each(StorageIndex.Entry held, Item item) {
        return (long) item.getDefaultMaxStackSize() * Math.max(1, held.stacks());
    }

    private static long slots(StorageIndex.Entry held, Item item, long count) {
        return (count + each(held, item) - 1L) / each(held, item);
    }

    // ------------------------------------------------------------------ the lines of a route

    /** The kinds that are counted together with this one: those of the same line, and the kind alone when the route carries everything. */
    static Predicate<Item> line(HaulRoute route, Item item) {
        for (ChestFilter.Rule rule : route.what()) {
            Predicate<Item> line = line(rule);
            if (line.test(item)) {
                return line;
            }
        }
        return kind -> kind == item;
    }

    private static Predicate<Item> line(ChestFilter.Rule rule) {
        return kind -> HaulRoute.names(rule, kind);
    }

    /** @param sides {@link #into} */
    private static long lies(HaulRound round, int sides, ChestTag to, Predicate<Item> line) {
        long lies = 0L;
        if (sides != 0) {
            return count(SideAccess.of(round.level, to.pos().pos(), sides), line);
        }
        if (to.sided()) {
            // What lies where its tags bring things in.
            int bring = to.parts().stream().filter(SideTag::brings).mapToInt(SideTag::sides).reduce(0, (one, other) -> one | other);
            return count(SideAccess.of(round.level, to.pos().pos(), bring), line);
        }
        if (to.role() == ChestRole.MACHINE) {
            MachineAccess.Sides machine = MachineAccess.at(round.level, to.pos().pos());
            return machine == null ? 0L : machine.further().stream().mapToLong(side -> count(side, line)).reduce(count(machine.input(), line), Math::max)
                    + (machine.fuel() == null ? 0L : count(machine.fuel(), line));
        }
        for (Map.Entry<Item, Integer> held : StorageIndex.of(to.pos()).counts().entrySet()) {
            lies += line.test(held.getKey()) ? held.getValue() : 0;
        }
        return lies;
    }

    /** How many of a line lie in a chest or on a side of a machine now. */
    static long count(ItemAccess access, Predicate<Item> line) {
        long count = 0L;
        for (int slot = 0; slot < access.slots(); slot++) {
            ItemStack stack = access.stack(slot);
            count += !stack.isEmpty() && line.test(stack.getItem()) ? stack.getCount() : 0;
        }
        return count;
    }

    private static long incoming(HaulRound round, ChestTag to, Predicate<Item> line) {
        long incoming = 0L;
        for (Map.Entry<Item, Integer> coming : round.book.incoming(to.pos()).entrySet()) {
            incoming += line.test(coming.getKey()) ? coming.getValue() : 0;
        }
        return incoming;
    }

    // ------------------------------------------------------------------ circles

    /**
     * The name of the route above this one that it would carry the item in a circle with, or an empty name when that is
     * the emptying of Dump chests. Null when it goes in none. What a chest is told to keep does not count: two chests
     * that both want the same items would else be carried between for ever.
     */
    @Nullable
    private static String circle(HaulRound round, HaulRoute route, Item item) {
        return round.circles.computeIfAbsent(item, kind -> circles(round, kind)).get(route);
    }

    private static Map<HaulRoute, String> circles(HaulRound round, Item item) {
        Map<HaulRoute, String> blocked = new HashMap<>();
        Set<GlobalPos> storages = round.storages();
        // Asked only when a route fills a Dump chest: it goes through all the Storage chests.
        Supplier<Set<GlobalPos>> sorted = com.google.common.base.Suppliers.memoize(() -> sorted(round, item));
        List<HaulRoute> above = new ArrayList<>();
        for (HaulRoute route : round.routes()) {
            ChestTag to = round.ledger.tag(route.to());
            ChestTag from = round.ledger.tag(route.from());
            // A Request chest gives only what is over its number and takes only up to it, and a machine never gives what it is fed.
            // Nor does a block give through some of its sides what a route brings in through others.
            if (route.paused() || !route.carries(item) || to == null || into(round.level, route, to, item) != 0 || !takes(to, item)
                    || from != null && (from.role() == ChestRole.REQUEST || from.role() == ChestRole.MACHINE)) {
                continue;
            }
            String by = back(round, route, above, storages, sorted);
            if (by == null) {
                above.add(route);
            } else {
                blocked.put(route, by);
            }
        }
        return blocked;
    }

    /** Where the emptying of Dump chests brings the item. Nowhere while that is paused. */
    private static Set<GlobalPos> sorted(HaulRound round, Item item) {
        Set<GlobalPos> sorted = new HashSet<>();
        if (round.rule(HaulKind.DUMP).paused()) {
            return sorted;
        }
        ItemStack stack = new ItemStack(item);
        for (ChestTag chest : round.net.chests()) {
            if (chest.role() == ChestRole.STORAGE && chest.filter().matches(stack)) {
                sorted.add(chest.pos());
            }
        }
        DigitalStore.Spot spot = round.digital();
        if (spot != null && spot.member().filter().matches(stack)) {
            sorted.add(spot.pos());
        }
        return sorted;
    }

    /** Whether what the route brings could come back to where it came from: the name of the first way it goes on by, or null. */
    @Nullable
    private static String back(HaulRound round, HaulRoute route, List<HaulRoute> above, Set<GlobalPos> storages, Supplier<Set<GlobalPos>> sorted) {
        Map<GlobalPos, String> seen = new HashMap<>();
        Deque<GlobalPos> open = new ArrayDeque<>();
        seen.put(route.to(), "");
        open.add(route.to());
        while (!open.isEmpty()) {
            GlobalPos at = open.poll();
            boolean start = at.equals(route.to());
            if (!start && (at.equals(route.from()) || route.from() == null && storages.contains(at))) {
                return seen.get(at);
            }
            ChestTag chest = round.ledger.tag(at);
            if (chest != null && chest.role() == ChestRole.DUMP) {
                for (GlobalPos next : sorted.get()) {
                    if (seen.putIfAbsent(next, start ? "" : seen.get(at)) == null) {
                        open.add(next);
                    }
                }
            }
            for (HaulRoute other : above) {
                if ((at.equals(other.from()) || other.from() == null && storages.contains(at) && !at.equals(other.to()))
                        && seen.putIfAbsent(other.to(), start || seen.get(at).isEmpty() ? other.name() : seen.get(at)) == null) {
                    open.add(other.to());
                }
            }
        }
        return null;
    }
}
