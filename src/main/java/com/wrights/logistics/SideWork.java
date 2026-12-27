package com.wrights.logistics;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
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

    /** How many of the item this Request tag asks for, of those a wright may bring it. */
    private static int lines(SideTag part, Item item) {
        return part.filter().wanted(BuiltInRegistries.ITEM.getKey(item));
    }

    /** Whether the tag asks for this and one of its sides may be given it. */
    static boolean asks(ServerLevel level, ChestTag block, SideTag part, ItemStack stack) {
        return part.role() == ChestRole.REQUEST && lines(part, stack.getItem()) > 0
                && SideAccess.of(level, block.pos().pos(), part.sides()).faces().stream().anyMatch(face -> MachineAccess.lets(level, block.pos().pos(), face.side(), stack));
    }

    /** Whether any Request tag of the block asks for this item. */
    static boolean asked(ServerLevel level, ChestTag block, Item item) {
        return block.parts().stream().anyMatch(part -> asks(level, block, part, new ItemStack(item)));
    }

    /** Whether a tag of the block brings this in, so that none takes it out. Always false for a block with one tag. */
    static boolean kept(ServerLevel level, ChestTag block, ItemStack stack) {
        for (SideTag part : block.parts()) {
            if (part.role() == ChestRole.REQUEST ? lines(part, stack.getItem()) > 0 : part.role() == ChestRole.MACHINE
                    && MachineFeed.names(level, block.view(part), MachineAccess.at(level, block.pos().pos(), part.sides()), stack)) {
                return true;
            }
        }
        return false;
    }

    /** What one Dump or Supply tag shows of the block: only what it gives, through its own sides. */
    private static SideAccess given(ServerLevel level, ChestTag block, SideTag part) {
        return SideAccess.of(level, block.pos().pos(), part.sides()).only(stack -> part.gives(stack) && !kept(level, block, stack));
    }

    /**
     * What there is to carry out of a machine or a block with tags for its sides now, by kind. What two tags both give is counted once.
     *
     * @param supply also what its Supply tags give, which stays there until something asks for it
     */
    static Map<Item, Integer> out(ServerLevel level, ChestTag block, boolean supply) {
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
                }
            });
        }
        return out;
    }

    /** How many of the item a Supply tag of the block gives now. */
    static int supplied(ServerLevel level, ChestTag block, Item item) {
        return gives(level, block, item, ChestRole.SUPPLY);
    }

    /** How many of the item a Dump tag of the block gives now. */
    static int dumped(ServerLevel level, ChestTag block, Item item) {
        return gives(level, block, item, ChestRole.DUMP);
    }

    private static int gives(ServerLevel level, ChestTag block, Item item, ChestRole role) {
        int most = 0;
        for (SideTag part : block.parts()) {
            most = part.role() == role ? Math.max(most, given(level, block, part).given().getOrDefault(item, 0)) : most;
        }
        return most;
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
                && block.parts().stream().anyMatch(part -> part.role() == ChestRole.SUPPLY && part.gives(stack)));
        return access.slots() == 0 ? null : access;
    }

    /** Something this Request tag is short of, from the first place that has it. */
    @Nullable
    static HaulPlanner.Move fill(HaulRound round, ChestTag block, SideTag part) {
        for (ResourceLocation id : part.filter().wanted().keySet()) {
            Item item = BuiltInRegistries.ITEM.get(id);
            if (item == Items.AIR || round.waiting().contains(item)) {
                continue;
            }
            int room = lacks(round, block, part, item);
            HaulPlanner.Move move = room <= 0 ? null : round.bring(block, item, room);
            if (move != null) {
                return move;
            }
        }
        return null;
    }

    /** How many of a line are to be brought now, or 0. As for a machine, a wright does not fly before half of it, or half a stack, is used up. */
    static int lacks(HaulRound round, ChestTag block, SideTag part, Item item) {
        MachineFeed.Room room = room(round, block, part, item);
        int batch = Math.min(lines(part, item), item.getDefaultMaxStackSize());
        int lacking = lines(part, item) - room.held() - round.book.incoming(block.pos(), item);
        return lacking >= batch - batch / 2 ? room.room() : 0;
    }

    /** How a Request tag takes an item that is brought now, with what is on its way counted. */
    static MachineFeed.Room room(HaulRound round, ChestTag block, SideTag part, Item item) {
        ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
        if (!asks(round.level, block, part, stack)) {
            return MachineFeed.Room.NONE;
        }
        SideAccess access = SideAccess.of(round.level, block.pos().pos(), part.sides());
        int held = (int) Math.min(Integer.MAX_VALUE, access.count(item));
        int fits = access.room(round.level, block.pos().pos(), stack, round.book.incoming(block.pos()));
        return new MachineFeed.Room(true, held, Math.max(0, Math.min(lines(part, item) - held, fits) - round.book.incoming(block.pos(), item)));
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
                SideAccess access = given(level, block, part);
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
            for (SideAccess.Face face : access.faces()) {
                long lacks = Math.min(most, lines(part, stack.getItem())) - access.count(stack.getItem());
                if (lacks <= 0 || stack.isEmpty() || !MachineAccess.lets(level, pos, face.side(), stack)) {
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
        return !out(round.level, block, false).isEmpty() || !clash(round.level, block).isEmpty()
                || block.parts().stream().anyMatch(part -> lines(round, block, part).size() > 0);
    }

    private static List<Item> lines(HaulRound round, ChestTag block, SideTag part) {
        return part.role() != ChestRole.REQUEST ? List.of() : part.filter().wanted().keySet().stream().map(BuiltInRegistries.ITEM::get)
                .filter(item -> item != Items.AIR && lacks(round, block, part, item) > 0).toList();
    }

    /** What lies where a Dump tag of the block would take it out, and stays because another of its tags brings it in. */
    private static List<Item> clash(ServerLevel level, ChestTag block) {
        List<Item> clash = new java.util.ArrayList<>();
        for (SideTag part : block.parts()) {
            if (part.role() == ChestRole.DUMP) {
                // Only what the tag itself names: a furnace's fuel slot is seen from below too, and nobody wants that out.
                SideAccess.of(level, block.pos().pos(), part.sides()).only(stack -> part.gives(stack) && kept(level, block, stack)).given().keySet().forEach(clash::add);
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
        for (SideTag part : block.parts()) {
            List<Item> lines = lines(round, block, part);
            if (!lines.isEmpty() && lines.stream().allMatch(item -> round.bring(block, item, 1) == null)) {
                return new Stuck(WaitReason.NO_STOCK, lines.getFirst());
            }
        }
        Map<Item, Integer> out = out(round.level, block, false);
        for (Item item : out.keySet()) {
            if (round.target(item, java.util.Set.of(block.pos()), null, block.pos(), true) == null && !MachineFeed.wanted(round, item)) {
                return new Stuck(WaitReason.NO_ROOM, item);
            }
        }
        List<Item> clash = clash(round.level, block);
        return clash.isEmpty() ? null : new Stuck(WaitReason.SAME_BLOCK, clash.getFirst());
    }
}
