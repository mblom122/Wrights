package com.wrights.drone.carry;

import java.util.LinkedHashSet;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsMod;
import com.wrights.drone.carry.CarryTrail.Area;
import com.wrights.platform.ChunkFiles;
import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;

/** Tells the carry list which chunks are loaded and which are really on the disk. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class CarrySaves {
    private record Written(ServerLevel level, Area area, Set<Long> numbers) {
    }

    private static final Queue<Written> WRITTEN = new ConcurrentLinkedQueue<>();
    /** Loaded chunks with something to settle. The world is not changed from inside a load. */
    private static final Set<Area> LOADED = new LinkedHashSet<>();

    private CarrySaves() {
    }

    @SubscribeEvent
    public static void onLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            Area area = CarryLedger.area(level, chunk);
            if (!CarryStamps.of(chunk).isEmpty() || CarryLedger.get(level.getServer()).unsettled(area)) {
                LOADED.add(area);
            }
        }
    }

    /** Given to the disk, not on it yet. */
    @SubscribeEvent
    public static void onSave(ChunkDataEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Set<Long> numbers = CarryStamps.of(event.getChunk());
            if (!numbers.isEmpty()) {
                var pos = event.getChunk().getPos();
                WRITTEN.add(new Written(level, new Area(Ids.of(level.dimension()).toString(), Chunks.x(pos), Chunks.z(pos)), numbers));
            }
        }
    }

    /** What a stop left half done is finished before anybody can join, so no block is in two places or in none. */
    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        for (Area area : CarryLedger.get(event.getServer()).open()) {
            ServerLevel level = CarryLedger.level(event.getServer(), area);
            if (level != null) {
                level.getChunk(area.x(), area.z());
                LOADED.add(area);
            }
        }
        settle(event.getServer());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        WRITTEN.clear();
        LOADED.clear();
    }

    /** Before players act in this tick. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTick(ServerTickEvent.Pre event) {
        MinecraftServer server = event.getServer();
        settle(server);
        CarryLedger.get(server).wash(server);
        for (Written written = WRITTEN.poll(); written != null; written = WRITTEN.poll()) {
            Written chunk = written;
            onDisk(chunk.level()).thenCombine(CarryMarks.onDisk(), (chunks, marks) -> null).thenRunAsync(() -> {
                        // After a stop this would run on the disk's own thread.
                        if (server.isSameThread() && server.isRunning()) {
                            CarryLedger.get(server).confirm(chunk.area(), chunk.numbers());
                        }
                    }, server)
                    .exceptionally(failed -> {
                        // Not confirmed: the next save of the chunk tries again.
                        WrightsMod.LOGGER.warn("Chunk {} may not be saved", chunk.area(), failed);
                        return null;
                    });
        }
    }

    private static void settle(MinecraftServer server) {
        if (LOADED.isEmpty()) {
            return;
        }
        for (Area area : Set.copyOf(LOADED)) {
            ServerLevel level = CarryLedger.level(server, area);
            LevelChunk chunk = level == null ? null : level.getChunkSource().getChunkNow(area.x(), area.z());
            if (chunk != null) {
                CarryLedger.get(server).settle(level, chunk);
            }
        }
        // One that is gone again is asked for at its next load.
        LOADED.clear();
    }

    /** Done when everything given to the disk so far is there. Does not hold up the server. */
    private static CompletableFuture<Void> onDisk(ServerLevel level) {
        var chunks = level.getChunkSource().chunkMap;
        if (chunks.chunkScanner() instanceof IOWorker worker) {
            return worker.synchronize(true);
        }
        // Another mod writes the chunks.
        ChunkFiles.await(level);
        return CompletableFuture.completedFuture(null);
    }
}
