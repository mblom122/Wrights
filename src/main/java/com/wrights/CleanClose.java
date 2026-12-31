package com.wrights;

import java.util.Map;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

import com.wrights.platform.Chunks;

/**
 * Keeps a world from hanging at "Saving worlds" when it is closed right after a far trip. Minecraft closes each level
 * with a tick that has no time limit. A chunk that was dropped and then wanted again still has its old unloading in the
 * queue. That one puts itself back until the chunk is made, but the chunk waits for work that only the same thread can do.
 *
 * <p>So while the server closes, a small job is put in the same queue now and then. It does some of the waiting chunk work,
 * and only when a chunk is still being made. No chunk is asked for, and nothing is done when the close goes well.
 */
public final class CleanClose {
    /** After this the close goes on as it does without the mod. */
    static final long LONGEST = 60_000_000_000L;
    private static final long SLICE = 5_000_000L;

    private static volatile AtomicBoolean closing = new AtomicBoolean();
    private static volatile boolean helped;

    private CleanClose() {
    }

    /** From the server stopping event, before the players are taken out. */
    public static void start(MinecraftServer server) {
        AtomicBoolean on = new AtomicBoolean(true);
        closing.set(false);
        closing = on;
        try {
            for (ServerLevel level : server.getAllLevels()) {
                help(level, on);
            }
        } catch (RuntimeException e) {
            on.set(false);
            WrightsMod.LOGGER.warn("Cannot look after the closing of the world", e);
        }
    }

    /** @return whether it had to help */
    public static boolean stop() {
        closing.set(false);
        boolean did = helped;
        helped = false;
        if (did) {
            WrightsMod.LOGGER.info("The world was closed while some chunks were still being made. They were finished first.");
        }
        return did;
    }

    private static void help(ServerLevel level, AtomicBoolean on) {
        ChunkMap map = level.getChunkSource().chunkMap;
        Queue<Runnable> unloads = ObfuscationReflectionHelper.getPrivateValue(ChunkMap.class, map, "unloadQueue");
        Map<Long, ChunkHolder> chunks = ObfuscationReflectionHelper.getPrivateValue(ChunkMap.class, map, "updatingChunkMap");
        AtomicBoolean waiting = new AtomicBoolean();
        Runnable work = () -> {
            waiting.set(false);
            // An empty queue ends the tick by itself.
            if (on.get() && !unloads.isEmpty() && chunks.values().stream().anyMatch(chunk -> Chunks.beingMade(chunk))) {
                helped = true;
                work(level);
            }
        };
        long end = System.nanoTime() + LONGEST;
        // Only the server's own thread touches the chunks. This one just puts the job in the queue, which takes jobs from any thread.
        Thread.ofPlatform().daemon().name("Wrights world closing").start(() -> {
            while (on.get() && System.nanoTime() < end) {
                // An empty queue is left empty, or this job would itself be work that the closing waits for.
                if (!unloads.isEmpty() && waiting.compareAndSet(false, true)) {
                    unloads.add(work);
                }
                LockSupport.parkNanos(SLICE);
            }
        });
    }

    private static void work(ServerLevel level) {
        long end = System.nanoTime() + SLICE;
        do {
            if (!level.getChunkSource().pollTask()) {
                LockSupport.parkNanos(100_000L);
            }
        } while (System.nanoTime() < end);
    }
}
