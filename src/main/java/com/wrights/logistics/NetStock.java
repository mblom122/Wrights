package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.drone.PortWake;

/**
 * A storage net as a job sees it: what a build may take, and where what a wright digs up is put.
 * Both happen at once, without a flight, and both open the real chests, never the index.
 */
public final class NetStock {
    /** So long something waits for a chest that is being woken. Then it goes to the next one. */
    static final int WAIT_TICKS = 200;

    private NetStock() {
    }

    /**
     * Everything a build may take from: {@code first}, the old bound chest, and after it the supply and
     * storage chests of the net. A build never takes from a dump or a request chest.
     *
     * @param first    the bound chest, or null when there is none
     * @param firstPos where it stands, so its own tag is not counted a second time
     * @return {@code first} itself when the net adds nothing
     */
    @Nullable
    public static ItemAccess forBuild(MinecraftServer server, StorageNet net, @Nullable ItemAccess first, @Nullable GlobalPos firstPos) {
        return forBuild(server, net, first, firstPos, null);
    }

    /** @param only when given, chests that held none of these when they were last looked at are left out: quicker, and not all there is */
    @Nullable
    static ItemAccess forBuild(MinecraftServer server, StorageNet net, @Nullable ItemAccess first, @Nullable GlobalPos firstPos,
            @Nullable java.util.Collection<net.minecraft.world.item.Item> only) {
        List<ChestTag> chests = feeding(net, firstPos);
        if (only != null) {
            chests.removeIf(chest -> {
                StorageIndex.Entry seen = StorageIndex.of(chest.pos());
                return seen.reachable() && only.stream().noneMatch(item -> seen.count(item) > 0);
            });
        }
        if (chests.isEmpty()) {
            return first;
        }
        // Supply chests are there for building, so they go before storage. Then the higher priority, then the nearest.
        chests.sort(Comparator.<ChestTag>comparingInt(chest -> chest.role() == ChestRole.STORAGE ? 1 : 0)
                .thenComparing(Comparator.comparingInt(ChestTag::priority).reversed()).thenComparingDouble(chest -> away(net, chest)));
        List<ItemAccess> parts = new ArrayList<>();
        if (first != null) {
            parts.add(first);
        }
        for (ChestTag chest : chests) {
            ItemAccess access = open(server, chest.pos());
            if (access != null) {
                parts.add(access);
            }
        }
        if (parts.isEmpty()) {
            return null;
        }
        return parts.size() == 1 && first != null ? first : ItemAccess.join(parts, first != null);
    }

    /** The supply and storage chests of the net besides the bound chest, and the blocks with a Supply tag for some of their sides, in no order. */
    public static List<ChestTag> feeding(StorageNet net, @Nullable GlobalPos firstPos) {
        List<ChestTag> chests = new ArrayList<>();
        if (WrightsConfig.chestSorting()) {
            for (ChestTag chest : net.chests()) {
                if ((HaulRules.feedsBuilds(chest.role()) || SideWork.supplies(chest)) && !stands(chest, firstPos)) {
                    chests.add(chest);
                }
            }
        }
        return chests;
    }

    /** How far a chest is from the port of its net, squared. No chest is nearer than another to a player's own net. */
    private static double away(StorageNet net, ChestTag chest) {
        GlobalPos port = net.key().port();
        return port == null ? 0.0D : chest.pos().pos().distSqr(port.pos());
    }

    /** Whether there is a chest to build from besides the bound one: OK, AWAY when there are only some in chunks that are not loaded, or NO_CHEST. */
    static PortStorage.Problem found(MinecraftServer server, StorageNet net, @Nullable GlobalPos firstPos) {
        PortStorage.Problem found = PortStorage.Problem.NO_CHEST;
        for (ChestTag chest : feeding(net, firstPos)) {
            if (open(server, chest.pos()) != null) {
                return PortStorage.Problem.OK;
            }
            found = away(server, chest) ? PortStorage.Problem.AWAY : found;
        }
        return found;
    }

    private static boolean away(MinecraftServer server, ChestTag chest) {
        ServerLevel level = server.getLevel(chest.pos().dimension());
        return level != null && !ChestSpots.loaded(level, chest.pos().pos());
    }

    /** Whether a storage chest that takes this is in a chunk that is not loaded, and had room for it or has not been looked at. */
    static boolean awayWithRoom(MinecraftServer server, StorageNet net, ItemStack stack) {
        for (ChestTag chest : net.withRole(ChestRole.STORAGE)) {
            if (WrightsConfig.chestSorting() && away(server, chest) && chest.filter().matches(stack) && mayHold(chest, stack)) {
                return true;
            }
        }
        return false;
    }

    /** The chunk of a storage chest can be woken by itself. Not for a double chest that lies in two chunks. */
    static boolean wakes(ChestTag chest) {
        return chest.role() == ChestRole.STORAGE && (chest.other() == null || new net.minecraft.world.level.ChunkPos(chest.other()).equals(new net.minecraft.world.level.ChunkPos(chest.pos().pos())));
    }

    /**
     * Whether what is brought has to wait for a storage chest in a chunk that is not loaded. Such a chest is asked for when it is
     * to be filled before every other one that takes the item and has room. It is not waited for long: then the next one is used.
     */
    public static boolean waits(MinecraftServer server, @Nullable java.util.UUID owner, StorageNet net, List<ItemStack> stacks) {
        if (!WrightsConfig.chestSorting() || !PortWake.may(server, owner)) {
            return false;
        }
        StorageLedger ledger = StorageLedger.get(server);
        List<ChestTag> asleep = new ArrayList<>();
        List<ChestTag> awake = new ArrayList<>();
        for (ChestTag chest : net.withRole(ChestRole.STORAGE)) {
            ServerLevel level = server.getLevel(chest.pos().dimension());
            if (level == null || stacks.stream().noneMatch(chest.filter()::matches)) {
                continue;
            }
            if (PortWake.here(level, chest.pos().pos())) {
                awake.add(chest);
                if (PortWake.use(level, chest.pos().pos()) && !StorageIndex.of(chest.pos()).reachable()) {
                    // Just woken. If it is full it is not woken again for nothing.
                    StorageIndex.look(server, ledger, chest.pos());
                }
            } else if (wakes(chest) && PortWake.may(level, owner, chest.pos().pos())) {
                asleep.add(chest);
            }
        }
        for (ItemStack stack : asleep.isEmpty() ? List.<ItemStack>of() : stacks) {
            int most = awake.stream().filter(chest -> chest.filter().matches(stack) && !StorageIndex.full(server, ledger, chest.pos(), stack))
                    .mapToInt(ChestTag::priority).max().orElse(Integer.MIN_VALUE);
            ChestTag first = stack.isEmpty() ? null : asleep.stream().filter(chest -> (chest.priority() > most || most == Integer.MIN_VALUE) && chest.filter().matches(stack) && mayHold(chest, stack))
                    .min(Comparator.comparingInt(ChestTag::priority).reversed().thenComparingDouble(chest -> away(net, chest))).orElse(null);
            if (first == null) {
                continue;
            }
            ServerLevel level = server.getLevel(first.pos().dimension());
            PortWake.Answer answer = PortWake.ask(level, owner, first.pos().pos());
            if (answer == PortWake.Answer.LOADING || answer == PortWake.Answer.IN_LINE) {
                if (PortWake.waited(level, first.pos().pos()) <= WAIT_TICKS) {
                    return true;
                }
                PortWake.giveUp(level, first.pos().pos());
            }
        }
        return false;
    }

    /** It had room when it was last looked at, or nobody has looked yet. */
    static boolean mayHold(ChestTag chest, ItemStack stack) {
        StorageIndex.Entry seen = StorageIndex.of(chest.pos());
        return seen.slots() == 0 || seen.room(stack.getItem()) > 0L;
    }

    private static boolean stands(ChestTag chest, @Nullable GlobalPos pos) {
        return pos != null && chest.standsAt(pos);
    }

    /** The chest behind a tag, when its chunk is loaded and it can be opened. Never loads a chunk. */
    @Nullable
    static ItemAccess open(MinecraftServer server, GlobalPos pos) {
        ServerLevel level = server.getLevel(pos.dimension());
        if (level == null || !ChestSpots.loaded(level, pos.pos())) {
            return null;
        }
        ChestTag tag = StorageLedger.get(server).tag(pos);
        if (tag != null && tag.sided()) {
            // Only what its Supply tags give.
            return SideWork.supply(level, tag);
        }
        ItemAccess access = ItemAccess.at(level, pos.pos());
        return access != null && tag != null && tag.role() == ChestRole.SUPPLY && tag.out() != null ? SideWork.given(tag, access) : access;
    }

    /**
     * Puts a stack into the net the way a wright would deliver it: a request chest that is short of the item, then
     * storage as {@link HaulRules#targetOrder} says, the highest priority first wherever the chest stands.
     *
     * <p>A chest is opened when its turn comes, and one that was full a moment ago is passed over: see {@link StorageIndex#full}.
     *
     * @return what no chest took; use that, not {@code stack}
     */
    public static ItemStack sortIn(MinecraftServer server, StorageNet net, ItemStack stack) {
        return sortIn(server, net, stack, chest -> away(net, chest), null, (chest, count) -> { });
    }

    /**
     * The same for one who does not stand at a port.
     *
     * @param away how far a chest is
     * @param book when given, room that wrights on their way have been promised is left for them, so that none flies there for nothing
     * @param went told of each chest that took some, and how many
     */
    static ItemStack sortIn(MinecraftServer server, StorageNet net, ItemStack stack, java.util.function.ToDoubleFunction<ChestTag> away, @Nullable Reservation.Book book,
            java.util.function.ObjIntConsumer<ChestTag> went) {
        return sortIn(server, net, stack, away, book, went, null, false);
    }

    /**
     * @param only when given, no other chest than this is used
     * @param dry  nothing is put in: {@code went} is told what would be
     */
    static ItemStack sortIn(MinecraftServer server, StorageNet net, ItemStack stack, java.util.function.ToDoubleFunction<ChestTag> away, @Nullable Reservation.Book book,
            java.util.function.ObjIntConsumer<ChestTag> went, @Nullable GlobalPos only, boolean dry) {
        if (!WrightsConfig.chestSorting() || net.isEmpty() || stack.isEmpty()) {
            return stack;
        }
        record Place(ChestTag chest, int rank) {
        }
        StorageLedger ledger = StorageLedger.get(server);
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        List<Place> places = new ArrayList<>();
        for (ChestTag chest : net.chests()) {
            if (chest.role() != ChestRole.REQUEST && chest.role() != ChestRole.STORAGE || only != null && !only.equals(chest.pos())) {
                continue;
            }
            boolean request = chest.role() == ChestRole.REQUEST;
            ChestFilter.Match match = !request ? chest.filter().match(stack) : chest.filter().wanted(id) > 0 ? ChestFilter.Match.EXACT : ChestFilter.Match.NONE;
            if (!match.taken() || StorageIndex.full(server, ledger, chest.pos(), stack)) {
                continue;
            }
            StorageIndex.Entry seen = StorageIndex.of(chest.pos());
            boolean holds = seen.count(stack.getItem()) > 0;
            if (!seen.reachable() && match == ChestFilter.Match.ANY) {
                // Not looked at yet.
                ItemAccess access = open(server, chest.pos());
                holds = access != null && access.count(stack.getItem()) > 0L;
            }
            // How much a request chest lacks is counted when it is opened.
            places.add(new Place(chest, HaulRules.targetRank(chest.role(), match, holds, 1)));
        }
        places.sort(HaulRules.targetOrder(Place::rank, place -> place.chest().priority(), place -> away.applyAsDouble(place.chest())));
        ItemStack left = stack;
        for (Place place : places) {
            if (left.isEmpty()) {
                break;
            }
            ItemAccess access = open(server, place.chest().pos());
            if (access == null) {
                continue;
            }
            int offered = left.getCount();
            if (place.chest().role() == ChestRole.REQUEST) {
                int coming = book == null ? 0 : book.incoming(place.chest().pos(), stack.getItem());
                offered = (int) Math.min(offered, Math.max(0L, place.chest().filter().wanted(id) - access.count(stack.getItem()) - coming));
            }
            if (book != null && !book.incoming(place.chest().pos()).isEmpty()) {
                StorageIndex.look(server, ledger, place.chest().pos());
                offered = (int) Math.min(offered, Math.max(0L, book.room(place.chest().pos(), StorageIndex.of(place.chest().pos()), stack.getItem())));
            }
            ItemStack rest = offered <= 0 ? ItemStack.EMPTY : dry ? without(access, left.copyWithCount(offered)) : access.insert(left.copyWithCount(offered));
            if (rest.getCount() < offered) {
                left.shrink(offered - rest.getCount());
                went.accept(place.chest(), offered - rest.getCount());
                if (dry) {
                    continue;
                }
                access.changed();
                // Keeps the index right for the wrights that haul, and lets a remembering chest learn the item.
                StorageIndex.look(server, ledger, place.chest().pos());
            }
        }
        return left;
    }

    /** What of the stack the storage would not take. Nothing is put in it. The stack is used up. */
    static ItemStack without(ItemAccess access, ItemStack stack) {
        pour(access, each -> true, List.of(stack));
        return stack;
    }

    /** Takes off {@code need} what the storage chests of the net have room for. Nothing is put in them. */
    public static void pour(MinecraftServer server, StorageNet net, List<ItemStack> need) {
        if (!WrightsConfig.chestSorting()) {
            return;
        }
        StorageLedger ledger = StorageLedger.get(server);
        for (ChestTag chest : net.withRole(ChestRole.STORAGE)) {
            if (need.stream().allMatch(ItemStack::isEmpty)) {
                return;
            }
            if (need.stream().anyMatch(each -> !each.isEmpty() && chest.filter().matches(each) && !StorageIndex.full(server, ledger, chest.pos(), each))) {
                ItemAccess access = open(server, chest.pos());
                if (access != null) {
                    pour(access, chest.filter()::matches, need);
                }
            }
        }
    }

    /** The same for one storage. Two kinds never count on the same empty slot. */
    public static void pour(ItemAccess access, java.util.function.Predicate<ItemStack> takes, List<ItemStack> need) {
        java.util.BitSet used = new java.util.BitSet();
        for (ItemStack each : need) {
            if (each.isEmpty() || !takes.test(each)) {
                continue;
            }
            ItemStack one = each.copyWithCount(1);
            for (int slot = 0; slot < access.slots() && !each.isEmpty(); slot++) {
                ItemStack there = access.stack(slot);
                if (used.get(slot) || !access.open(slot) || !access.accepts(slot, one) || !there.isEmpty() && !ItemStack.isSameItemSameComponents(there, one)) {
                    continue;
                }
                int free = access.limit(slot, one) - there.getCount();
                if (free > 0) {
                    used.set(slot);
                    each.shrink(Math.min(free, each.getCount()));
                }
            }
        }
    }
}
