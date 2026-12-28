package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import com.wrights.WrightsMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What wrights do with a block tagged as a machine: carry out what it has made, put in what its rules name, and
 * keep its fuel up. A machine is read as it is at that moment, side by side, never from the chest index: what lies
 * in it changes by itself.
 */
public final class MachineFeed {
    /** What lies there is fetched when nothing more of it has come for this long, also when it is less than the player wants to wait for. */
    static final int WAIT_TICKS = 1200;
    /** For {@link #due}: what the block's own tags give to whatever takes it. */
    static final int OWN = 0;
    /** What they give to a block that asks for it. */
    static final int ASKED = -1;
    /** What they give to a route of the player's. */
    static final int ROUTE = -2;

    /** How much of an item lay there when the planner last looked, and since when it has been that much. */
    private record Sat(int count, long since) {
    }

    /** Where it is taken out: by the block's own tags, or straight through the sides a route chose. Each waits by itself. */
    private record Out(GlobalPos machine, int sides) {
    }

    private static final Map<Out, Map<Item, Sat>> SAT = new java.util.HashMap<>();

    /** A number the player set that wrights are on their way to reach: {@link #filling}. */
    private record Filling(GlobalPos block, int sides, Object what) {
    }

    private static final Set<Filling> FILLING = new java.util.HashSet<>();

    private MachineFeed() {
    }

    public static void reset() {
        SAT.clear();
        FILLING.clear();
    }

    /**
     * Whether it is time to fetch this: as many lie there as the player wants to wait for, or no more of it has come for
     * {@link #WAIT_TICKS}. So what a furnace has made is not left there for good because it ran out of ore.
     *
     * @param sides the sides a route takes it through, {@link #OWN} or {@link #ASKED}
     * @param wait  what the player set; 1 is right away
     */
    static boolean due(GlobalPos block, int sides, Item item, int count, int wait, long now) {
        if (count <= 0) {
            return false;
        }
        Out out = new Out(block, sides);
        if (count >= wait) {
            Map<Item, Sat> seen = SAT.get(out);
            if (seen != null && seen.remove(item) != null && seen.isEmpty()) {
                SAT.remove(out);
            }
            return true;
        }
        Map<Item, Sat> seen = SAT.computeIfAbsent(out, key -> new java.util.HashMap<>());
        Sat sat = seen.get(item);
        if (sat == null || sat.count() != count || sat.since() > now) {
            sat = new Sat(count, now);
            seen.put(item, sat);
        }
        return now - sat.since() >= WAIT_TICKS;
    }

    /** Forgets how long kinds have lain there that do not lie there any more. */
    static void only(GlobalPos block, int sides, Set<Item> there) {
        Map<Item, Sat> seen = SAT.get(new Out(block, sides));
        if (seen != null && seen.keySet().retainAll(there) && seen.isEmpty()) {
            SAT.remove(new Out(block, sides));
        }
    }

    /**
     * Whether one more wright is worth sending while others are on their way for the same: only when a whole load is left for
     * it. The first takes all there is when it comes, so a furnace never has a wright flying for each thing it makes.
     *
     * @param coming how many the wrights on their way will take
     * @param left   how many lie there besides
     */
    static boolean another(Item item, int coming, int left, int carry) {
        return left > 0 && (coming <= 0 || left >= Math.min(Math.max(1, carry), Math.max(1, item.getDefaultMaxStackSize() / 2)));
    }

    /**
     * Whether to bring more towards a number the player set. It begins when no more than half is there, and then goes on
     * until the number is reached: one wright may not carry all of it at once, and the player was told how many are kept.
     *
     * @param sides the sides of the tag, for a block may have several that ask for the same
     * @param low   half of it or less is there or on its way
     * @param full  no more goes in, with what is on its way
     */
    static boolean filling(GlobalPos block, int sides, Object what, boolean low, boolean full) {
        Filling key = new Filling(block, sides, what);
        if (full) {
            FILLING.remove(key);
            return false;
        }
        if (low) {
            FILLING.add(key);
        }
        return FILLING.contains(key);
    }

    /** Whether the item is one this machine burns: it goes into the fuel slot only, and is never carried out. */
    public static boolean fuel(ChestTag machine, Item item) {
        return machine.fuels().contains(BuiltInRegistries.ITEM.getKey(item));
    }

    /** Whether the item is one this machine is fed: its rules name it, and it is not one of its fuels. */
    public static boolean feed(ChestTag machine, ItemStack stack) {
        return machine.feeds() && !fuel(machine, stack.getItem()) && machine.filter().matches(stack) && safe(stack);
    }

    /**
     * Whether a machine of the net takes this item, as what it works on or as its fuel. Feeding is slow by design,
     * half a stack at a time, so such an item in a Dump chest is waiting its turn and not without a place to go.
     * A machine that is no longer fed, or that cannot be reached, takes nothing.
     */
    static boolean wanted(HaulRound round, Item item) {
        ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
        ServerLevel level = round.level;
        for (ChestTag machine : round.usable(ChestRole.MACHINE)) {
            if (round.ledger.stopped(machine.pos())) {
                continue;
            }
            for (SideTag part : machine.tags()) {
                if (part.role() == ChestRole.MACHINE ? names(level, machine.view(part), MachineAccess.at(level, machine.pos().pos(), part.sides()), stack)
                        : part.role() == ChestRole.REQUEST && SideWork.asks(level, machine, part, stack)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether the machine is given this through the sides it has: as what it works on, or as its fuel. */
    static boolean names(ServerLevel level, ChestTag machine, @Nullable MachineAccess.Sides sides, ItemStack stack) {
        if (sides == null || !machine.feeds() && !fuelOnly(sides)) {
            return false;
        }
        return fuel(machine, stack.getItem()) ? sides.fuel() != null && burns(stack)
                : sides.input().slots() > 0 && feed(machine, stack) && MachineAccess.makes(level, sides, stack);
    }

    /** The first item its rules name that none of the sides it has takes, or null. A tag that only takes things out is told nothing of the kind. */
    @Nullable
    static Item refused(ServerLevel level, ChestTag machine, @Nullable MachineAccess.Sides sides) {
        if (sides == null || !machine.feeds() || sides.input().slots() == 0 && sides.fuel() == null) {
            return null;
        }
        for (ChestFilter.Rule rule : machine.filter().rules()) {
            Item item = rule.take() && !rule.tag() ? BuiltInRegistries.ITEM.get(rule.id()) : Items.AIR;
            ItemStack stack = new ItemStack(item);
            if (item != Items.AIR && (fuel(machine, item) || machine.filter().matches(stack))
                    && !(names(level, machine, sides, stack) && (fuel(machine, item) || sides.into(stack).takesKind(stack)))) {
                return item;
            }
        }
        return null;
    }

    /** A Machine tag for the sides where only fuel goes in: it needs no rules, for its fuels are named already. */
    private static boolean fuelOnly(MachineAccess.Sides sides) {
        return sides.fuel() != null && sides.input().slots() == 0;
    }

    /**
     * Whether a wright may put this into a machine at all: never something that leaves a thing behind when it is
     * used, and never something that holds a fluid. A bucket of lava, a bottle of water or of honey stays in its
     * chest whatever the rules say: the machine could empty it, and the bucket would be gone with it.
     */
    public static boolean safe(ItemStack stack) {
        return !stack.isEmpty() && !stack.hasCraftingRemainingItem() && !stack.has(net.minecraft.core.component.DataComponents.POTION_CONTENTS)
                && stack.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.ITEM) == null;
    }

    /**
     * Whether a wright may carry this out of the machine: anything it neither burns nor is fed. A furnace is fed
     * only what it can make something of, so an ingot is carried out of it also when its rules are as wide as
     * "everything but raw gold".
     */
    public static boolean made(ServerLevel level, ChestTag machine, MachineAccess.Sides sides, ItemStack stack) {
        return !stack.isEmpty() && !fuel(machine, stack.getItem()) && !(feed(machine, stack) && MachineAccess.makes(level, sides, stack));
    }

    /** What the machine has made and gives now, by kind. */
    public static Map<Item, Integer> made(ServerLevel level, ChestTag machine, MachineAccess.Sides sides) {
        Map<Item, Integer> made = new LinkedHashMap<>();
        ItemAccess output = sides.output();
        for (int slot = 0; slot < output.slots(); slot++) {
            ItemStack stack = output.stack(slot);
            if (made(level, machine, sides, stack) && output.gives(slot)) {
                made.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        return made;
    }

    /** The next haul out of a machine of this net: something it has made, to the storage chest that takes it. */
    @Nullable
    static HaulPlanner.Move fetch(HaulRound round, int carry) {
        ServerLevel level = round.level;
        for (ChestTag machine : round.usable(ChestRole.MACHINE)) {
            for (Map.Entry<Item, Integer> held : SideWork.ripe(level, machine).entrySet()) {
                int coming = round.book.taken(machine.pos(), held.getKey());
                // A kind that waits at the port because no chest took it is not fetched: more of it would only wait there too.
                if (round.waiting().contains(held.getKey()) || !another(held.getKey(), coming, held.getValue() - coming, carry)) {
                    continue;
                }
                HaulPlanner.Target target = round.target(held.getKey(), Set.of(machine.pos()), null, machine.pos(), false);
                if (target != null) {
                    // The wright takes all that is there when it comes, up to what it carries and the chest has room for.
                    return new HaulPlanner.Move(machine, target.chest(), held.getKey(), target.room());
                }
            }
        }
        return null;
    }

    /** The next haul into a machine of this net: something to work on first, then fuel for it. */
    @Nullable
    static HaulPlanner.Move feed(HaulRound round) {
        ServerLevel level = round.level;
        Collection<HaulTrip> trips = round.ledger.trips();
        for (ChestTag machine : round.usable(ChestRole.MACHINE)) {
            if (HaulPlanner.refusing(level, machine.pos()) || round.ledger.stopped(machine.pos())) {
                continue;
            }
            for (SideTag part : machine.tags()) {
                HaulPlanner.Move move = part.role() == ChestRole.MACHINE ? feed(round, trips, machine.view(part), part.sides())
                        : part.role() == ChestRole.REQUEST ? SideWork.fill(round, machine, part) : null;
                if (move != null) {
                    return new HaulPlanner.Move(move.source(), machine, move.item(), move.count());
                }
            }
        }
        return null;
    }

    @Nullable
    private static HaulPlanner.Move feed(HaulRound round, Collection<HaulTrip> trips, ChestTag machine, int through) {
        MachineAccess.Sides sides = MachineAccess.at(round.level, machine.pos().pos(), through);
        if (sides == null || !machine.feeds() && !fuelOnly(sides)) {
            return null;
        }
        HaulPlanner.Move move = sides.input().slots() == 0 ? null : input(round, trips, machine, through, sides);
        // Whether it has something to work on is seen from above, whichever sides this tag has.
        return move == null && sides.fuel() != null && working(trips, machine, MachineAccess.at(round.level, machine.pos().pos()))
                ? fuel(round, trips, machine, through, sides.fuel()) : move;
    }

    /**
     * How a machine takes an item that one of the player's own routes brings.
     *
     * @param takes whether its rules let the item in at all
     * @param held  how many lie where it would be put
     * @param room  how many more it takes now, with what is on its way counted
     */
    record Room(boolean takes, int held, int room) {
        static final Room NONE = new Room(false, 0, 0);
    }

    static Room room(HaulRound round, ChestTag machine, Item item) {
        Room best = Room.NONE;
        for (SideTag part : round.ledger.stopped(machine.pos()) ? List.<SideTag>of() : machine.tags()) {
            Room room = part.role() == ChestRole.MACHINE ? room(round, machine.view(part), part.sides(), item)
                    : part.role() == ChestRole.REQUEST ? SideWork.room(round, machine, part, item) : Room.NONE;
            best = !best.takes() || room.takes() && room.room() > best.room() ? room : best;
        }
        return best;
    }

    private static Room room(HaulRound round, ChestTag machine, int through, Item item) {
        MachineAccess.Sides sides = MachineAccess.at(round.level, machine.pos().pos(), through);
        if (sides == null || !names(round.level, machine, sides, new ItemStack(item))) {
            return Room.NONE;
        }
        ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
        boolean burnt = fuel(machine, item);
        ItemAccess side = burnt ? burns(stack) ? sides.fuel() : null : feed(machine, stack) && MachineAccess.makes(round.level, sides, stack) ? sides.into(stack) : null;
        if (side == null) {
            return Room.NONE;
        }
        Fill fill = Fill.of(machine, stack);
        int held = fill.held(side, item);
        if (!burnt && sides.cooks() != null && round.book.incoming(machine.pos()).keySet().stream().anyMatch(other -> other != item && !fuel(machine, other))) {
            // A furnace works on one kind at a time, and another is on its way.
            return new Room(true, held, 0);
        }
        return new Room(true, held, Math.max(0, Math.min(fill.limit() - held - fill.incoming(round, machine.pos(), item),
                MachineAccess.takes(side, stack) - round.book.incoming(machine.pos(), item))));
    }

    /**
     * How many of an item a machine is filled up to: the number the player set for it, or else a stack.
     *
     * @param set whether the player set it
     * @param of  what is counted together, when the number is for all that is in an item tag
     */
    private record Fill(int limit, boolean set, @Nullable TagKey<Item> of) {
        static Fill of(ChestTag machine, ItemStack stack) {
            ChestFilter filter = machine.filter();
            boolean burnt = fuel(machine, stack.getItem());
            ChestFilter.Rule rule = filter.amounts().isEmpty() ? null : burnt ? ChestFilter.Rule.take(BuiltInRegistries.ITEM.getKey(stack.getItem())) : filter.rule(stack);
            int count = rule == null ? 0 : filter.amount(rule.tag(), rule.id());
            return count <= 0 ? new Fill(stack.getMaxStackSize(), false, null) : new Fill(count, true, rule.tag() ? TagKey.create(Registries.ITEM, rule.id()) : null);
        }

        /** Whether to bring more now, when there is room for so many. */
        boolean more(GlobalPos machine, int sides, Item item, int held, int incoming, int room) {
            boolean low = HaulRules.refill(held, incoming, limit);
            return set ? filling(machine, sides, of == null ? item : of, low, room <= 0) : room > 0 && low;
        }

        int held(ItemAccess side, Item item) {
            long held = 0L;
            if (of == null) {
                held = side.count(item);
            } else {
                for (int slot = 0; slot < side.slots(); slot++) {
                    held += side.stack(slot).is(of) ? side.stack(slot).getCount() : 0;
                }
            }
            return (int) Math.min(Integer.MAX_VALUE, held);
        }

        int incoming(HaulRound round, GlobalPos machine, Item item) {
            return of == null ? round.book.incoming(machine, item)
                    : round.book.incoming(machine).entrySet().stream().filter(coming -> new ItemStack(coming.getKey()).is(of)).mapToInt(Map.Entry::getValue).sum();
        }
    }

    /** Something the machine is fed, when what waits in it is down to half a stack or less. */
    @Nullable
    private static HaulPlanner.Move input(HaulRound round, Collection<HaulTrip> trips, ChestTag machine, int through, MachineAccess.Sides sides) {
        // A furnace works on one kind at a time: nothing else is sent while another kind is on its way.
        Item coming = null;
        for (HaulTrip trip : trips) {
            if (trip.target().equals(machine.pos()) && trip.phase() != HaulTrip.Phase.BACK && !fuel(machine, trip.item())) {
                coming = trip.item();
            }
        }
        Set<Item> asked = new java.util.HashSet<>();
        for (Source source : round.sources()) {
            Item item = source.item();
            if (!asked.add(item)) {
                // The first chest that holds it was the best one, and the machine wants none of it.
                continue;
            }
            ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
            if (sides.cooks() != null && coming != null && coming != item || !feed(machine, stack) || !MachineAccess.makes(round.level, sides, stack)) {
                continue;
            }
            Fill fill = Fill.of(machine, stack);
            ItemAccess side = sides.into(stack);
            int held = fill.held(side, item);
            int incoming = fill.incoming(round, machine.pos(), item);
            int room = Math.min(fill.limit() - held, MachineAccess.takes(side, stack)) - incoming;
            if (fill.more(machine.pos(), through, item, held, incoming, room)) {
                return new HaulPlanner.Move(source.chest(), machine, item, Math.min(room, source.count()));
            }
        }
        return null;
    }

    /** Whether there is anything for the fuel to burn under: something waits in the machine, or is on its way. */
    private static boolean working(Collection<HaulTrip> trips, ChestTag machine, MachineAccess.Sides sides) {
        for (int slot = 0; slot < sides.input().slots(); slot++) {
            if (!sides.input().stack(slot).isEmpty()) {
                return true;
            }
        }
        for (HaulTrip trip : trips) {
            if (trip.target().equals(machine.pos()) && trip.phase() != HaulTrip.Phase.BACK && !fuel(machine, trip.item())) {
                return true;
            }
        }
        return false;
    }

    /** More of the fuel that lies in the machine, or the first of its fuels that a chest holds when it has none. */
    @Nullable
    private static HaulPlanner.Move fuel(HaulRound round, Collection<HaulTrip> trips, ChestTag machine, int through, ItemAccess side) {
        for (ResourceLocation id : machine.fuels()) {
            Item item = BuiltInRegistries.ITEM.get(id);
            ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
            if (item == Items.AIR || !burns(stack)) {
                continue;
            }
            int held = (int) Math.min(Integer.MAX_VALUE, side.count(item));
            int incoming = 0;
            for (ResourceLocation other : machine.fuels()) {
                // Whatever fuel is on its way counts: two wrights never bring a stack each.
                incoming += round.book.incoming(machine.pos(), BuiltInRegistries.ITEM.get(other));
            }
            Fill fill = Fill.of(machine, stack);
            int room = Math.min(fill.limit() - held, MachineAccess.takes(side, stack)) - incoming;
            if (!fill.more(machine.pos(), through, item, held, incoming, room)) {
                continue;
            }
            for (Source source : round.sources()) {
                if (source.item() == item) {
                    return new HaulPlanner.Move(source.chest(), machine, item, Math.min(room, source.count()));
                }
            }
        }
        return null;
    }

    /**
     * Whether a wright may put this in as fuel: it burns, and burning it leaves nothing behind, so never a bucket
     * of lava, and never a tool or anything else that wears.
     */
    public static boolean burns(ItemStack stack) {
        return !stack.isEmpty() && stack.getBurnTime(null) > 0 && !stack.hasCraftingRemainingItem() && !stack.isDamageableItem() && stack.getMaxStackSize() > 1;
    }

    /** An item a chest of the net holds and may give a machine, with how many are not spoken for. */
    record Source(ChestTag chest, Item item, int count) {
    }

    /** What the net's dump and storage chests hold, the chests in the order a machine takes from them. Never a kind that waits at the port. */
    static List<Source> sources(HaulRound round) {
        List<ChestTag> chests = new ArrayList<>();
        for (ChestTag chest : round.usable()) {
            if (HaulRules.feedRank(chest.role()) != HaulRules.NOT_USED) {
                chests.add(chest);
            }
        }
        chests.sort(HaulRules.order(chest -> HaulRules.feedRank(chest.role()), ChestTag::priority));
        List<Source> found = new ArrayList<>();
        for (ChestTag chest : chests) {
            List<Source> here = new ArrayList<>();
            for (Item item : StorageIndex.of(chest.pos()).counts().keySet()) {
                int there = round.there(chest, item);
                if (there > 0 && !round.waiting().contains(item)) {
                    here.add(new Source(chest, item, there));
                }
            }
            // The same order every time, whatever order the chest was read in.
            here.sort(Comparator.comparing(source -> BuiltInRegistries.ITEM.getKey(source.item()).toString()));
            found.addAll(here);
        }
        return found;
    }

    /**
     * Takes what the trip was sent for out of the machine's output. Never from where things are put in, and never
     * anything the machine is fed or burns.
     *
     * @param kept what another tag of the block brings in, and is not taken out again
     */
    static void take(ServerLevel level, ChestTag machine, int through, HaulTrip trip, int most, java.util.function.Predicate<ItemStack> kept) {
        MachineAccess.Sides sides = MachineAccess.at(level, machine.pos().pos(), through);
        if (sides == null) {
            return;
        }
        ItemAccess output = sides.output();
        int want = most;
        for (int slot = 0; slot < output.slots() && want > 0; slot++) {
            while (want > 0 && output.stack(slot).is(trip.item()) && made(level, machine, sides, output.stack(slot)) && !kept.test(output.stack(slot))) {
                ItemStack taken = output.extract(slot, want);
                if (taken.isEmpty()) {
                    break;
                }
                want -= taken.getCount();
                trip.load(taken);
            }
        }
        output.changed();
    }

    /**
     * Puts what the trip carries into the machine: fuel into the fuel slot, what it is fed into the input, as far
     * as each takes it and never more than the number set for it, or else a stack of a kind. The rest stays cargo.
     *
     * @param most how many may lie there afterwards, for a route that keeps a number there
     */
    static void put(ServerLevel level, ChestTag machine, int through, HaulTrip trip, int most) {
        MachineAccess.Sides sides = MachineAccess.at(level, machine.pos().pos(), through);
        StorageLedger ledger = StorageLedger.get(level.getServer());
        if (sides == null || ledger.stopped(machine.pos())) {
            return;
        }
        for (java.util.Iterator<ItemStack> cargo = trip.cargo().iterator(); cargo.hasNext();) {
            ItemStack stack = cargo.next();
            if (!names(level, machine, sides, stack)) {
                continue;
            }
            ItemAccess side = fuel(machine, stack.getItem()) ? sides.fuel() : sides.into(stack);
            Fill fill = Fill.of(machine, stack);
            int room = (int) Math.max(0L, Math.min(fill.limit() - fill.held(side, stack.getItem()), most - side.count(stack.getItem())));
            if (!load(ledger, machine.pos(), side, stack, Math.min(Math.min(room, stack.getCount()), MachineAccess.takes(side, stack)))) {
                return;
            }
            if (stack.isEmpty()) {
                cargo.remove();
            }
        }
    }

    /**
     * Puts up to {@code part} of the stack in at one side, and takes them off the stack.
     *
     * @return false when the block did not hold what it took: it is not fed again
     */
    static boolean load(StorageLedger ledger, GlobalPos machine, ItemAccess side, ItemStack stack, int part) {
        if (part <= 0) {
            return true;
        }
        // One item goes in alone and is counted: a block that says it took it and keeps nothing costs that one item, never a load.
        Item item = stack.getItem();
        long before = side.count(item);
        int first = 1 - side.insert(stack.copyWithCount(1)).getCount();
        stack.shrink(first);
        int more = 0;
        if (first == 1 && side.count(item) == before + 1 && part > 1) {
            more = part - 1 - side.insert(stack.copyWithCount(part - 1)).getCount();
            stack.shrink(more);
        }
        side.changed();
        if (side.count(item) == before + first + more) {
            return true;
        }
        WrightsMod.LOGGER.warn("The machine at {} took {} {} and holds {} more than before: it is not fed again until it is tagged anew",
                machine.pos().toShortString(), first + more, BuiltInRegistries.ITEM.getKey(item), side.count(item) - before);
        ledger.stop(machine);
        return false;
    }
}
