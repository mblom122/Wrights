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
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.NetStock;
import com.wrights.logistics.StorageNet;
import com.wrights.logistics.StorageNets;
import com.wrights.storage.ItemSource;
import com.wrights.network.BlueprintPayloads;
import com.wrights.drone.WrightHomes;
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
            have = ItemSource.jobSupplyCount(player, level, portStock(level, hand.homePort), link, item);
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
            ItemAccess chest = personal ? personalStock(level, player, job) : portStock(level, hand.homePort);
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
     * boundary), a supply or storage chest in its net, or a bound digital network — otherwise hands
     * cannot pay for blocks.
     */
    public static boolean portSupplyReady(ServerLevel level, ServerPlayer player, BlockPos homePort) {
        if (homePort == null) {
            return true;
        }
        if (portStock(level, homePort) != null) {
            return true;
        }
        DigitalLink link = ItemSource.linkOf(player);
        return link != null && link.bound() && DigitalNetworks.online(level, link);
    }

    /** A network is linked, and it is off or cannot be reached. */
    public static boolean networkOff(ServerLevel level, ServerPlayer player) {
        DigitalLink link = ItemSource.linkOf(player);
        return link != null && link.bound() && !DigitalNetworks.online(level, link);
    }

    /** What a placed port's wrights build from: its bound chest, then the supply and storage chests of its net. */
    public static ItemAccess portStock(ServerLevel level, BlockPos portPos) {
        if (portPos == null || !level.isLoaded(portPos)
                || !(level.getBlockEntity(portPos) instanceof com.wrights.block.WrightportBlockEntity port)) {
            return null;
        }
        BlockPos chest = port.supplyChest();
        return NetStock.forBuild(level.getServer(), StorageNets.netOfPort(level, portPos), portChest(level, portPos),
                chest == null ? null : GlobalPos.of(level.dimension(), chest));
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
        StorageNet net = StorageNets.netOfPlayer(player.server, player.getUUID());
        ItemAccess stock = NetStock.forBuild(player.server, net, chest, chestPos);
        // Null keeps the old path, where ShapeSupply looks the player's chest up for each item.
        return stock == chest ? supply(level, player, job) : stock;
    }

    private static StorageNet netOf(ServerLevel level, ServerPlayer player, BuildJob.Hand hand) {
        return hand != null && hand.homePort != null ? StorageNets.netOfPort(level, hand.homePort)
                : StorageNets.netOfPlayer(player.server, player.getUUID());
    }

    /** The chest bound to this port, when it is still inside that port's chunk square. */
    public static ItemAccess portChest(ServerLevel level, BlockPos portPos) {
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
        return ItemAccess.at(level, chestPos);
    }

    /**
     * Deposit mine / exchange returns: sorted into the storage net by its chests' rules, then the bound
     * chest when it has no tag of its own, then digital, else the player.
     */
    public static void giveReturns(
            ServerLevel level,
            ServerPlayer player,
            BuildJob job,
            BuildJob.Hand hand,
            List<ItemStack> stacks) {
        for (ItemStack left : storeReturns(level, player, job, hand, stacks)) {
            giveOrDrop(player, left);
        }
    }

    /** Into the bag, or to the player's feet, where it lies until somebody takes it. */
    static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (!player.isAlive()) {
            // Their bag is thrown away when they come back to life.
            com.wrights.schematic.SchematicLibrary.get(player.server).keepFor(player.getUUID(), stack);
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

    /** Takes off {@code need} what the chests have room for that {@link #storeReturns} fills. Nothing is put in them. */
    static void pourIntoChests(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, List<ItemStack> need) {
        NetStock.pour(player.server, netOf(level, player, hand), need);
        ItemAccess chest = hand != null && hand.homePort != null ? portChest(level, hand.homePort) : supply(level, player, job);
        if (chest != null && !(WrightsConfig.chestSorting() && boundChestTagged(level, player, job, hand))) {
            NetStock.pour(chest, stack -> true, need);
        }
    }

    /** The same without the player: what neither the net, the bound chest nor the digital store took. */
    static List<ItemStack> storeReturns(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, List<ItemStack> stacks) {
        List<ItemStack> rest = new ArrayList<>();
        if (stacks == null || stacks.isEmpty()) {
            return rest;
        }
        DigitalLink link = ItemSource.linkOf(player);
        boolean placed = hand != null && hand.homePort != null;
        ItemAccess chest = placed ? portChest(level, hand.homePort) : supply(level, player, job);
        StorageNet net = netOf(level, player, hand);
        // A bound chest with a tag is one of the net's chests: its tag says what it takes.
        if (chest != null && WrightsConfig.chestSorting() && boundChestTagged(level, player, job, hand)) {
            chest = null;
        }
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            ItemStack left = NetStock.sortIn(player.server, net, stack.copy());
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

    /**
     * True when a mining job's drops still have somewhere to go, in the order {@link #giveReturns} tries:
     * an empty slot in a crew port's chest, the bound chest or a storage chest of the net, a bound digital network that is online,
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
        if (NetStock.hasEmptySlot(player.server, StorageNets.netOfPlayer(player.server, player.getUUID()))) {
            return true;
        }
        for (BuildJob.Hand hand : job.hands()) {
            if (hand.homePort != null && (hasEmptySlot(portChest(level, hand.homePort))
                    || NetStock.hasEmptySlot(player.server, StorageNets.netOfPort(level, hand.homePort)))) {
                return true;
            }
        }
        DigitalLink link = ItemSource.linkOf(player);
        return link != null && link.bound() && DigitalNetworks.online(level, link);
    }

    private static boolean hasEmptySlot(ItemAccess container) {
        return container != null && container.hasEmptySlot();
    }

    private static boolean boundChestTagged(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand) {
        if (hand != null && hand.homePort != null) {
            return level.getBlockEntity(hand.homePort) instanceof com.wrights.block.WrightportBlockEntity port
                    && port.supplyChest() != null && StorageNets.tagAt(level, port.supplyChest()) != null;
        }
        ServerLevel stored = supplyLevel(level, player, job);
        return stored != null && job.supplyPos() != null && StorageNets.tagAt(stored, job.supplyPos()) != null;
    }


    static void giveBack(ServerLevel level, ServerPlayer player, BuildJob job, Item item) {
        ItemStack stack = new ItemStack(item);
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
        return id == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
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
