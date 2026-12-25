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
        List<ChestTag> chests = feeding(net, firstPos);
        if (chests.isEmpty()) {
            return first;
        }
        // Supply chests are there for building, so they go before storage. Then the higher priority.
        chests.sort(Comparator.<ChestTag>comparingInt(chest -> chest.role() == ChestRole.SUPPLY ? 0 : 1)
                .thenComparing(Comparator.comparingInt(ChestTag::priority).reversed()));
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

    private static boolean stands(ChestTag chest, @Nullable GlobalPos pos) {
        return pos != null && pos.dimension().equals(chest.pos().dimension())
                && (pos.pos().equals(chest.pos().pos()) || pos.pos().equals(chest.other()));
    }

    /** The chest behind a tag, when its chunk is loaded and it can be opened. Never loads a chunk. */
    @Nullable
    private static ItemAccess open(MinecraftServer server, GlobalPos pos) {
        ServerLevel level = server.getLevel(pos.dimension());
        return level == null || !ChestSpots.loaded(level, pos.pos()) ? null : ItemAccess.at(level, pos.pos());
    }

    /**
     * Puts a stack into the net the way a wright would deliver it: a request chest that is short of the item,
     * then storage picked for it, then storage that holds it, then storage that takes anything.
     *
     * @return what no chest took; use that, not {@code stack}
     */
    public static ItemStack sortIn(MinecraftServer server, StorageNet net, ItemStack stack) {
        if (!WrightsConfig.chestSorting() || net.isEmpty() || stack.isEmpty()) {
            return stack;
        }
        record Place(ChestTag chest, ItemAccess access, int rank, int limit) {
        }
        StorageLedger ledger = StorageLedger.get(server);
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        List<Place> places = new ArrayList<>();
        for (ChestTag chest : net.chests()) {
            if (chest.role() != ChestRole.REQUEST && chest.role() != ChestRole.STORAGE) {
                continue;
            }
            boolean request = chest.role() == ChestRole.REQUEST;
            if (request ? chest.filter().wanted(id) <= 0 : !chest.filter().matches(stack)) {
                continue;
            }
            ItemAccess access = open(server, chest.pos());
            if (access == null) {
                continue;
            }
            long held = access.count(stack.getItem());
            int shortOf = (int) Math.max(0L, chest.filter().wanted(id) - held);
            int rank = HaulRules.targetRank(chest.role(), request ? ChestFilter.Match.EXACT : chest.filter().match(stack), held > 0L, shortOf);
            if (rank != HaulRules.NOT_USED) {
                places.add(new Place(chest, access, rank, request ? shortOf : Integer.MAX_VALUE));
            }
        }
        places.sort(HaulRules.order(Place::rank, place -> place.chest().priority()));
        ItemStack left = stack;
        for (Place place : places) {
            if (left.isEmpty()) {
                break;
            }
            int offered = Math.min(left.getCount(), place.limit());
            ItemStack rest = place.access().insert(left.copyWithCount(offered));
            if (rest.getCount() < offered) {
                left.shrink(offered - rest.getCount());
                place.access().changed();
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
        for (ChestTag chest : net.withRole(ChestRole.STORAGE)) {
            ItemAccess access = need.stream().allMatch(ItemStack::isEmpty) ? null : open(server, chest.pos());
            if (access != null) {
                pour(access, chest.filter()::matches, need);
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

    /** True when a storage chest of the net has an empty slot, so something dug up still has somewhere to go. */
    public static boolean hasEmptySlot(MinecraftServer server, StorageNet net) {
        if (!WrightsConfig.chestSorting()) {
            return false;
        }
        for (ChestTag chest : net.withRole(ChestRole.STORAGE)) {
            ItemAccess access = open(server, chest.pos());
            if (access != null && access.hasEmptySlot()) {
                return true;
            }
        }
        return false;
    }
}
