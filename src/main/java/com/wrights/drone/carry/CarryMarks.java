package com.wrights.drone.carry;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;

import com.wrights.drone.WrightHomes;
import com.wrights.drone.carry.CarryLedger.Change;
import com.wrights.drone.carry.CarryTrail.Spot;
import com.wrights.logistics.ChestSpots;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulFleet;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageSync;

/**
 * The storage tag of a chest that is carried. Tags are kept in the storage list by place, so a tag is taken off
 * there at the lift, kept in the carry list with the block, and put on again where the chest is set down.
 *
 * <p>The storage list is a file of its own. It is written at once after each move, and the carry list forgets a
 * move only after that write ({@link #onDisk}), so after a stop one of the two always has the tag.
 */
final class CarryMarks {
    private CarryMarks() {
    }

    /**
     * What a lift found.
     *
     * @param before the tag as it was, or null
     * @param half where the other half of a double chest stands: it stays, and so does the tag
     * @param data the tag to carry, or null
     */
    record Taken(@Nullable ChestTag before, @Nullable BlockPos half, @Nullable CompoundTag data) {
        /** The chest was not lifted after all. */
        void giveBack(ServerLevel level) {
            if (data == null) {
                return;
            }
            MinecraftServer server = level.getServer();
            StorageLedger ledger = StorageLedger.get(server);
            // The very same one, also in a net whose port is not loaded.
            ledger.put(before);
            StorageIndex.look(server, ledger, before.pos());
            tell(server, before.owner());
        }

        /** The chest is out of the world. */
        void gone(ServerLevel level, BlockPos pos) {
            if (before == null) {
                return;
            }
            MinecraftServer server = level.getServer();
            if (half != null) {
                StorageLedger ledger = StorageLedger.get(server);
                GlobalPos stays = GlobalPos.of(level.dimension(), half);
                ledger.remove(before.pos());
                ledger.put(before.at(stays, null));
                if (!before.pos().equals(stays)) {
                    HaulFleet.endAt(server, before.pos());
                }
                StorageIndex.look(server, ledger, stays);
                tell(server, before.owner());
            }
            write(server);
        }
    }

    /** Takes the tag off a chest that is about to be lifted. */
    static Taken take(ServerLevel level, BlockPos pos) {
        ChestTag before = StorageNets.tagAt(level, pos);
        if (before == null) {
            return new Taken(null, null, null);
        }
        BlockPos half = ChestSpots.partner(level, pos);
        return half != null ? new Taken(before, half, null) : new Taken(before, null, StorageNets.takeTag(level, pos));
    }

    /** Puts the tag on the chest that was just set down. False when it could not have it. */
    static boolean put(ServerLevel level, BlockPos pos, Change drop) {
        MinecraftServer server = level.getServer();
        UUID id = drop.entry().id();
        if (!StorageNets.putTag(level, pos, drop.entry().mark())) {
            CarryLedger.get(server).forgetMark(id, drop.number());
            return false;
        }
        write(server);
        // Once it is there, the storage list alone decides: the player may change the tag or take it off.
        onDisk().thenRunAsync(() -> {
            if (server.isSameThread() && server.isRunning()) {
                CarryLedger.get(server).forgetMark(id, drop.number());
            }
        }, server);
        return true;
    }

    // After a stop: the chunk is loaded, and the storage list may be older or newer than it.

    /** A chest that was set down here never reached the disk. Its tag may have. */
    @Nullable
    static CompoundTag takeFrom(ServerLevel level, Spot spot) {
        CompoundTag mark = StorageNets.takeTag(level, pos(spot));
        return mark.isEmpty() ? null : mark;
    }

    /** Drops a tag that is left at a place where no chest stands now. */
    static void lookAt(ServerLevel level, Spot spot) {
        ChestTag tag = StorageNets.tagAt(level, pos(spot));
        if (tag != null) {
            StorageIndex.look(level.getServer(), StorageLedger.get(level.getServer()), tag.pos());
        }
    }

    /** The chest reached the disk and its tag may not have. A tag that is there is newer and stays. */
    static void putAfterStop(ServerLevel level, Spot spot, CompoundTag mark) {
        BlockPos pos = pos(spot);
        if (StorageNets.tagAt(level, pos) != null) {
            return;
        }
        // Only a loaded port is found, and at the start none may be.
        int reach = WrightHomes.PORT_CHUNKS;
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                level.getChunk((pos.getX() >> 4) + x, (pos.getZ() >> 4) + z);
            }
        }
        StorageNets.putTag(level, pos, mark);
    }

    /** Hands the storage list to the thread that writes such files. */
    private static void write(MinecraftServer server) {
        StorageLedger.get(server).save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(StorageLedger.DATA_ID + ".dat").toFile(),
                server.registryAccess());
    }

    /** Done when every list handed over so far is written. Does not hold up the server. */
    static CompletableFuture<Void> onDisk() {
        CompletableFuture<Void> done = new CompletableFuture<>();
        IOUtilities.withIOWorker(() -> done.complete(null));
        return done;
    }

    private static void tell(MinecraftServer server, UUID owner) {
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) {
            StorageSync.push(player);
        }
    }

    private static BlockPos pos(Spot spot) {
        return new BlockPos(spot.x(), spot.y(), spot.z());
    }
}
