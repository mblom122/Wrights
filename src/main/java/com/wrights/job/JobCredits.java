package com.wrights.job;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.network.BlueprintPayloads;
import com.wrights.schematic.SchematicLibrary;

/**
 * Job credits: every block a job places, mines or swaps past its free blocks is paid from its
 * owner's pool. A job whose owner has run out stalls like one that ran out of energy, and
 * starts again by itself once the pool has refilled a little.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class JobCredits {
    /** What the server last said this client's player has, in whole credits. Only read on the client. */
    private static volatile long clientAmount;
    private static volatile long clientPool;

    /** What each online player was last told, so nothing is sent while nothing changes. */
    private static final Map<UUID, long[]> SENT = new HashMap<>();

    private JobCredits() {
    }

    private static long pool() {
        return WrightsConfig.creditPool() * CreditMath.UNIT;
    }

    private static long period() {
        return WrightsConfig.creditRefillMinutes() * 1_200L;
    }

    private static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /** True when this player's jobs are paid from credits at all. */
    private static boolean pays(ServerPlayer player) {
        return WrightsConfig.jobCredits() && !CellPlacement.freePlace(player) && !JobManager.instant(player);
    }

    /**
     * Called at the top of a job's tick. True while the job has to stand still for credits; the
     * tick then does nothing more. Stalls a running job whose owner has run out, and lets a
     * stalled one go again once the pool is a hundredth full.
     */
    static boolean hold(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (player == null || job.finished() || job.undoing()) {
            return false;
        }
        boolean stalled = job.waitKind() == BuildJob.WAIT_CREDITS;
        if (!pays(player)) {
            if (stalled) {
                release(library, job);
            }
            return false;
        }
        long pool = pool();
        long have = CreditLedger.get(player.level().getServer()).amount(player.getUUID(), now(player.level().getServer()), pool, period());
        if (stalled) {
            if (have < CreditMath.resumeAt(pool)) {
                job.setQueued(true);
                return true;
            }
            release(library, job);
            return false;
        }
        // A job still inside its free blocks runs whatever the pool holds.
        if (have > 0L || job.placed() < WrightsConfig.creditFreeBlocks()) {
            return false;
        }
        DroneFleet.stall(level, player, library, job, BuildJob.WAIT_CREDITS);
        return true;
    }

    private static void release(SchematicLibrary library, BuildJob job) {
        job.setWaitKind(BuildJob.WAIT_NONE);
        job.setQueued(false);
        library.setDirty();
    }

    /**
     * Called after a job's tick: charges its owner for the blocks placed since the last charge.
     * Blocks placed for free (creative, a Creative Controller, credits switched off) are marked
     * as charged, so they are not billed later.
     */
    static void charge(MinecraftServer server, BuildJob job) {
        int placed = job.placed();
        int mark = job.creditMark();
        if (placed == mark) {
            return;
        }
        job.setCreditMark(placed);
        if (placed < mark || job.undoing() || !WrightsConfig.jobCredits()) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(job.owner());
        if (player != null && !pays(player)) {
            return;
        }
        int crew = Math.max(1, job.hands().size());
        long cost = CreditMath.cost(mark, placed, WrightsConfig.creditFreeBlocks(), crew, WrightsConfig.creditCrewPercent());
        if (cost > 0L) {
            CreditLedger.get(server).spend(job.owner(), cost, now(server), pool(), period());
        }
    }

    /** Whole credits this client's player has. */
    public static long clientAmount() {
        return clientAmount;
    }

    /** Whole credits in this client's full pool, or 0 while the server has credits switched off. */
    public static long clientPool() {
        return clientPool;
    }

    public static void acceptClient(long amount, long pool) {
        clientAmount = Math.max(0L, amount);
        clientPool = Math.max(0L, pool);
    }

    /** Tells the player what their pool holds, if that changed since they were last told. */
    private static void sync(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        long pool = 0L;
        long amount = 0L;
        if (WrightsConfig.jobCredits()) {
            pool = WrightsConfig.creditPool();
            amount = CreditLedger.get(server).amount(player.getUUID(), now(server), pool(), period()) / CreditMath.UNIT;
        }
        long[] last = SENT.get(player.getUUID());
        if (last != null && last[0] == amount && last[1] == pool) {
            return;
        }
        SENT.put(player.getUUID(), new long[] {amount, pool});
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.CreditSync(amount, pool));
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) {
            sync(player);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SENT.remove(player.getUUID());
            sync(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }
}
