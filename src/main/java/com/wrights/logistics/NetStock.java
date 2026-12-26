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

/**
 * A storage net as a job sees it: what a build may take, and where what a wright digs up is put.
 * Both happen at once, without a flight, and both open the real chests, never the index.
 */
public final class NetStock {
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
        chests.sort(Comparator.<ChestTag>comparingInt(chest -> chest.role() == ChestRole.SUPPLY ? 0 : 1)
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

    /** The supply and storage chests of the net besides the bound chest, in no order. */
    public static List<ChestTag> feeding(StorageNet net, @Nullable GlobalPos firstPos) {
        List<ChestTag> chests = new ArrayList<>();
        if (WrightsConfig.chestSorting()) {
            for (ChestTag chest : net.chests()) {
                if (HaulRules.feedsBuilds(chest.role()) && !stands(chest, firstPos)) {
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
            StorageIndex.Entry seen = StorageIndex.of(chest.pos());
            if (WrightsConfig.chestSorting() && away(server, chest) && chest.filter().matches(stack) && (seen.slots() == 0 || seen.room(stack.getItem()) > 0L)) {
                return true;
            }
        }
        return false;
    }

    private static boolean stands(ChestTag chest, @Nullable GlobalPos pos) {
        return pos != null && chest.standsAt(pos);
    }

    /** The chest behind a tag, when its chunk is loaded and it can be opened. Never loads a chunk. */
    @Nullable
    static ItemAccess open(MinecraftServer server, GlobalPos pos) {
        ServerLevel level = server.getLevel(pos.dimension());
        return level == null || !ChestSpots.loaded(level, pos.pos()) ? null : ItemAccess.at(level, pos.pos());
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
        if (!WrightsConfig.chestSorting() || net.isEmpty() || stack.isEmpty()) {
            return stack;
        }
        record Place(ChestTag chest, int rank) {
        }
        StorageLedger ledger = StorageLedger.get(server);
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        List<Place> places = new ArrayList<>();
        for (ChestTag chest : net.chests()) {
            if (chest.role() != ChestRole.REQUEST && chest.role() != ChestRole.STORAGE) {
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
        places.sort(HaulRules.targetOrder(Place::rank, place -> place.chest().priority(), place -> away(net, place.chest())));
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
                offered = (int) Math.min(offered, Math.max(0L, place.chest().filter().wanted(id) - access.count(stack.getItem())));
            }
            ItemStack rest = offered <= 0 ? ItemStack.EMPTY : access.insert(left.copyWithCount(offered));
            if (rest.getCount() < offered) {
                left.shrink(offered - rest.getCount());
                access.changed();
                // Keeps the index right for the wrights that haul, and lets a remembering chest learn the item.
                StorageIndex.look(server, ledger, place.chest().pos());
            }
        }
        return left;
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
