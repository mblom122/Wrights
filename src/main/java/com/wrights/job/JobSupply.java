package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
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
import com.wrights.blueprint.ShapeSupply;
import com.wrights.WrightsConfig;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.NetStock;
import com.wrights.logistics.PortStorage;
import com.wrights.logistics.StorageNet;
import com.wrights.logistics.StorageNets;
import com.wrights.storage.ItemSource;
import com.wrights.network.BlueprintPayloads;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.util.BlockFilters;

/**
 * Where a wright gets the items it places and where leftovers go: the player inventory for a personal
 * port, a placed port's own chest, the bound supply container, the tagged chests of the storage net,
 * and the digital store.
 * <p>
 * The storage net comes right after the bound chest and before the digital store. A build takes from its
 * supply and storage chests; what is dug up or handed back is sorted into it by the chests' own rules.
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
            PortStorage storage = PortStorage.of(level, hand.homePort);
            link = storage.link(player);
            have = ItemSource.jobSupplyCount(player, level, storage.stock(List.of(item)), link, item);
            if (have < amount) {
                have = ItemSource.jobSupplyCount(player, level, storage.stock(), link, item);
            }
        } else {
            ItemAccess container = personalStock(level, player, job);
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

    /** Where a placed port takes from: its chests, then digital storage. Null for nothing: an empty list would stand for the player's own order. */
    @javax.annotation.Nullable
    private static List<Integer> portOrder(PortStorage.Choice choice) {
        boolean chests = choice.chest() || choice.network();
        return chests ? choice.digital() ? List.of(ShapeSupply.BOUND_CHEST, ShapeSupply.DIGITAL) : List.of(ShapeSupply.BOUND_CHEST)
                : choice.digital() ? List.of(ShapeSupply.DIGITAL) : null;
    }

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
            PortStorage storage = personal ? null : PortStorage.of(level, hand.homePort);
            List<Integer> order = personal ? ShapeSupply.parse(job.supplyOrder()) : portOrder(storage.choice());
            if (order == null) {
                return block == null && extras.isEmpty();
            }
            List<Item> items = new ArrayList<>(extras);
            if (block != null) {
                items.addFirst(block);
            }
            ItemAccess chest = personal ? personalStock(level, player, job) : storage.stock(items);
            boolean all = personal;
            for (Item item : items) {
                Runnable refund = ShapeSupply.withdraw(player, item, order, chest, personal);
                if (refund == null && !all) {
                    // It may have come to a chest since that was last looked at.
                    all = true;
                    chest = storage.stock();
                    refund = ShapeSupply.withdraw(player, item, order, chest, false);
                }
                if (!reserve(refund)) {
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
     * Personal homes are always ready. A placed port needs storage that it may use and that is there: its bound chest
     * (still inside the boundary), a supply or storage chest in its net, or a digital network. Otherwise hands cannot
     * pay for blocks.
     */
    public static boolean portSupplyReady(ServerLevel level, ServerPlayer player, BlockPos homePort) {
        if (homePort == null) {
            return true;
        }
        PortStorage storage = PortStorage.of(level, homePort);
        return storage.missing(storage.link(player)) == PortStorage.Problem.OK;
    }

    /** The port whose storage takes what a wright of that port digs for that job: its own, or the one that has the standing order. */
    static BlockPos store(ServerLevel level, BuildJob job, @javax.annotation.Nullable BlockPos homePort) {
        GlobalPos order = homePort == null ? null : com.wrights.ore.OreOrders.port(level.getServer(), job.id());
        return order == null ? homePort : order.pos();
    }

    /** The same for one job. Digging that gives nothing needs no storage where the player has said that there is none. */
    static boolean portReady(ServerLevel level, ServerPlayer player, BuildJob job, BlockPos homePort) {
        BlockPos store = store(level, job, homePort);
        return portSupplyReady(level, player, store)
                || job.mining() && job.mineVoid() && !job.undoing() && PortStorage.of(level, store).choice() != PortStorage.Choice.ALL;
    }

    /** What to tell the player when wrights of that port cannot start or go on, or null when its storage is there. */
    @javax.annotation.Nullable
    public static net.minecraft.network.chat.Component portProblem(ServerLevel level, ServerPlayer player, @javax.annotation.Nullable BlockPos homePort) {
        if (homePort == null) {
            return null;
        }
        PortStorage storage = PortStorage.of(level, homePort);
        PortStorage.Problem missing = storage.missing(storage.link(player));
        if (missing == PortStorage.Problem.AWAY) {
            return net.minecraft.network.chat.Component.translatable("screen.wrights.port_store_needs_away");
        }
        String id = BuildJob.storageWait(DropRoom.kind(missing));
        return id == null ? null : net.minecraft.network.chat.Component.translatable("menu.wrights.why_" + id);
    }

    /** A network is linked, and it is off or cannot be reached. */
    public static boolean networkOff(ServerLevel level, ServerPlayer player) {
        DigitalLink link = ItemSource.linkOf(player);
        return link != null && link.bound() && !DigitalNetworks.online(level, link);
    }

    /** What a placed port's wrights build from: the chests that {@link PortStorage} lets them use. */
    public static ItemAccess portStock(ServerLevel level, BlockPos portPos) {
        return portPos == null ? null : PortStorage.of(level, portPos).stock();
    }

    /**
     * What a personal wright builds from besides the player: the job's bound chest, or the player's own when
     * the job has none, and then the supply and storage chests of the player's personal net.
     */
    private static ItemAccess personalStock(ServerLevel level, ServerPlayer player, BuildJob job) {
        ItemAccess chest = supply(level, player, job);
        GlobalPos chestPos = null;
        ServerLevel stored = supplyLevel(level, player, job);
        if (chest != null && stored != null) {
            chestPos = GlobalPos.of(stored.dimension(), job.supplyPos());
        } else {
            // What ShapeSupply falls back to by itself when it is handed no chest.
            chestPos = ItemSource.chestOf(player);
            chest = ItemSource.access(player, chestPos);
        }
        StorageNet net = StorageNets.netOfPlayer(player.level().getServer(), player.getUUID());
        ItemAccess stock = NetStock.forBuild(player.level().getServer(), net, chest, chestPos);
        // Null keeps the old path, where ShapeSupply looks the player's chest up for each item.
        return stock == chest ? supply(level, player, job) : stock;
    }

    /** The chests that take what this wright brings. The bound chest is one of them when it has a tag. */
    private static PortStorage.Stores storesOf(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand) {
        if (hand != null && hand.homePort != null) {
            return PortStorage.of(level, store(level, job, hand.homePort)).stores();
        }
        ItemAccess chest = supply(level, player, job);
        ChestTag tag = chest == null ? null : StorageNets.tagAt(supplyLevel(level, player, job), job.supplyPos());
        // A bound chest with a tag is one of the net's chests: its tag says what it takes.
        return new PortStorage.Stores(StorageNets.storesOfPlayer(player.level().getServer(), player.getUUID(), tag), tag != null && WrightsConfig.chestSorting() ? null : chest);
    }

    /** The chest bound to this port, when the port may use it and it is still inside that port's chunk square. */
    public static ItemAccess portChest(ServerLevel level, BlockPos portPos) {
        return portPos == null ? null : PortStorage.of(level, portPos).chest();
    }

    /** Whether what finds no room may go to the player. Else the job keeps it until the port's own storage takes it. */
    static boolean mayUseBag(ServerLevel level, BuildJob job, BuildJob.Hand hand) {
        return hand == null || hand.homePort == null || PortStorage.of(level, store(level, job, hand.homePort)).bag();
    }

    /**
     * Deposit mine / exchange returns where the port may store: its chests by their rules, then digital, then the
     * player. A port that may not use the player's inventory leaves the rest with the job, which waits for room.
     */
    public static void giveReturns(
            ServerLevel level,
            ServerPlayer player,
            BuildJob job,
            BuildJob.Hand hand,
            List<ItemStack> stacks) {
        boolean bag = mayUseBag(level, job, hand);
        for (ItemStack left : storeReturns(level, player, job, hand, stacks)) {
            if (bag) {
                giveOrDrop(player, left);
            } else {
                job.hold(hand.homePort, left);
            }
        }
    }

    /** Into the bag, or to the player's feet, where it lies until somebody takes it. */
    static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (!player.isAlive()) {
            // Their bag is thrown away when they come back to life.
            com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).keepFor(player.getUUID(), stack);
            return;
        }
        // The game throws away what does not fit in the bag of a player in Creative.
        ItemStack rest = com.wrights.logistics.SafeGive.give(player, stack);
        while (!rest.isEmpty()) {
            ItemEntity dropped = player.drop(rest.split(rest.getMaxStackSize()), false);
            if (dropped != null) {
                dropped.setNoPickUpDelay();
                dropped.setUnlimitedLifetime();
            }
        }
    }

    /** Whether it has to wait for a chest that comes first and sleeps. */
    static boolean waitsForChest(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, List<ItemStack> stacks) {
        return NetStock.waits(player.level().getServer(), player.getUUID(), storesOf(level, player, job, hand).net(), stacks);
    }

    /** Takes off {@code need} what the chests have room for that {@link #storeReturns} fills. Nothing is put in them. */
    static void pourIntoChests(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, List<ItemStack> need) {
        PortStorage.Stores stores = storesOf(level, player, job, hand);
        NetStock.pour(player.level().getServer(), stores.net(), need);
        if (stores.plain() != null) {
            NetStock.pour(stores.plain(), stack -> true, need);
        }
    }

    /** The same without the player: what neither the net, the bound chest nor the digital store took. */
    static List<ItemStack> storeReturns(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, List<ItemStack> stacks) {
        List<ItemStack> rest = new ArrayList<>();
        if (stacks == null || stacks.isEmpty()) {
            return rest;
        }
        DigitalLink link = hand != null && hand.homePort != null ? PortStorage.of(level, store(level, job, hand.homePort)).link(player) : ItemSource.linkOf(player);
        PortStorage.Stores stores = storesOf(level, player, job, hand);
        ItemAccess chest = stores.plain();
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            ItemStack left = NetStock.sortIn(player.level().getServer(), stores.net(), stack.copy());
            if (chest != null && !left.isEmpty()) {
                left = chest.insert(left);
                chest.changed();
            }
            if (!left.isEmpty() && link != null && link.bound()) {
                long taken = DigitalNetworks.insert(player, level, link, left);
                DropRoom.stored(link, taken, taken >= left.getCount());
                if (taken > 0L) {
                    left.shrink((int) Math.min(left.getCount(), taken));
                }
            }
            if (!left.isEmpty()) {
                rest.add(left);
            }
        }
        return rest;
    }

    /** Whether the port of that wright, or its chest, is in a place that is not loaded. Nothing can be put there now. */
    static boolean chestAway(ServerLevel level, BuildJob job, @javax.annotation.Nullable BuildJob.Hand hand) {
        if (hand == null || hand.homePort == null) {
            return false;
        }
        BlockPos store = store(level, job, hand.homePort);
        return !level.isLoaded(store) || PortStorage.of(level, store).chestAway();
    }

    /** What a block that is taken back gives to whoever paid for it. */
    static void giveBack(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, Item item) {
        ItemStack stack = new ItemStack(item);
        if (!mayUseBag(level, job, hand)) {
            giveReturns(level, player, job, hand, List.of(stack));
            return;
        }
        BlockPos supplyPos = job.supplyPos();
        if (supplyPos != null) {
            ServerLevel stored = supplyLevel(level, player, job);
            ItemAccess container = stored == null ? null : supply(level, player, job);
            if (container != null) {
                stack = container.insert(stack);
                container.changed();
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
        player.getInventory().placeItemBackInInventory(stack);
    }

    private static ItemAccess supply(ServerLevel level, ServerPlayer player, BuildJob job) {
        BlockPos pos = job.supplyPos();
        ServerLevel stored = supplyLevel(level, player, job);
        if (pos == null || stored == null || !stored.mayInteract(player, pos)) {
            return null;
        }
        return ItemAccess.at(stored, pos);
    }

    private static ServerLevel supplyLevel(ServerLevel fallback, ServerPlayer player, BuildJob job) {
        String raw = job.supplyDimension();
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(raw);
        // Only old jobs with no dimension use the current level. A missing modded
        // dimension must never redirect a job into another chest at the same coordinates.
        return id == null ? null : player.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** Fills matching stacks, then empty slots. Returns what did not fit. */
    static ItemStack insert(Container container, ItemStack stack) {
        return ItemAccess.of(container).insert(stack);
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
        ItemAccess container = supply(level, player, job);
        if (container == null) {
            return null;
        }
        ItemStack[] slots = new ItemStack[container.slots()];
        for (int slot = 0; slot < slots.length; slot++) {
            slots[slot] = container.stack(slot).copy();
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
