package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.storage.ItemSource;
import com.wrights.network.BlueprintPayloads;
import com.wrights.drone.WrightHomes;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.util.BlockFilters;

/**
 * Where a wright gets the items it places and where leftovers go: the player inventory for a personal
 * port, a placed port's own chest, the bound supply container, and the digital store.
 */
public final class JobSupply {
    private JobSupply() {
    }

    static boolean hasItem(ServerPlayer player, ServerLevel level, BuildJob job, Item item) {
        return hasAmount(player, level, job, null, item, 1);
    }

    /**
     * Personal wrights may use the player inventory. A placed port never does: only its own chest, inside its
     * boundary, and the shared digital store.
     */
    static boolean hasItem(ServerPlayer player, ServerLevel level, BuildJob job, BuildJob.Hand hand, Item item) {
        return hasAmount(player, level, job, hand, item, 1);
    }

    /** Enough stock for {@code amount}, or a craft request for the shortfall when the network can make it. */
    static boolean hasAmount(ServerPlayer player, ServerLevel level, BuildJob job, BuildJob.Hand hand, Item item, int amount) {
        if (item == null || amount <= 0 || com.wrights.item.FreeWork.of(player)) {
            return true;
        }
        DigitalLink link = ItemSource.linkOf(player);
        long have;
        if (hand != null && hand.homePort != null) {
            have = ItemSource.jobSupplyCount(player, level, portChest(level, hand.homePort), link, item);
        } else {
            Container container = supply(level, player, job);
            have = ShapeSupply.available(player, item, ShapeSupply.parse(job.supplyOrder()), container);
        }
        if (have >= amount) {
            return true;
        }
        long missing = amount - have;
        if (DigitalNetworks.craftable(level, link, item)) {
            DigitalNetworks.requestCraft(player, level, link, item, missing);
        }
        return false;
    }

    private static final List<Integer> PORT_ORDER = List.of(ShapeSupply.BOUND_CHEST, ShapeSupply.DIGITAL);

    /** A placement can still fail after paying for the block, its camo or the energy. */
    static final class Payment implements AutoCloseable {
        private final List<Runnable> refunds = new ArrayList<>();

        boolean reserve(Runnable refund) {
            if (refund == null) {
                return false;
            }
            refunds.add(refund);
            return true;
        }

        boolean take(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, Item block, List<Item> extras) {
            boolean personal = hand == null || hand.homePort == null;
            List<Integer> order = personal ? ShapeSupply.parse(job.supplyOrder()) : PORT_ORDER;
            Container chest = personal ? supply(level, player, job) : portChest(level, hand.homePort);
            if (block != null && !reserve(ShapeSupply.withdraw(player, block, order, chest, personal))) {
                return false;
            }
            for (Item extra : extras) {
                if (!reserve(ShapeSupply.withdraw(player, extra, order, chest, personal))) {
                    return false;
                }
            }
            return true;
        }

        void commit() {
            refunds.clear();
        }

        @Override
        public void close() {
            // Even if a modded snapshot or inventory fails, still return the remaining
            // withdrawals and energy. Preserve the first failure for the job error log.
            RuntimeException failure = null;
            while (!refunds.isEmpty()) {
                try {
                    refunds.removeLast().run();
                } catch (RuntimeException ex) {
                    if (failure == null) {
                        failure = ex;
                    } else if (failure != ex) {
                        failure.addSuppressed(ex);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }

    /**
     * Personal homes are always ready. A placed port needs its bound chest (still inside the
     * boundary) or a bound digital network — otherwise hands cannot pay for blocks.
     */
    public static boolean portSupplyReady(ServerLevel level, ServerPlayer player, BlockPos homePort) {
        if (homePort == null) {
            return true;
        }
        if (portChest(level, homePort) != null) {
            return true;
        }
        DigitalLink link = ItemSource.linkOf(player);
        return link != null && link.bound() && DigitalNetworks.online(level, link);
    }

    /** The chest bound to this port, when it is still inside that port's chunk square. */
    public static Container portChest(ServerLevel level, BlockPos portPos) {
        if (portPos == null || !level.isLoaded(portPos)) {
            return null;
        }
        if (!(level.getBlockEntity(portPos) instanceof com.wrights.block.WrightportBlockEntity port)) {
            return null;
        }
        BlockPos chestPos = port.supplyChest();
        if (chestPos == null || !level.isLoaded(chestPos)) {
            return null;
        }
        if (!WrightHomes.portCovers(level.dimension(), portPos, level.dimension(), chestPos)) {
            return null;
        }
        return containerAt(level, chestPos);
    }

    /**
     * Deposit mine / exchange returns into the port chest then digital, else the player.
     */
    public static void giveReturns(
            ServerLevel level,
            ServerPlayer player,
            BuildJob job,
            BuildJob.Hand hand,
            List<ItemStack> stacks) {
        if (stacks == null || stacks.isEmpty()) {
            return;
        }
        DigitalLink link = ItemSource.linkOf(player);
        Container chest = hand != null && hand.homePort != null ? portChest(level, hand.homePort) : supply(level, player, job);
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            ItemStack left = stack.copy();
            if (chest != null) {
                left = insert(chest, left);
                chest.setChanged();
            }
            if (!left.isEmpty() && link != null && link.bound()) {
                long taken = DigitalNetworks.insert(player, level, link, left);
                if (taken > 0L) {
                    left.shrink((int) Math.min(left.getCount(), taken));
                }
            }
            if (!left.isEmpty()) {
                // Inventory.add may report success after accepting only part of the stack.
                player.getInventory().placeItemBackInInventory(left);
            }
        }
    }

    /**
     * True when a mining job's drops still have somewhere to go, in the order {@link #giveReturns} tries:
     * an empty slot in a crew port's chest or the bound chest, a bound digital network that is online,
     * or an empty slot in the owner's inventory. With none of those, the drops would land on the ground.
     */
    public static boolean roomForDrops(ServerLevel level, ServerPlayer player, BuildJob job) {
        if (player == null || job == null) {
            return true;
        }
        for (ItemStack stack : player.getInventory().items) {
            if (stack.isEmpty()) {
                return true;
            }
        }
        if (hasEmptySlot(supply(level, player, job))) {
            return true;
        }
        for (BuildJob.Hand hand : job.hands()) {
            if (hand.homePort != null && hasEmptySlot(portChest(level, hand.homePort))) {
                return true;
            }
        }
        DigitalLink link = ItemSource.linkOf(player);
        return link != null && link.bound() && DigitalNetworks.online(level, link);
    }

    private static boolean hasEmptySlot(Container container) {
        if (container == null) {
            return false;
        }
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (container.getItem(slot).isEmpty()) {
                return true;
            }
        }
        return false;
    }


    static void giveBack(ServerLevel level, ServerPlayer player, BuildJob job, Item item) {
        ItemStack stack = new ItemStack(item);
        BlockPos supplyPos = job.supplyPos();
        if (supplyPos != null) {
            ServerLevel stored = supplyLevel(level, player, job);
            Container container = stored == null ? null : supply(level, player, job);
            if (container != null) {
                stack = insert(container, stack);
                container.setChanged();
            }
            if (!stack.isEmpty()) {
                if (container == null) {
                    player.getInventory().placeItemBackInInventory(stack);
                } else {
                    dropStack(stored, supplyPos, stack);
                }
            }
            return;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private static Container supply(ServerLevel level, ServerPlayer player, BuildJob job) {
        BlockPos pos = job.supplyPos();
        ServerLevel stored = supplyLevel(level, player, job);
        if (pos == null || stored == null || !stored.mayInteract(player, pos)) {
            return null;
        }
        return containerAt(stored, pos);
    }

    private static ServerLevel supplyLevel(ServerLevel fallback, ServerPlayer player, BuildJob job) {
        String raw = job.supplyDimension();
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(raw);
        // Only old jobs with no dimension use the current level. A missing modded
        // dimension must never redirect a job into another chest at the same coordinates.
        return id == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    static Container containerAt(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            return ChestBlock.getContainer(chest, state, level, pos, false);
        }
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity instanceof Container container) {
            return container;
        }
        return null;
    }

    static ItemStack insert(Container container, ItemStack stack) {
        int limit = container.getMaxStackSize(stack);
        for (int slot = 0; slot < container.getContainerSize() && !stack.isEmpty(); slot++) {
            ItemStack existing = container.getItem(slot);
            if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, stack)
                    && existing.getCount() < limit && container.canPlaceItem(slot, stack)) {
                int move = Math.min(stack.getCount(), limit - existing.getCount());
                existing.grow(move);
                stack.shrink(move);
                container.setItem(slot, existing);
            }
        }
        for (int slot = 0; slot < container.getContainerSize() && !stack.isEmpty(); slot++) {
            if (container.getItem(slot).isEmpty() && container.canPlaceItem(slot, stack)) {
                container.setItem(slot, stack.split(Math.min(limit, stack.getCount())));
            }
        }
        return stack;
    }

    private static void dropStack(ServerLevel level, BlockPos pos, ItemStack stack) {
        level.addFreshEntity(new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, stack));
    }

    static int dropKind(ServerPlayer player, BuildJob job) {
        if (job.supplyPos() == null) {
            return BlueprintPayloads.UndoPrompt.AT_PLAYER;
        }
        if (!(player.level() instanceof ServerLevel level) || supply(level, player, job) == null) {
            return BlueprintPayloads.UndoPrompt.CHEST_GONE;
        }
        return BlueprintPayloads.UndoPrompt.AT_CHEST;
    }

    static int overflow(ServerPlayer player, BuildJob job) {
        List<Item> paid = new ArrayList<>();
        for (BuildJob.Refund refund : job.refunds()) {
            if (!refund.paid()) {
                continue;
            }
            Item item = BlockFilters.payment(refund.state());
            if (item != null) {
                paid.add(item);
            }
            for (int extraId : refund.extras()) {
                Item extra = Item.byId(extraId);
                if (extra != null && extra != Items.AIR) {
                    paid.add(extra);
                }
            }
        }
        if (paid.isEmpty()) {
            return 0;
        }
        ItemStack[] slots = slotsFor(player, job);
        if (slots == null) {
            return paid.size();
        }
        int extra = 0;
        for (Item item : paid) {
            if (!fits(slots, item)) {
                extra++;
            }
        }
        return extra;
    }

    private static ItemStack[] slotsFor(ServerPlayer player, BuildJob job) {
        if (job.supplyPos() == null) {
            Inventory inventory = player.getInventory();
            ItemStack[] slots = new ItemStack[36];
            for (int slot = 0; slot < slots.length; slot++) {
                slots[slot] = inventory.getItem(slot).copy();
            }
            return slots;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return null;
        }
        Container container = supply(level, player, job);
        if (container == null) {
            return null;
        }
        ItemStack[] slots = new ItemStack[container.getContainerSize()];
        for (int slot = 0; slot < slots.length; slot++) {
            slots[slot] = container.getItem(slot).copy();
        }
        return slots;
    }

    private static boolean fits(ItemStack[] slots, Item item) {
        ItemStack stack = new ItemStack(item);
        for (int slot = 0; slot < slots.length; slot++) {
            ItemStack existing = slots[slot];
            if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, stack) && existing.getCount() < existing.getMaxStackSize()) {
                int move = Math.min(stack.getCount(), existing.getMaxStackSize() - existing.getCount());
                existing.grow(move);
                stack.shrink(move);
                if (stack.isEmpty()) {
                    return true;
                }
            }
        }
        for (int slot = 0; slot < slots.length; slot++) {
            if (slots[slot].isEmpty()) {
                slots[slot] = stack;
                return true;
            }
        }
        return false;
    }
}
