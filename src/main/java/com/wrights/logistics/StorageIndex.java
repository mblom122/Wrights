package com.wrights.logistics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;

import com.wrights.WrightsConfig;

/**
 * What every tagged chest held when it was last looked at. A few chests are looked at each tick, in turn,
 * and a chest is looked at again right after a wright has touched it. A chest in a chunk that is not loaded
 * is never opened: it keeps its last count and is marked as out of reach.
 * The index is a guide for planning. Whoever moves items checks the chest itself.
 */
public final class StorageIndex {
    /**
     * @param counts     items in the chest, by kind, whatever their components
     * @param roomInStacks room left in stacks that are not full, by kind, for plain items
     * @param emptySlots slots with nothing in them
     * @param reachable  the chest was loaded and could be opened when it was last looked at
     */
    public record Entry(Map<Item, Integer> counts, Map<Item, Integer> roomInStacks, int emptySlots, int slots, boolean reachable, int stacks) {
        static final Entry UNSEEN = new Entry(Map.of(), Map.of(), 0, 0, false, 1);

        /** A storage whose slots hold one stack each, as all but the mod's own chests with a Stack Upgrade do. */
        public Entry(Map<Item, Integer> counts, Map<Item, Integer> roomInStacks, int emptySlots, int slots, boolean reachable) {
            this(counts, roomInStacks, emptySlots, slots, reachable, 1);
        }

        public int count(Item item) {
            return counts.getOrDefault(item, 0);
        }

        /** About how many more of a plain item fit. */
        public long room(Item item) {
            return roomInStacks.getOrDefault(item, 0) + (long) emptySlots * item.getDefaultMaxStackSize() * Math.max(1, stacks);
        }

        Entry outOfReach() {
            return reachable ? new Entry(counts, roomInStacks, emptySlots, slots, false, stacks) : this;
        }
    }

    /** Several slots of a bulk store can hold more than the index can represent. */
    static int addCounts(int total, int count) {
        return (int) Math.min(Integer.MAX_VALUE, (long) total + count);
    }

    private static final Map<GlobalPos, Entry> ENTRIES = new HashMap<>();
    /** When each chest was last opened to look at it. */
    private static final Map<GlobalPos, Long> LOOKED = new HashMap<>();
    /** So long a chest that was full is taken to be full still. */
    private static final int FRESH_TICKS = 100;
    /** The same for one that had none of an item somebody asks for. */
    private static final int AGAIN_TICKS = 20;
    private static final List<GlobalPos> ROUND = new ArrayList<>();
    private static int roundVersion = -1;
    private static int cursor;

    private StorageIndex() {
    }

    /** Drops the cache so a world opened later in the same session starts clean. */
    public static void reset() {
        ENTRIES.clear();
        LOOKED.clear();
        StorageWaits.reset();
        ROUND.clear();
        roundVersion = -1;
        cursor = 0;
    }

    /** The last look at a chest. Never null: a chest not looked at yet is empty and out of reach. */
    public static Entry of(GlobalPos pos) {
        return ENTRIES.getOrDefault(pos, Entry.UNSEEN);
    }

    /**
     * Whether nothing of this stack fits in the chest. A chest that was full a moment ago is not opened again to find out,
     * so that a net with hundreds of full chests costs little for each block that is dug.
     */
    static boolean full(MinecraftServer server, StorageLedger ledger, GlobalPos pos, ItemStack stack) {
        if (hasRoom(of(pos), stack)) {
            return false;
        }
        ServerLevel level = server.getLevel(pos.dimension());
        long ago = level == null ? -1L : level.getGameTime() - LOOKED.getOrDefault(pos, Long.MIN_VALUE / 2);
        if (ago < 0L || ago >= FRESH_TICKS) {
            look(server, ledger, pos);
        }
        return !hasRoom(of(pos), stack);
    }

    /** Whether none of this lies in the chest. One that had none is looked at again after a second, as somebody may have put some in since. */
    static boolean none(MinecraftServer server, StorageLedger ledger, GlobalPos pos, Item item) {
        if (!of(pos).reachable() || of(pos).count(item) > 0) {
            return false;
        }
        ServerLevel level = server.getLevel(pos.dimension());
        long ago = level == null ? -1L : level.getGameTime() - LOOKED.getOrDefault(pos, Long.MIN_VALUE / 2);
        if (ago < 0L || ago >= AGAIN_TICKS) {
            look(server, ledger, pos);
        }
        return of(pos).reachable() && of(pos).count(item) == 0;
    }

    /** What is not known counts as room: the chest is asked itself. */
    private static boolean hasRoom(Entry seen, ItemStack stack) {
        // Room on stacks is only counted for plain items.
        return !seen.reachable() || seen.room(stack.getItem()) > 0L || !stack.isComponentsPatchEmpty() && seen.count(stack.getItem()) > 0;
    }

    /** Looks at the next few chests. Called once a tick. */
    public static void tick(MinecraftServer server) {
        StorageLedger ledger = StorageLedger.get(server);
        if (roundVersion != ledger.version()) {
            ROUND.clear();
            for (ChestTag chest : ledger.all()) {
                ROUND.add(chest.pos());
            }
            Set<GlobalPos> tagged = new java.util.HashSet<>(ROUND);
            ENTRIES.keySet().retainAll(tagged);
            LOOKED.keySet().retainAll(tagged);
            StorageWaits.retain(tagged);
            roundVersion = ledger.version();
        }
        int scans = Math.min(ROUND.size(), WrightsConfig.logisticsScansPerTick());
        for (int i = 0; i < scans; i++) {
            if (roundVersion != ledger.version() || ROUND.isEmpty()) {
                // A look removed or moved a tag. The list is rebuilt next tick.
                return;
            }
            cursor = cursor >= ROUND.size() ? 0 : cursor;
            look(server, ledger, ROUND.get(cursor++));
        }
    }

    /**
     * Looks at one chest now. Returns the tag as it is afterwards, which is null when the chest is gone,
     * and may sit at another position when a double chest lost or gained a half.
     */
    public static ChestTag look(MinecraftServer server, StorageLedger ledger, GlobalPos pos) {
        ChestTag chest = ledger.tag(pos);
        if (chest == null) {
            ENTRIES.remove(pos);
            return null;
        }
        ServerLevel level = server.getLevel(pos.dimension());
        if (level == null || !ChestSpots.loaded(level, pos.pos())) {
            ENTRIES.put(pos, of(pos).outOfReach());
            // Nothing is known of it out there, so nothing is said of it.
            StorageWaits.forget(pos);
            return chest;
        }
        ItemAccess access = ItemAccess.anySide(level, pos.pos());
        if (access == null) {
            return missing(server, ledger, level, chest);
        }
        chest = settle(ledger, level, chest);
        if (chest == null) {
            return null;
        }
        chest = StorageNets.rehome(server, ledger, level, chest);
        Map<Item, Integer> counts = new HashMap<>();
        Map<Item, Integer> room = new HashMap<>();
        Set<ResourceLocation> seen = new LinkedHashSet<>();
        int empty = 0;
        // A row that research has not opened is no room: it counts as a slot only while something lies in it.
        int slots = 0;
        for (int slot = 0; slot < access.slots(); slot++) {
            ItemStack stack = access.stack(slot);
            boolean open = access.open(slot);
            if (stack.isEmpty()) {
                if (open) {
                    empty++;
                    slots++;
                }
                continue;
            }
            slots++;
            counts.merge(stack.getItem(), stack.getCount(), StorageIndex::addCounts);
            // The storage's own limit for the slot, which can be less than the item's stack size.
            int limit = access.limit(slot, stack);
            if (open && stack.isComponentsPatchEmpty() && stack.getCount() < limit) {
                room.merge(stack.getItem(), limit - stack.getCount(), StorageIndex::addCounts);
            }
            seen.add(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }
        Entry entry = new Entry(counts, room, empty, slots, true, access.stacks());
        ENTRIES.put(chest.pos(), entry);
        LOOKED.put(chest.pos(), level.getGameTime());
        ChestFilter learned = chest.filter().learn(seen);
        if (learned != chest.filter()) {
            chest = chest.withFilter(learned);
            ledger.put(chest);
        }
        StorageWaits.note(server, ledger, level, chest, entry);
        return chest;
    }

    /** The block at the tag holds no items any more. */
    private static ChestTag missing(MinecraftServer server, StorageLedger ledger, ServerLevel level, ChestTag chest) {
        GlobalPos pos = chest.pos();
        if (level.getBlockState(pos.pos()).getBlock() instanceof ChestBlock) {
            // A chest that cannot be opened right now, under a block or a cat. It keeps its tag.
            ENTRIES.put(pos, of(pos).outOfReach());
            StorageWaits.note(server, ledger, level, chest, of(pos));
            return chest;
        }
        ENTRIES.remove(pos);
        boolean portless = ledger.portless().contains(pos);
        ledger.remove(pos);
        BlockPos other = chest.other();
        if (other != null && level.isLoaded(other) && ItemAccess.at(level, other) != null) {
            // Half of a double chest was broken. The half that is left keeps the tag.
            GlobalPos moved = GlobalPos.of(pos.dimension(), other);
            if (ledger.tag(moved) == null) {
                ledger.put(chest.at(moved, null));
                ledger.portless(moved, portless);
                ledger.routes().chestMoved(pos, moved);
                StorageNets.halfGone(server, ledger, pos, moved);
                return look(server, ledger, moved);
            }
        }
        return null;
    }

    /** Keeps the tag on the right half after a chest was joined to another or split. */
    private static ChestTag settle(StorageLedger ledger, ServerLevel level, ChestTag chest) {
        BlockPos partner = ChestSpots.partner(level, chest.pos().pos());
        BlockPos normal = ChestSpots.normal(chest.pos().pos(), partner);
        if (normal.equals(chest.pos().pos())) {
            if (!java.util.Objects.equals(partner, chest.other())) {
                BlockPos before = chest.other();
                chest = chest.at(chest.pos(), partner);
                ledger.put(chest);
                if (before != null && level.isLoaded(before) && ItemAccess.at(level, before) == null && !(level.getBlockState(before).getBlock() instanceof ChestBlock)) {
                    StorageNets.halfGone(level.getServer(), ledger, GlobalPos.of(chest.pos().dimension(), before), chest.pos());
                }
            }
            return chest;
        }
        GlobalPos moved = GlobalPos.of(chest.pos().dimension(), normal);
        ENTRIES.remove(chest.pos());
        boolean portless = ledger.portless().contains(chest.pos());
        ledger.remove(chest.pos());
        ledger.routes().chestMoved(chest.pos(), moved);
        if (ledger.tag(moved) != null) {
            // Two tagged chests became one. The tag on the kept half stays.
            return null;
        }
        chest = chest.at(moved, chest.pos().pos());
        ledger.put(chest);
        ledger.portless(moved, portless);
        return chest;
    }
}
