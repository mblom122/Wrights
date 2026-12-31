package com.wrights.logistics;

import com.wrights.platform.Ids;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What wrights do with a block that has tags for its sides: a Request tag is kept filled through its sides, a Dump tag
 * is emptied through its sides, and what a Supply tag gives lies ready for builds and Request chests. A Machine tag
 * among them is served by {@link MachineFeed}, through its own sides.
 * <p>
 * What one tag of a block brings in, no other tag of it takes out: {@link #kept}. So nothing goes round and round.
 * What is spoken for is counted for the block and not for each tag, so the same items are never promised twice.
 */
final class SideWork {
    private SideWork() {
    }

    /**
     * One line of a Request tag.
     *
     * @param tag   the id names an item tag, and the number is for all that is in it together
     * @param count how many the tag asks for
     */
    private record Line(boolean tag, ResourceLocation id, int count) {
        boolean covers(ItemStack stack) {
            return tag ? stack.is(TagKey.create(Registries.ITEM, id)) : id.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }

        /** How many of what the line names lie there. */
        long held(ItemAccess access) {
            long held = 0L;
            for (int slot = 0; slot < access.slots(); slot++) {
                ItemStack stack = access.stack(slot);
                held += !stack.isEmpty() && covers(stack) ? stack.getCount() : 0;
            }
            return held;
        }

        /** How many of it are on their way to a block. */
        int incoming(HaulRound round, ChestTag block, Item item) {
            return tag ? round.book.incoming(block.pos()).entrySet().stream().filter(coming -> covers(new ItemStack(coming.getKey()))).mapToInt(Map.Entry::getValue).sum()
                    : round.book.incoming(block.pos(), item);
        }

        /** What a wright may bring for it: the item, or what is in the item tag, what lies there already first. */
        List<Item> items(@Nullable ItemAccess access) {
            if (!tag) {
                Item item = Ids.item(id);
                return item == Items.AIR ? List.of() : List.of(item);
            }
            java.util.Set<Item> items = new java.util.LinkedHashSet<>();
            for (int slot = 0; access != null && slot < access.slots(); slot++) {
                ItemStack stack = access.stack(slot);
                if (!stack.isEmpty() && covers(stack)) {
                    items.add(stack.getItem());
                }
            }
            BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, id)).forEach(item -> items.add(item.value()));
            return List.copyOf(items);
        }
    }

    private static List<Line> lines(SideTag part) {
        List<Line> lines = new java.util.ArrayList<>();
        if (part.role() == ChestRole.REQUEST) {
            part.filter().wanted().forEach((id, count) -> lines.add(new Line(false, id, count)));
            part.filter().amounts().forEach((thing, count) -> {
                if (thing.tag()) {
                    lines.add(new Line(true, thing.id(), count));
                }
            });
        }
        return lines;
    }

    /** The line of this Request tag that asks for a thing: the one that names the item itself before one that names a tag it is in. */
    @Nullable
    private static Line line(SideTag part, ItemStack stack) {
        return lines(part).stream().filter(line -> line.covers(stack)).findFirst().orElse(null);
    }

    /** Whether the tag asks for this and one of its sides takes it. */
    static boolean asks(ServerLevel level, ChestTag block, SideTag part, ItemStack stack) {
        return line(part, stack) != null && way(level, block, part.sides(), stack);
    }

    /** Whether any of these sides of the block takes this kind of thing. Each of them is asked before the answer is no. */
    static boolean way(ServerLevel level, ChestTag block, int sides, ItemStack stack) {
        return !SideAccess.of(level, block.pos().pos(), sides).ways(level, block.pos().pos(), stack).isEmpty();
    }

    /** Whether any Request tag of the block asks for this item. */
    static boolean asked(ServerLevel level, ChestTag block, Item item) {
        return block.parts().stream().anyMatch(part -> asks(level, block, part, new ItemStack(item)));
    }

    /** Whether a tag of the block, or a route of the player's, brings this in, so that no tag takes it out. */
    static boolean kept(ServerLevel level, ChestTag block, ItemStack stack) {
        for (HaulRoute route : StorageLedger.get(level.getServer()).routes().bringing(block.pos())) {
            if (route.carries(stack.getItem()) && (route.targets().getFirst().chosen() ? lets(level, block, route.targets().getFirst().sides(), stack)
                    : HaulRoutes.into(level, route, block, stack.getItem()) != 0 && way(level, block, SideTag.ALL, stack))) {
                return true;
            }
        }
        for (SideTag part : block.parts()) {
            if (part.role() == ChestRole.REQUEST ? line(part, stack) != null : part.role() == ChestRole.MACHINE
                    && MachineFeed.names(level, block.view(part), MachineAccess.at(level, block.pos().pos(), part.sides()), stack)) {
                return true;
            }
        }
        return false;
    }

    private static boolean lets(ServerLevel level, ChestTag block, int sides, ItemStack stack) {
        return java.util.Arrays.stream(net.minecraft.core.Direction.values()).anyMatch(side -> (sides & SideTag.bit(side)) != 0
                && MachineAccess.side(level, block.pos().pos(), side) != null && MachineAccess.lets(level, block.pos().pos(), side, stack));
    }

    // ------------------------------------------------------------------ routes straight through sides

    /** What a route may take out of a block through these sides: all they give, but for what a tag or another route brings in. */
    static SideAccess through(ServerLevel level, ChestTag block, int sides) {
        MachineAccess.Sides machine = block.sided() || block.role() != ChestRole.MACHINE ? null : MachineAccess.at(level, block.pos().pos());
        return SideAccess.of(level, block.pos().pos(), sides).only(stack -> !kept(level, block, stack) && !(machine != null && MachineFeed.names(level, block, machine, stack)));
    }

    /** How a block takes an item that a route brings straight through these sides, with what is on its way counted. */
    static MachineFeed.Room room(HaulRound round, ChestTag block, int sides, Item item) {
        ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
        if (round.ledger.stopped(block.pos()) || !way(round.level, block, sides, stack)) {
            return MachineFeed.Room.NONE;
        }
        SideAccess access = SideAccess.of(round.level, block.pos().pos(), sides);
        int fits = access.room(round.level, block.pos().pos(), stack, round.book.incoming(block.pos()));
        return new MachineFeed.Room(true, (int) Math.min(Integer.MAX_VALUE, access.count(item)), Math.max(0, fits - round.book.incoming(block.pos(), item)));
    }

    /** Puts what the trip carries in straight through these sides, until {@code most} of what is counted together lie there. The rest stays cargo. */
    static void put(ServerLevel level, ChestTag block, int sides, HaulTrip trip, int most, java.util.function.Predicate<Item> line) {
        StorageLedger ledger = StorageLedger.get(level.getServer());
        BlockPos pos = block.pos().pos();
        SideAccess access = SideAccess.of(level, pos, sides);
        for (Iterator<ItemStack> cargo = trip.cargo().iterator(); cargo.hasNext();) {
            ItemStack stack = cargo.next();
            for (SideAccess.Face face : access.ways(level, pos, stack)) {
                long lacks = stack.isEmpty() ? 0L : most - HaulRoutes.count(access, line);
                if (lacks <= 0 || ledger.stopped(block.pos())) {
                    continue;
                }
                int fits = Math.min((int) Math.min(lacks, stack.getCount()), MachineAccess.takes(face.access(), stack));
                if (!MachineFeed.load(ledger, block.pos(), face.access(), stack, fits)) {
                    return;
                }
            }
            if (stack.isEmpty()) {
                cargo.remove();
            }
        }
    }

    /** Takes what the trip was sent for out of what is shown of a block. */
    static void take(SideAccess access, HaulTrip trip, int most) {
        int want = most;
        for (int slot = 0; slot < access.slots() && want > 0; slot++) {
            while (want > 0 && access.stack(slot).is(trip.item())) {
                ItemStack taken = access.extract(slot, want);
                if (taken.isEmpty()) {
                    break;
                }
                want -= taken.getCount();
                trip.load(taken);
            }
        }
        access.changed();
    }

    // ------------------------------------------------------------------ a whole Dump or Supply chest

    /** What a whole Dump or Supply chest shows: only what it gives. */
    static SideAccess given(ChestTag chest, ItemAccess access) {
        SideTag part = chest.tags().getFirst();
        return SideAccess.whole(access, part::gives, part::leaves);
    }

    /**
     * How many of an item a whole chest gives of what lies in it, whether it is time to fetch them or not.
     *
     * @param counts what lies there, by kind
     */
    static int lies(ChestTag chest, Map<Item, Integer> counts, Item item) {
        int count = counts.getOrDefault(item, 0);
        if (count <= 0 || chest.out() == null || !chest.gives()) {
            return count;
        }
        SideTag part = chest.tags().getFirst();
        ItemStack stack = new ItemStack(item);
        if (!part.gives(stack)) {
            return 0;
        }
        SideAccess.Leave stays = part.leaves(stack);
        if (stays == null) {
            return count;
        }
        long left = stays.count();
        for (Map.Entry<Item, Integer> other : counts.entrySet()) {
            // What one line names is counted together, and the first kinds stay. As SideAccess does with slots; the wright that comes counts those again.
            if (other.getKey() == item || left <= 0) {
                break;
            }
            SideAccess.Leave same = part.gives(new ItemStack(other.getKey())) ? part.leaves(new ItemStack(other.getKey())) : null;
            left -= same != null && same.of().equals(stays.of()) ? other.getValue() : 0;
        }
        return (int) Math.max(0L, count - Math.max(0L, left));
    }

    // ------------------------------------------------------------------ what the tags do

    /** What one Dump or Supply tag shows of the block: only what it gives, through its own sides. */
    private static SideAccess given(ServerLevel level, ChestTag block, SideTag part) {
        return SideAccess.of(level, block.pos().pos(), part.sides()).only(stack -> part.gives(stack) && !kept(level, block, stack)).leaving(part::leaves);
    }

    /**
     * What there is to carry out of a machine or a block with tags for its sides now, by kind. What two tags both give is counted once.
     *
     * @param supply also what its Supply tags give, which stays there until something asks for it
     */
    static Map<Item, Integer> out(ServerLevel level, ChestTag block, boolean supply) {
        return out(level, block, supply, new java.util.HashMap<>());
    }

    /** @param waits is told how many of each kind must lie there before a wright comes: the least that one of the tags that give it says */
    private static Map<Item, Integer> out(ServerLevel level, ChestTag block, boolean supply, Map<Item, Integer> waits) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        for (SideTag part : block.tags()) {
            Map<Item, Integer> here = Map.of();
            if (part.role() == ChestRole.MACHINE) {
                MachineAccess.Sides sides = MachineAccess.at(level, block.pos().pos(), part.sides());
                here = sides == null ? here : MachineFeed.made(level, block.view(part), sides);
            } else if (part.role() == ChestRole.DUMP || supply && part.role() == ChestRole.SUPPLY) {
                here = given(level, block, part).given();
            }
            // The most that one of them gives, never the sum: they may give the same slot.
            here.forEach((item, count) -> {
                if (part.role() != ChestRole.MACHINE || !kept(level, block, new ItemStack(item))) {
                    out.merge(item, count, Math::max);
                    waits.merge(item, part.role() == ChestRole.SUPPLY ? 1 : part.filter().waits(new ItemStack(item)), Math::min);
                }
            });
        }
        return out;
    }

    /** What is to be carried out of the block now: of {@link #out}, the kinds of which as many lie there as the player wants to wait for. */
    static Map<Item, Integer> ripe(ServerLevel level, ChestTag block) {
        Map<Item, Integer> waits = new java.util.HashMap<>();
        Map<Item, Integer> out = out(level, block, false, waits);
        MachineFeed.only(block.pos(), MachineFeed.OWN, out.keySet());
        out.entrySet().removeIf(held -> !MachineFeed.due(block.pos(), MachineFeed.OWN, held.getKey(), held.getValue(), waits.getOrDefault(held.getKey(), 1), level.getGameTime()));
        return out;
    }

    /** What the block's own tags wait for before this is fetched. */
    static int waits(ServerLevel level, ChestTag block, Item item) {
        if (block.tags().stream().allMatch(part -> part.filter().taking().least() <= 1 && part.filter().taking().waits().isEmpty())) {
            return 1;
        }
        Map<Item, Integer> waits = new java.util.HashMap<>();
        out(level, block, true, waits);
        return waits.getOrDefault(item, 1);
    }

    /** What the block's Dump tags give now, or its Supply tags, by kind. What two of them both give is counted once. */
    static Map<Item, Integer> gives(ServerLevel level, ChestTag block, ChestRole role) {
        Map<Item, Integer> gives = new LinkedHashMap<>();
        Map<Item, Integer> waits = new java.util.HashMap<>();
        for (SideTag part : block.parts()) {
            if (part.role() == role) {
                given(level, block, part).given().forEach((item, count) -> {
                    gives.merge(item, count, Math::max);
                    waits.merge(item, part.filter().waits(new ItemStack(item)), Math::min);
                });
            }
        }
        if (role == ChestRole.DUMP) {
            // What the player lets lie until there is enough of it is let lie for a block that asks for it too.
            MachineFeed.only(block.pos(), MachineFeed.ASKED, gives.keySet());
            gives.entrySet().removeIf(held -> !MachineFeed.due(block.pos(), MachineFeed.ASKED, held.getKey(), held.getValue(), waits.get(held.getKey()), level.getGameTime()));
        }
        return gives;
    }

    static boolean supplies(ChestTag block) {
        return block.parts().stream().anyMatch(part -> part.role() == ChestRole.SUPPLY);
    }

    /** What the Supply tags of the block give, to build from. Nothing is ever put into it but what was taken from it. Null when there is none. */
    @Nullable
    static ItemAccess supply(ServerLevel level, ChestTag block) {
        int sides = 0;
        for (SideTag part : block.parts()) {
            sides |= part.role() == ChestRole.SUPPLY ? part.sides() : 0;
        }
        if (sides == 0) {
            return null;
        }
        SideAccess access = SideAccess.of(level, block.pos().pos(), sides).only(stack -> !kept(level, block, stack)
                && block.parts().stream().anyMatch(part -> part.role() == ChestRole.SUPPLY && part.gives(stack))).leaving(stack -> leaves(block, stack));
        return access.slots() == 0 ? null : access;
    }

    /** What stays of this when the block's Supply tags give it: the least that one of them leaves. */
    @Nullable
    private static SideAccess.Leave leaves(ChestTag block, ItemStack stack) {
        SideAccess.Leave least = null;
        for (SideTag part : block.parts()) {
            if (part.role() == ChestRole.SUPPLY && part.gives(stack)) {
                SideAccess.Leave leave = part.leaves(stack);
                if (leave == null) {
                    return null;
                }
                least = least == null || leave.count() < least.count() ? leave : least;
            }
        }
        return least;
    }

    /** Something this Request tag is short of, from the first place that has it. */
    @Nullable
    static HaulPlanner.Move fill(HaulRound round, ChestTag block, SideTag part) {
        for (Line line : lines(part)) {
            for (Item item : line.items(line.tag() ? SideAccess.of(round.level, block.pos().pos(), part.sides()) : null)) {
                if (round.waiting().contains(item) || !round.anywhere(item)) {
                    continue;
                }
                int room = lacks(round, block, part, item);
                HaulPlanner.Move move = room <= 0 ? null : round.bring(block, item, room);
                if (move != null) {
                    return move;
                }
            }
        }
        return null;
    }

    /**
     * How many of a line are to be brought now, or 0. As for a machine, a wright does not fly before half of it, or half a
     * stack, is used up, and then the line is filled up: {@link MachineFeed#filling}.
     */
    static int lacks(HaulRound round, ChestTag block, SideTag part, Item item) {
        MachineFeed.Room room = room(round, block, part, item);
        Line line = line(part, new ItemStack(item));
        if (line == null) {
            return 0;
        }
        int batch = Math.min(line.count(), item.getDefaultMaxStackSize());
        int lacking = line.count() - room.held() - line.incoming(round, block, item);
        return MachineFeed.filling(block.pos(), part.sides(), line.tag() ? TagKey.create(Registries.ITEM, line.id()) : item, lacking >= batch - batch / 2, room.room() <= 0) ? room.room() : 0;
    }

    /** How a Request tag takes an item that is brought now, with what is on its way counted. */
    static MachineFeed.Room room(HaulRound round, ChestTag block, SideTag part, Item item) {
        ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
        if (!asks(round.level, block, part, stack)) {
            return MachineFeed.Room.NONE;
        }
        Line line = line(part, stack);
        SideAccess access = SideAccess.of(round.level, block.pos().pos(), part.sides());
        int held = (int) Math.min(Integer.MAX_VALUE, line.held(access));
        int fits = access.room(round.level, block.pos().pos(), stack, round.book.incoming(block.pos()));
        return new MachineFeed.Room(true, held, Math.max(0, Math.min(line.count() - held - line.incoming(round, block, item), fits - round.book.incoming(block.pos(), item))));
    }

    /**
     * Whether a wright may carry the item from one tagged block to another, as they are tagged now.
     *
     * @param to null for the digital storage, which takes what a Storage chest does
     */
    static boolean carries(ServerLevel level, ChestTag from, @Nullable ChestTag to, Item item) {
        if (to != null && from.pos().equals(to.pos())) {
            return false;
        }
        if (to == null) {
            return from.tags().stream().anyMatch(part -> HaulRules.carries(part.role(), ChestRole.STORAGE));
        }
        ItemStack stack = new ItemStack(item);
        for (SideTag into : to.tags()) {
            // A block with one tag is asked by its role alone, as it always was: what it takes is seen to when the items come.
            if (to.sided() && !(into.role() == ChestRole.MACHINE ? MachineFeed.names(level, to.view(into), MachineAccess.at(level, to.pos().pos(), into.sides()), stack)
                    : asks(level, to, into, stack))) {
                continue;
            }
            if (from.tags().stream().anyMatch(out -> HaulRules.carries(out.role(), into.role()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Takes what the trip was sent for out of a machine or a block with tags for its sides.
     *
     * @param supply what a Supply tag gives may go too: a Request or one of the player's own routes asked for it
     */
    static void take(ServerLevel level, ChestTag block, HaulTrip trip, int most, boolean supply) {
        for (SideTag part : block.tags()) {
            int want = most - trip.carried();
            if (want <= 0) {
                return;
            }
            if (part.role() == ChestRole.MACHINE) {
                MachineFeed.take(level, block.view(part), part.sides(), trip, want, stack -> kept(level, block, stack));
            } else if (part.role() == ChestRole.DUMP || supply && part.role() == ChestRole.SUPPLY) {
                take(given(level, block, part), trip, want);
            }
        }
    }

    /** Puts what the trip carries in where the tags of the block ask for it. The rest stays cargo. */
    static void put(ServerLevel level, ChestTag block, HaulTrip trip, int most) {
        StorageLedger ledger = StorageLedger.get(level.getServer());
        for (SideTag part : block.tags()) {
            if (ledger.stopped(block.pos())) {
                return;
            }
            if (part.role() == ChestRole.MACHINE) {
                MachineFeed.put(level, block.view(part), part.sides(), trip, most);
            } else if (part.role() == ChestRole.REQUEST) {
                put(level, ledger, block, part, trip, most);
            }
        }
    }

    private static void put(ServerLevel level, StorageLedger ledger, ChestTag block, SideTag part, HaulTrip trip, int most) {
        BlockPos pos = block.pos().pos();
        SideAccess access = SideAccess.of(level, pos, part.sides());
        for (Iterator<ItemStack> cargo = trip.cargo().iterator(); cargo.hasNext();) {
            ItemStack stack = cargo.next();
            Line line = line(part, stack);
            for (SideAccess.Face face : line == null ? List.<SideAccess.Face>of() : access.ways(level, pos, stack)) {
                long lacks = stack.isEmpty() ? 0L : Math.min(line.count() - line.held(access), most - access.count(stack.getItem()));
                if (lacks <= 0) {
                    continue;
                }
                int fits = Math.min((int) Math.min(lacks, stack.getCount()), MachineAccess.takes(face.access(), stack));
                if (!MachineFeed.load(ledger, block.pos(), face.access(), stack, fits)) {
                    return;
                }
            }
            if (stack.isEmpty()) {
                cargo.remove();
            }
        }
    }

    /** A sentence's worth of why one of the block's tags is not served, for {@link StorageWaits}. */
    record Stuck(WaitReason reason, Item item) {
    }

    /** Whether there is anything to do with the block: something to carry out, or a line that is short. */
    static boolean work(HaulRound round, ChestTag block) {
        return !ripe(round.level, block).isEmpty() || !clash(round.level, block).isEmpty() || refused(round.level, block) != null
                || block.parts().stream().anyMatch(part -> lines(round, block, part).size() > 0);
    }

    /**
     * The first thing a tag of the block is told to bring in that none of the tag's sides takes, or null when each has a way in.
     * Of an item tag it is enough that something in it has one.
     */
    @Nullable
    static Item refused(ServerLevel level, ChestTag block) {
        for (SideTag part : block.tags()) {
            if (part.role() == ChestRole.REQUEST) {
                SideAccess access = SideAccess.of(level, block.pos().pos(), part.sides());
                for (Line line : lines(part)) {
                    List<Item> items = line.items(null);
                    if (!items.isEmpty() && items.stream().noneMatch(item -> !access.ways(level, block.pos().pos(), new ItemStack(item)).isEmpty())) {
                        return items.getFirst();
                    }
                }
            } else if (part.role() == ChestRole.MACHINE) {
                Item item = MachineFeed.refused(level, block.view(part), MachineAccess.at(level, block.pos().pos(), part.sides()));
                if (item != null) {
                    return item;
                }
            }
        }
        return null;
    }

    /** What a Request tag is short of now. Of an item tag, those in it that somewhere has, or the first when nowhere has any. */
    private static List<Item> lines(HaulRound round, ChestTag block, SideTag part) {
        List<Item> lacking = new java.util.ArrayList<>();
        for (Line line : lines(part)) {
            List<Item> items = line.items(null);
            List<Item> some = line.tag() ? items.stream().filter(round::anywhere).toList() : items;
            (some.isEmpty() && !items.isEmpty() ? items.subList(0, 1) : some).stream().filter(item -> lacks(round, block, part, item) > 0).forEach(lacking::add);
        }
        return lacking;
    }

    /** What lies where a Dump tag of the block would take it out, and stays because another of its tags brings it in. */
    private static List<Item> clash(ServerLevel level, ChestTag block) {
        List<Item> clash = new java.util.ArrayList<>();
        for (SideTag part : block.parts()) {
            if (part.role() == ChestRole.DUMP) {
                // Only what the tag itself names: a furnace's fuel slot is seen from below too, and nobody wants that out.
                SideAccess.of(level, block.pos().pos(), part.sides()).only(stack -> part.gives(stack) && kept(level, block, stack)).leaving(part::leaves).given().keySet().forEach(clash::add);
            }
        }
        return clash;
    }

    /**
     * Why one of the block's tags is not served, the first there is. Each tag is asked by itself: a furnace that gets its ore
     * and no coal does nothing, and the player is told of the coal.
     */
    @Nullable
    static Stuck stuck(HaulRound round, ChestTag block) {
        Item refused = refused(round.level, block);
        if (refused != null) {
            return new Stuck(WaitReason.NO_SIDE, refused);
        }
        for (SideTag part : block.parts()) {
            List<Item> lines = lines(round, block, part);
            if (!lines.isEmpty() && lines.stream().allMatch(item -> round.bring(block, item, 1) == null)) {
                return new Stuck(WaitReason.NO_STOCK, lines.getFirst());
            }
        }
        for (Item item : ripe(round.level, block).keySet()) {
            if (round.target(item, java.util.Set.of(block.pos()), null, block.pos(), true) == null && !MachineFeed.wanted(round, item)) {
                return new Stuck(WaitReason.NO_ROOM, item);
            }
        }
        List<Item> clash = clash(round.level, block);
        return clash.isEmpty() ? null : new Stuck(WaitReason.SAME_BLOCK, clash.getFirst());
    }
}
