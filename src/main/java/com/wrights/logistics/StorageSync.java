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
    private static final Map<UUID, List<StoragePayloads.WaitView>> SENT_WAITS = new HashMap<>();

    private StorageSync() {
    }

    /** What the player is told of their chests that wait, as it is sent. */
    public static List<StoragePayloads.WaitView> waits(ServerPlayer player) {
        List<StoragePayloads.WaitView> waits = new ArrayList<>();
        StorageWaits.of(player).forEach((pos, wait) -> waits.add(new StoragePayloads.WaitView(pos, wait.reason(),
                java.util.Optional.ofNullable(wait.item()).map(net.minecraft.core.registries.BuiltInRegistries.ITEM::getKey), wait.minutes())));
        StorageLedger ledger = StorageLedger.get(player.level().getServer());
        for (net.minecraft.core.GlobalPos machine : ledger.stopped()) {
            ChestTag tag = ledger.tag(machine);
            if (waits.size() < StorageWaits.MAX_SENT && tag != null && tag.ownedBy(player.getUUID()) && machine.dimension().equals(player.level().dimension())) {
                waits.add(new StoragePayloads.WaitView(machine, WaitReason.STOPPED, Optional.empty()));
            }
        }
        return waits;
    }

    public static void reset() {
        SENT_WAITS.clear();
        SENT.clear();
    }

    /** A player who just came in has nothing yet, whatever they were sent the last time. */
    public static void forget(ServerPlayer player) {
        SENT_WAITS.remove(player.getUUID());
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
                SENT_WAITS.remove(player.getUUID());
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
        sendWaits(player, always);
    }

    /** Sends the player their chests that wait and why, wherever they stand: the Storage page shows them with no controller in hand too. */
    static void sendWaits(ServerPlayer player, boolean always) {
        List<StoragePayloads.WaitView> waits = waits(player);
        if (always || !waits.equals(SENT_WAITS.get(player.getUUID()))) {
            SENT_WAITS.put(player.getUUID(), waits);
            PacketDistributor.sendToPlayer(player, new StoragePayloads.Waits(waits));
        }
    }

    /** The player's own tagged chests in their dimension within {@link #RANGE}, nearest first. */
    public static List<StoragePayloads.TagView> near(ServerPlayer player) {
        if (!WrightsConfig.chestSorting()) {
            return List.of();
        }
        BlockPos at = player.blockPosition();
        List<ChestTag> found = new ArrayList<>();
        for (ChestTag chest : StorageLedger.get(player.level().getServer()).ownedBy(player.getUUID())) {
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
