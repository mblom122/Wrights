package com.wrights.logistics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsMod;

/**
 * Puts the contents of a chest in order: part stacks of the same item are merged and the stacks are laid out
 * from the first slot. Every item stays in the chest exactly as it was, its data included; only the slots change.
 * A stack is never larger than the storage allows in a slot, which can be less than the item stacks to. When the
 * chest does not take a stack in its new slot, or does not hold exactly what was planned afterwards, everything is
 * put back where it lay.
 */
public final class ChestSorter {
    /** Where each item stands in the creative menu, by the item's number in the registry. Null until first asked for. */
    @Nullable
    private static Map<Item, Integer> creativeOrder;

    private ChestSorter() {
    }

    /** Forgets the creative menu's order, which is made anew for the next world. */
    public static void reset() {
        creativeOrder = null;
    }

    /** One kind of thing in a chest: an item with its data. Two stacks are the same kind when they would stack. */
    private record Kind(ItemStack sample) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Kind kind && ItemStack.isSameItemSameComponents(sample, kind.sample);
        }

        @Override
        public int hashCode() {
            return ItemStack.hashItemAndComponents(sample);
        }
    }

    /**
     * Sorts what the storage holds.
     *
     * @return false, with everything where it was, when the storage would not give up a stack, would not take one
     *         in its new slot, or did not end up holding exactly what was planned
     */
    public static boolean sort(ServerLevel level, BlockPos pos, ItemAccess access, ChestSort sort) {
        int slots = access.slots();
        List<ItemStack> before = new ArrayList<>(slots);
        List<ChestSort.Pile<Kind>> piles = new ArrayList<>();
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = access.stack(slot).copy();
            before.add(stack);
            if (!stack.isEmpty()) {
                piles.add(new ChestSort.Pile<>(new Kind(stack), stack.getCount()));
            }
        }
        Map<Item, Integer> order = creativeOrder(level);
        var plan = sort.plan(piles, kind -> kind.sample().getHoverName().getString(),
                kind -> order.getOrDefault(kind.sample().getItem(), Integer.MAX_VALUE / 2 + BuiltInRegistries.ITEM.getId(kind.sample().getItem())),
                kind -> stackSize(access, slots, kind.sample()), slots);
        if (plan.isEmpty()) {
            // More stacks than slots: the storage holds less in a slot than some stack in it has now. Nothing is touched.
            return false;
        }
        var planned = plan.get();
        if (matches(access, slots, planned)) {
            return true;
        }
        // Nothing is touched unless every slot gives up what it holds and takes what is planned for it:
        // the kind of item, as a furnace has slots of their own kind, and the count the storage allows in a slot.
        for (int slot = 0; slot < slots; slot++) {
            if (!before.get(slot).isEmpty() && !access.gives(slot)) {
                return false;
            }
        }
        for (int slot = 0; slot < planned.size(); slot++) {
            if (!access.accepts(slot, stack(planned.get(slot)))) {
                return false;
            }
        }
        // Everything out, slot by slot, and in again in the new order. The first slot that gives or takes less than
        // it should ends the sort.
        boolean done = true;
        for (int slot = 0; slot < slots && done; slot++) {
            ItemStack stack = before.get(slot);
            if (!stack.isEmpty()) {
                done = drain(access, slot, stack) == stack.getCount();
            }
        }
        for (int slot = 0; slot < planned.size() && done; slot++) {
            done = access.restore(slot, stack(planned.get(slot))).isEmpty();
        }
        // What the storage says is not taken on trust: it has to hold exactly what was planned, slot for slot.
        if (done && matches(access, slots, planned)) {
            access.changed();
            return true;
        }
        layBack(level, pos, access, before);
        return false;
    }

    /**
     * Takes up to {@code like.getCount()} of that kind out of a slot, a stack at a time as a storage gives them, and
     * returns how many came. Stops at the first thing of another kind, which is counted as nothing.
     */
    private static int drain(ItemAccess access, int slot, ItemStack like) {
        int got = 0;
        while (got < like.getCount()) {
            ItemStack part = access.extract(slot, like.getCount() - got);
            if (part.isEmpty() || !ItemStack.isSameItemSameComponents(part, like)) {
                break;
            }
            got += part.getCount();
        }
        return got;
    }

    private static ItemStack stack(ChestSort.Pile<Kind> pile) {
        return pile.kind().sample().copyWithCount(pile.count());
    }

    /**
     * The most of one kind that every slot of the storage holds: the item's stack size or less, and more only in
     * one of the mod's own chests with a Stack Upgrade.
     */
    private static int stackSize(ItemAccess access, int slots, ItemStack sample) {
        int size = Integer.MAX_VALUE;
        for (int slot = 0; slot < slots; slot++) {
            int limit = access.limit(slot, sample);
            if (limit > 0) {
                size = Math.min(size, limit);
            }
        }
        return size == Integer.MAX_VALUE ? sample.getMaxStackSize() : Math.max(1, size);
    }

    /** Whether the storage holds exactly these stacks in its first slots and nothing after them. */
    private static boolean matches(ItemAccess access, int slots, List<ChestSort.Pile<Kind>> planned) {
        for (int slot = 0; slot < slots; slot++) {
            ItemStack now = access.stack(slot);
            if (slot >= planned.size()) {
                if (!now.isEmpty()) {
                    return false;
                }
            } else if (now.getCount() != planned.get(slot).count() || !ItemStack.isSameItemSameComponents(now, planned.get(slot).kind().sample())) {
                return false;
            }
        }
        return true;
    }

    private static Map<Kind, Long> count(ItemAccess access) {
        Map<Kind, Long> counts = new HashMap<>();
        for (int slot = 0; slot < access.slots(); slot++) {
            ItemStack stack = access.stack(slot);
            if (!stack.isEmpty()) {
                counts.merge(new Kind(stack.copy()), (long) stack.getCount(), Long::sum);
            }
        }
        return counts;
    }

    /**
     * After a sort that did not go through: every stack back in the slot it lay in. Then the storage is counted.
     * Whatever is still missing of what it held before goes into any slot, and at last on top of the chest; whatever
     * it holds too much of is taken out again. So the items in the storage and on the ground together are exactly
     * the items it held before the sort, whatever the storage did along the way.
     */
    private static void layBack(ServerLevel level, BlockPos pos, ItemAccess access, List<ItemStack> before) {
        for (int slot = 0; slot < access.slots(); slot++) {
            ItemStack now = access.stack(slot);
            ItemStack then = slot < before.size() ? before.get(slot) : ItemStack.EMPTY;
            if (now.getCount() == then.getCount() && (now.isEmpty() || ItemStack.isSameItemSameComponents(now, then))) {
                continue;
            }
            if (!now.isEmpty()) {
                // What was laid here during the sort. It comes back below, from the list of what the storage held.
                drain(access, slot, now.copy());
            }
        }
        for (int slot = 0; slot < before.size(); slot++) {
            ItemStack then = before.get(slot);
            ItemStack now = access.stack(slot);
            if (then.isEmpty() || now.getCount() == then.getCount() && ItemStack.isSameItemSameComponents(now, then)) {
                continue;
            }
            if (now.isEmpty()) {
                access.restore(slot, then.copy());
            } else if (ItemStack.isSameItemSameComponents(now, then) && now.getCount() < then.getCount()) {
                access.restore(slot, then.copyWithCount(then.getCount() - now.getCount()));
            }
        }
        Map<Kind, Long> held = new HashMap<>();
        for (ItemStack stack : before) {
            if (!stack.isEmpty()) {
                held.merge(new Kind(stack), (long) stack.getCount(), Long::sum);
            }
        }
        Map<Kind, Long> holds = count(access);
        for (Map.Entry<Kind, Long> entry : held.entrySet()) {
            long missing = entry.getValue() - holds.getOrDefault(entry.getKey(), 0L);
            ItemStack sample = entry.getKey().sample();
            while (missing > 0) {
                int part = (int) Math.min(missing, sample.getMaxStackSize());
                missing -= part;
                ItemStack left = access.insert(sample.copyWithCount(part));
                if (!left.isEmpty()) {
                    WrightsMod.LOGGER.warn("The chest at {} would not take {} back after a sort; it is dropped on top of it", pos.toShortString(), left);
                    net.minecraft.world.Containers.dropItemStack(level, pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D, left);
                }
            }
        }
        for (Map.Entry<Kind, Long> entry : holds.entrySet()) {
            long extra = entry.getValue() - held.getOrDefault(entry.getKey(), 0L);
            for (int slot = access.slots() - 1; slot >= 0 && extra > 0; slot--) {
                ItemStack now = access.stack(slot);
                if (!now.isEmpty() && ItemStack.isSameItemSameComponents(now, entry.getKey().sample())) {
                    extra -= drain(access, slot, now.copyWithCount((int) Math.min(extra, now.getCount())));
                }
            }
            if (extra > 0) {
                WrightsMod.LOGGER.warn("The chest at {} holds {} more of {} after a sort than before and does not give them up", pos.toShortString(), extra, entry.getKey().sample());
            }
        }
        access.changed();
    }

    /**
     * Where each item stands in the creative menu: the tabs in their order, and each tab's items in theirs. An
     * item that is in no tab comes after all that are, in the order of the registry.
     */
    static Map<Item, Integer> creativeOrder(ServerLevel level) {
        if (creativeOrder != null) {
            return creativeOrder;
        }
        Map<Item, Integer> order = new HashMap<>();
        try {
            CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), false, level.registryAccess());
            for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
                if (tab.getType() != CreativeModeTab.Type.CATEGORY) {
                    continue;
                }
                for (ItemStack shown : tab.getDisplayItems()) {
                    order.putIfAbsent(shown.getItem(), order.size());
                }
            }
        } catch (RuntimeException | LinkageError e) {
            // A tab that cannot be filled where there is no screen. The order of the registry is used for what is missing.
            WrightsMod.LOGGER.warn("The creative menu's order could not be read for sorting chests; using the item registry's order", e);
        }
        creativeOrder = order;
        return order;
    }
}
