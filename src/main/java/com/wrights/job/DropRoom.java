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
import com.wrights.logistics.PortStorage;
import com.wrights.ore.OreOrders;
import com.wrights.schematic.SchematicLibrary;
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
     * @param bag  whether it may go to the player's bag when the port may use that. An order is about the stock, so its ore may not
     * @return {@link BuildJob#WAIT_NONE} when there is room
     */
    static int wait(ServerLevel level, ServerPlayer player, BuildJob job, @Nullable BlockPos port, List<ItemStack> drops, boolean bag) {
        PortStorage storage = port == null ? null : PortStorage.of(level, JobSupply.store(level, job, port));
        if (storage != null && storage.gone()) {
            // What it held goes to the player.
            storage = null;
        }
        DigitalLink link = storage == null ? ItemSource.linkOf(player) : storage.link(player);
        if (storage != null) {
            PortStorage.Problem missing = storage.missing(link);
            if (missing != PortStorage.Problem.OK) {
                return kind(missing);
            }
        }
        List<ItemStack> need = new ArrayList<>();
        drops.stream().filter(drop -> !drop.isEmpty()).forEach(drop -> need.add(drop.copy()));
        BuildJob.Hand hand = port == null ? null : BuildJob.Hand.of(port);
        if (JobSupply.waitsForChest(level, player, job, hand, need)) {
            return BuildJob.WAIT_CHUNK;
        }
        JobSupply.pourIntoChests(level, player, job, hand, need);
        need.removeIf(ItemStack::isEmpty);
        if (need.isEmpty()) {
            return BuildJob.WAIT_NONE;
        }
        boolean linked = link != null && link.bound();
        boolean online = linked && DigitalNetworks.online(level, link);
        if (online) {
            need.removeIf(each -> networkRoom(player, level, link, each) >= each.getCount());
        }
        if (bag && (storage == null || storage.bag()) && player.isAlive() && !need.isEmpty()) {
            NetStock.pour(ItemAccess.of(new net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper(player.getInventory())), stack -> true, need);
            need.removeIf(ItemStack::isEmpty);
        }
        if (need.isEmpty()) {
            return BuildJob.WAIT_NONE;
        }
        return storage != null ? kind(storage.refusal(link, need)) : online ? BuildJob.WAIT_NET_FULL : linked ? BuildJob.WAIT_NET_OFF : BuildJob.WAIT_FULL;
    }

    /** What a job waits for when a port cannot use its storage. */
    public static int kind(PortStorage.Problem problem) {
        return switch (problem) {
            case OK -> BuildJob.WAIT_NONE;
            case NO_CHEST -> BuildJob.WAIT_NO_CHEST;
            case CHEST_GONE -> BuildJob.WAIT_CHEST_GONE;
            case CHEST_SHUT -> BuildJob.WAIT_CHEST_SHUT;
            case CHEST_FULL -> BuildJob.WAIT_CHEST_FULL;
            case CHEST_REFUSES -> BuildJob.WAIT_CHEST_REFUSES;
            case NO_NETWORK -> BuildJob.WAIT_NO_NETWORK;
            case NET_OFF -> BuildJob.WAIT_NET_OFF;
            case NET_FULL -> BuildJob.WAIT_NET_FULL;
            case NOTHING -> BuildJob.WAIT_NO_STORAGE;
            case FULL -> BuildJob.WAIT_FULL;
            case AWAY -> BuildJob.WAIT_CHUNK;
            case NO_NET_CHEST -> BuildJob.WAIT_NO_NET_CHEST;
        };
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

    /** Whether a job that waits for room still has to. {@link #unload} has looked for room in this tick. */
    static boolean waits(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (!job.portWaits.isEmpty() && level.getServer().getTickCount() % AGAIN_TICKS == 0) {
            CrewHomes.toRoom(level, player, job);
        }
        if (job.portWaits.isEmpty() || anyFree(job)) {
            return false;
        }
        if (job.hands().isEmpty()) {
            if (job.crewQuota() > 0 && !JobManager.instant(player)) {
                // Its wrights are gone. Whoever has room may come.
                return false;
            }
        } else if (relieved(player, library, job)) {
            return false;
        }
        // The network may have gone off, or come back full.
        job.setWaitKind(first(job));
        return true;
    }

    /** Whether what a wright of that port digs has nowhere to go. All that dig for a standing order fill the same storage, so moving does not help them. */
    static boolean full(ServerLevel level, BuildJob job, @Nullable BlockPos port) {
        return !job.portWaits.isEmpty() && (job.portWaits.containsKey(port) || port != null && OreOrders.port(level.getServer(), job.id()) != null);
    }

    /** A wright of the job whose port has room. */
    private static boolean anyFree(BuildJob job) {
        return job.hands().stream().anyMatch(hand -> !job.portWaits.containsKey(hand.homePort));
    }

    /** Free wrights whose port has room take over from a crew that has none. */
    private static boolean relieved(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        return CrewRoster.usesDrones(job) && !job.undoing() && CrewRoster.relieveDry(player, library, job);
    }

    private static int first(BuildJob job) {
        return job.hands().stream().map(hand -> job.portWaits.get(hand.homePort)).filter(java.util.Objects::nonNull).findFirst()
                .orElseGet(() -> job.portWaits.values().iterator().next()).kind();
    }

    static boolean waiting(BuildJob job) {
        return BuildJob.storageWait(job.waitKind()) != null || job.waitKind() == BuildJob.WAIT_CHUNK && job.queued() && (job.holds() || !job.portWaits.isEmpty());
    }

    /** Looks for room again for every port that waits for some. */
    private static void look(ServerLevel level, ServerPlayer player, BuildJob job) {
        boolean bag = !OreOrders.started(player.getServer(), job.id());
        boolean freed = false;
        for (Map.Entry<BlockPos, BuildJob.PortWait> each : new ArrayList<>(job.portWaits.entrySet())) {
            List<ItemStack> held = job.portHeld().get(each.getKey());
            int kind = wait(level, player, job, each.getKey(), held != null ? held : each.getValue().need(), bag);
            if (kind == BuildJob.WAIT_NONE && held == null) {
                job.portWaits.remove(each.getKey());
                freed = true;
            } else if (kind != BuildJob.WAIT_NONE) {
                job.portWaits.put(each.getKey(), new BuildJob.PortWait(kind, each.getValue().need()));
            }
        }
        if (freed) {
            com.wrights.network.BlueprintNetwork.syncJobs(player);
        }
    }

    /**
     * What a job holds that found no room is stored as soon as there is some, each port's where that port may. Wrights of
     * other ports go on meanwhile.
     *
     * @return false while the job has to wait with something it holds
     */
    static boolean unload(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job) {
        boolean now = level.getServer().getTickCount() % AGAIN_TICKS == 0;
        // Only what no port keeps for itself: from the player's own wrights, or from before ports kept their own.
        BuildJob.Hand loose = job.hands().stream().filter(hand -> hand.homePort == null || PortStorage.of(level, hand.homePort).bag()).findFirst()
                .orElse(job.hands().isEmpty() ? null : job.hands().getFirst());
        if (now && job.holds()) {
            List<ItemStack> held = new ArrayList<>(job.harvestHeld());
            job.harvestHeld().clear();
            Map<BlockPos, List<ItemStack>> ports = job.takePortHeld();
            HarvestJobs.store(level, player, job, loose, held);
            ports.forEach((port, stacks) -> {
                HarvestJobs.store(level, player, job, BuildJob.Hand.of(port), stacks);
                if (!job.portHeld().containsKey(port)) {
                    // A block it waited for before may be dug by now.
                    job.portWaits.remove(port);
                }
            });
            library.setDirty();
            if (!job.holds()) {
                job.portWaits.clear();
            }
        }
        if (now && !job.portWaits.isEmpty()) {
            look(level, player, job);
        }
        if (!job.holds()) {
            job.onlyHeld = false;
            return true;
        }
        job.portHeld().forEach((port, stacks) -> job.portWaits.computeIfAbsent(port, key -> {
            int kind = wait(level, player, job, key, stacks, false);
            return new BuildJob.PortWait(kind == BuildJob.WAIT_NONE ? BuildJob.WAIT_FULL : kind, List.of());
        }));
        int wait;
        if (!job.harvestHeld().isEmpty()) {
            DigitalLink link = ItemSource.linkOf(player);
            if (JobSupply.chestAway(level, job, loose)) {
                wait = BuildJob.WAIT_CHUNK;
            } else if (loose != null && loose.homePort != null && !PortStorage.of(level, JobSupply.store(level, job, loose.homePort)).gone()) {
                PortStorage storage = PortStorage.of(level, JobSupply.store(level, job, loose.homePort));
                wait = kind(storage.refusal(storage.link(player), job.harvestHeld()));
            } else {
                wait = JobSupply.networkOff(level, player) ? BuildJob.WAIT_NET_OFF : link != null && link.bound() ? BuildJob.WAIT_NET_FULL : BuildJob.WAIT_FULL;
            }
        } else if (!job.onlyHeld && (anyFree(job) || job.hands().isEmpty() && job.crewQuota() > 0 && !JobManager.instant(player) && job.cursor() < job.total())) {
            return true;
        } else if (!job.onlyHeld && !job.hands().isEmpty() && relieved(player, library, job)) {
            job.setWaitKind(BuildJob.WAIT_NONE);
            return true;
        } else {
            wait = first(job);
        }
        if (!waiting(job)) {
            DroneFleet.stall(level, player, library, job, wait);
        }
        job.setWaitKind(wait);
        return false;
    }

    /** All work is done, but the job still holds something. It says what it waits for. */
    static void keepsHolding(BuildJob job) {
        job.onlyHeld = true;
    }

    /** Whether the port of that wright has room for this. If not, the job remembers what it waits for. */
    static boolean takes(ServerLevel level, ServerPlayer player, BuildJob job, @Nullable BlockPos port, List<ItemStack> drops, boolean bag) {
        int wait = wait(level, player, job, port, drops, bag);
        if (wait == BuildJob.WAIT_NONE) {
            return true;
        }
        job.portWaits.put(port, new BuildJob.PortWait(wait, drops));
        job.setWaitKind(wait);
        return false;
    }
}
