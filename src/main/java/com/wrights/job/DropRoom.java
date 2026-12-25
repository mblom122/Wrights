package com.wrights.job;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.NetStock;
import com.wrights.ore.OreOrders;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * Whether there is room for what a block gives, asked before it is dug. It looks where {@link JobSupply#storeReturns}
 * puts things, in the same order. What is dug is stored in the same tick, so nothing is ever on its way and two wrights
 * cannot count on the same room.
 */
public final class DropRoom {
    /** How often a job that waits looks again. */
    private static final int AGAIN_TICKS = 10;
    /** How long an answer of a network is used. What is put in meanwhile is counted off. */
    private static final int KEEP_TICKS = 10;
    /** The most a network is asked about at once. */
    private static final int ASK = 4096;
    /** Drops are partly luck. So many tries show the most that a block usually gives. */
    private static final int TRIES = 60;

    private record Dug(BlockState state, ItemKey tool) {
    }

    /** A kind of item with its components. */
    private record ItemKey(ItemStack one) {
        static ItemKey of(ItemStack stack) {
            return new ItemKey(stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof ItemKey key && ItemStack.isSameItemSameComponents(one, key.one);
        }

        @Override
        public int hashCode() {
            return ItemStack.hashItemAndComponents(one);
        }
    }

    private static final class Answers {
        private int until;
        private final Map<ItemKey, long[]> room = new HashMap<>();
    }

    private static final Map<Dug, List<ItemStack>> GIVES = new HashMap<>();
    private static final Map<DigitalLink, Answers> NETWORKS = new HashMap<>();

    private DropRoom() {
    }

    /** When the server stops, or the drops may have changed. */
    public static void reset() {
        GIVES.clear();
        NETWORKS.clear();
    }

    /** The most of each item that block may give. Something rarer may come too, and then the job keeps it until there is room. */
    static List<ItemStack> gives(ServerLevel level, BlockPos pos, BlockState state, ItemStack tool) {
        if (state.hasBlockEntity()) {
            return Block.getDrops(state, level, pos, level.getBlockEntity(pos), null, tool);
        }
        return GIVES.computeIfAbsent(new Dug(state, ItemKey.of(tool)), key -> {
            Map<ItemKey, Integer> most = new HashMap<>();
            for (int i = 0; i < TRIES; i++) {
                Map<ItemKey, Integer> once = new HashMap<>();
                Block.getDrops(state, level, pos, null, null, tool).forEach(drop -> once.merge(ItemKey.of(drop), drop.getCount(), Integer::sum));
                once.forEach((item, count) -> most.merge(item, count, Math::max));
            }
            return most.entrySet().stream().map(each -> each.getKey().one().copyWithCount(each.getValue())).toList();
        });
    }

    /**
     * Whether all of that fits, and if not what the job waits for.
     *
     * @param port the port whose wright digs, or null for a wright from the player's own port
     * @param bag  whether it may go to the player's bag. An order is about the stock, so its ore may not
     * @return {@link BuildJob#WAIT_NONE} when there is room
     */
    static int wait(ServerLevel level, ServerPlayer player, BuildJob job, @Nullable BlockPos port, List<ItemStack> drops, boolean bag) {
        List<ItemStack> need = new ArrayList<>();
        drops.stream().filter(drop -> !drop.isEmpty()).forEach(drop -> need.add(drop.copy()));
        JobSupply.pourIntoChests(level, player, job, port == null ? null : BuildJob.Hand.of(port), need);
        need.removeIf(ItemStack::isEmpty);
        if (need.isEmpty()) {
            return BuildJob.WAIT_NONE;
        }
        DigitalLink link = ItemSource.linkOf(player);
        boolean linked = link != null && link.bound();
        boolean online = linked && DigitalNetworks.online(level, link);
        if (online) {
            need.removeIf(each -> networkRoom(player, level, link, each) >= each.getCount());
        }
        if (bag && player.isAlive() && !need.isEmpty()) {
            NetStock.pour(ItemAccess.of(new net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper(player.getInventory())), stack -> true, need);
            need.removeIf(ItemStack::isEmpty);
        }
        if (need.isEmpty()) {
            return BuildJob.WAIT_NONE;
        }
        return online ? BuildJob.WAIT_NET_FULL : linked ? BuildJob.WAIT_NET_OFF : BuildJob.WAIT_FULL;
    }

    /** How many of that item the network takes. It is not asked again for each block. */
    public static long networkRoom(ServerPlayer player, ServerLevel level, DigitalLink link, ItemStack stack) {
        int now = level.getServer().getTickCount();
        Answers answers = NETWORKS.computeIfAbsent(link, key -> new Answers());
        if (now >= answers.until || answers.until > now + KEEP_TICKS) {
            answers.room.clear();
            answers.until = now + KEEP_TICKS;
        }
        // What it takes, and when it was asked.
        long[] known = answers.room.get(ItemKey.of(stack));
        if (known == null || known[0] < stack.getCount() && known[1] != now) {
            known = new long[] { DigitalNetworks.insertable(player, level, link, stack.copyWithCount(ASK)), now };
            answers.room.put(ItemKey.of(stack), known);
        }
        return known[0];
    }

    /** So many items went into that network. All kinds share its room. */
    static void stored(DigitalLink link, long amount, boolean all) {
        Answers answers = NETWORKS.get(link);
        if (answers == null) {
            return;
        }
        if (all) {
            answers.room.values().forEach(known -> known[0] -= amount);
        } else {
            answers.room.clear();
        }
    }

    /** Whether a job that waits for room still has to. It looks now and then, and otherwise the answer is yes. */
    static boolean waits(ServerLevel level, ServerPlayer player, BuildJob job) {
        if (level.getServer().getTickCount() % AGAIN_TICKS != 0) {
            return true;
        }
        if (job.roomFor.isEmpty()) {
            // It waited with something it held, and that is stored. The next block is asked about before it is dug.
            return false;
        }
        int wait = wait(level, player, job, job.roomPort, job.roomFor, !OreOrders.started(player.getServer(), job.id()));
        if (wait != BuildJob.WAIT_NONE) {
            // The network may have gone off, or come back full.
            job.setWaitKind(wait);
            return true;
        }
        job.roomFor = List.of();
        return false;
    }

    static boolean waiting(BuildJob job) {
        return job.waitKind() == BuildJob.WAIT_FULL || job.waitKind() == BuildJob.WAIT_NET_FULL || job.waitKind() == BuildJob.WAIT_NET_OFF;
    }

    /**
     * What a job holds that found no room is stored as soon as there is some.
     *
     * @return false while it still holds something, and then it waits
     */
    static boolean unload(ServerLevel level, ServerPlayer player, com.wrights.schematic.SchematicLibrary library, BuildJob job) {
        if (job.harvestHeld().isEmpty()) {
            return true;
        }
        BuildJob.Hand hand = job.hands().isEmpty() ? null : job.hands().getFirst();
        if (level.getServer().getTickCount() % AGAIN_TICKS == 0) {
            List<ItemStack> held = new ArrayList<>(job.harvestHeld());
            job.harvestHeld().clear();
            HarvestJobs.store(level, player, job, hand, held);
            library.setDirty();
        }
        if (job.harvestHeld().isEmpty()) {
            // A block it waited for before may be dug by now.
            job.roomFor = List.of();
            return true;
        }
        DigitalLink link = ItemSource.linkOf(player);
        int wait = JobSupply.networkOff(level, player) ? BuildJob.WAIT_NET_OFF : link != null && link.bound() ? BuildJob.WAIT_NET_FULL : BuildJob.WAIT_FULL;
        boolean away = JobSupply.chestAway(level, hand);
        if (!waiting(job) && !(away && job.queued() && job.waitKind() == BuildJob.WAIT_CHUNK)) {
            DroneFleet.stall(level, player, library, job, wait);
        }
        job.setWaitKind(away ? BuildJob.WAIT_CHUNK : wait);
        return false;
    }
}
