package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.item.ControllerItem;
import com.wrights.network.StoragePayloads;

/**
 * Sends each player who holds a controller their own tagged chests near them, so the client can draw the
 * tags. Only when the list changed, and never another player's chests.
 */
public final class StorageSync {
    /** Chests further away than this are not sent. */
    public static final int RANGE = 96;
    private static final int EVERY_TICKS = 20;
    private static final Map<UUID, List<StoragePayloads.TagView>> SENT = new HashMap<>();

    private StorageSync() {
    }

    public static void reset() {
        SENT.clear();
    }

    /** A player who just came in has nothing yet, whatever they were sent the last time. */
    public static void forget(ServerPlayer player) {
        SENT.remove(player.getUUID());
    }

    /**
     * Whether the player is sent their tags as they change: with the controller in hand, and by the chest they
     * opened last, whose button shows and sets its tag with nothing in hand.
     */
    public static boolean watching(ServerPlayer player) {
        return ControllerItem.isHeld(player) || ChestPlates.atHand(player);
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY_TICKS != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (watching(player)) {
                send(player, false);
            } else {
                // Sent again in full the next time the controller comes out.
                SENT.remove(player.getUUID());
            }
        }
    }

    /** Sends the player their tags now, also when nothing changed: the answer to an edit they just made. */
    public static void push(ServerPlayer player) {
        send(player, true);
    }

    private static void send(ServerPlayer player, boolean always) {
        List<StoragePayloads.TagView> near = near(player);
        if (always || !near.equals(SENT.get(player.getUUID()))) {
            SENT.put(player.getUUID(), near);
            PacketDistributor.sendToPlayer(player, new StoragePayloads.Tags(near));
        }
    }

    /** The player's own tagged chests in their dimension within {@link #RANGE}, nearest first. */
    public static List<StoragePayloads.TagView> near(ServerPlayer player) {
        if (!WrightsConfig.chestSorting()) {
            return List.of();
        }
        BlockPos at = player.blockPosition();
        List<ChestTag> found = new ArrayList<>();
        for (ChestTag chest : StorageLedger.get(player.server).ownedBy(player.getUUID())) {
            if (chest.pos().dimension().equals(player.level().dimension()) && chest.pos().pos().closerThan(at, RANGE)) {
                found.add(chest);
            }
        }
        found.sort(Comparator.comparingDouble(chest -> chest.pos().pos().distSqr(at)));
        List<StoragePayloads.TagView> views = new ArrayList<>();
        for (ChestTag chest : found.subList(0, Math.min(StoragePayloads.MAX_TAGS, found.size()))) {
            views.add(StoragePayloads.TagView.of(chest));
        }
        return views;
    }
}
