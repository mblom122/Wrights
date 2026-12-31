package com.wrights.job;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import com.wrights.WrightsMod;
import com.wrights.platform.Chunks;
import com.wrights.platform.Nbt;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Keeps the list of jobs and the world together on the disk. The game leaves out a chunk it has saved in the last ten
 * seconds, also when it saves everything. The list then said that blocks were done which the saved chunk did not have, and
 * after a crash the job was finished with holes in it.
 *
 * <p>So when a list is saved, the chunks that jobs have changed and the game left out are saved too, and the list goes to the
 * disk after them. A crash in between leaves the older list, and a job that finds a block already done just goes on.
 *
 * <ol>
 * <li>{@link #write} takes down the list and the chunks changed since each was saved;
 * <li>when the game has saved the level, {@link #saveChunks} hands over those it left out, a few in a tick if there are many;
 * <li>{@link #hand} gives the list to the thread that writes files, which first waits for the chunks.
 * </ol>
 *
 * The server's own thread never waits for the disk here.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class JobSaves {
    /** The longest time in one tick. One chunk is always saved, so it gets done. */
    static final long SLICE = 5_000_000L;
    /** A chunk that is being put away is saved by the game. It is looked for this many ticks. */
    private static final int AWAY = 20;
    /** After this the list is written anyway: the disk is stuck or another mod writes the chunks. */
    private static final long LONGEST = 30L;

    /** Chunks a job has changed since they were saved. */
    private static final Map<ServerLevel, LongOpenHashSet> CHANGED = new IdentityHashMap<>();
    /** Those that the waiting lists need. Every level that had a change is here, also when nothing is left to save in it. */
    private static final Map<ServerLevel, LongOpenHashSet> NEEDED = new IdentityHashMap<>();
    /** Lists that wait for their chunks. A newer one of the same file takes the place of the older. */
    private static final Map<File, Waiting> LISTS = new LinkedHashMap<>();
    private static final List<CompletableFuture<Void>> WRITES = new ArrayList<>();
    /** Told when the waiting lists are written. */
    private static final List<CompletableFuture<Void>> TELL = new ArrayList<>();
    /** Changed by the tests only. */
    static long slice = SLICE;
    private static int ticks;
    private static long spent;
    private static long longest;
    private static int saved;
    private static Cost last = new Cost(0, 0, 0L, 0L);

    /** What is saved so far, and what puts the rest into it on the thread that writes files. */
    private record Waiting(CompoundTag tag, Consumer<CompoundTag> rest) {
    }

    /** What the last list took besides the game's own saving: extra chunks, over how many ticks, and time on the server's thread. */
    public record Cost(int chunks, int ticks, long nanos, long longest) {
    }

    private JobSaves() {
    }

    // ------------------------------------------------------------------ what jobs change

    /** A job, or a wright carrying things, has changed this block or what is in it. */
    public static void changed(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server) || !server.getServer().isSameThread()) {
            return;
        }
        LongOpenHashSet chunks = CHANGED.computeIfAbsent(server, each -> new LongOpenHashSet());
        int x = pos.getX() >> 4;
        int z = pos.getZ() >> 4;
        chunks.add(Chunks.key(x, z));
        // At the edge the block beside it may have changed too: the other half of a chest, a fence, a door.
        int inX = pos.getX() & 15;
        int inZ = pos.getZ() & 15;
        if (inX == 0 || inX == 15) {
            beside(server, chunks, inX == 0 ? x - 1 : x + 1, z);
        }
        if (inZ == 0 || inZ == 15) {
            beside(server, chunks, x, inZ == 0 ? z - 1 : z + 1);
        }
    }

    private static void beside(ServerLevel level, LongOpenHashSet chunks, int x, int z) {
        if (level.hasChunk(x, z)) {
            chunks.add(Chunks.key(x, z));
        }
    }

    public static void changed(BlockEntity entity) {
        changed(entity.getLevel(), entity.getBlockPos());
    }

    /** The chunk is handed to the disk with all that is in it now. */
    @SubscribeEvent
    public static void onChunkSave(ChunkDataEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()) {
            long chunk = Chunks.key(event.getChunk().getPos());
            for (Map<ServerLevel, LongOpenHashSet> each : List.of(CHANGED, NEEDED)) {
                LongOpenHashSet chunks = each.get(level);
                if (chunks != null) {
                    chunks.remove(chunk);
                }
            }
        }
    }

    // ------------------------------------------------------------------ saving

    /**
     * Saves a list as {@link SavedData#save(File, HolderLookup.Provider)} does, but after the chunks it tells about.
     *
     * @param save puts the list into a tag. What it gives back puts the rest into a copy of that tag, on another thread:
     *             only for what never changes, as it takes no time from the server
     */
    public static void write(SavedData list, File file, Function<CompoundTag, Consumer<CompoundTag>> save) {
        if (!list.isDirty()) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        CompoundTag data = new CompoundTag();
        Consumer<CompoundTag> rest = save.apply(data);
        tag.put("data", data);
        NbtUtils.addCurrentDataVersion(tag);
        // Written later by another thread, so nothing in it may still be in use.
        LISTS.put(file, new Waiting(tag.copy(), rest));
        list.setDirty(false);
        CHANGED.forEach((level, chunks) -> NEEDED.computeIfAbsent(level, each -> new LongOpenHashSet()).addAll(chunks));
        CHANGED.clear();
        ticks = 0;
    }

    /** The game has saved this level, and left out what it saved a moment ago. */
    @SubscribeEvent
    public static void onLevelSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level && !LISTS.isEmpty()) {
            // The game itself may wait for the lists right after this, so they must not wait for a later tick when all is saved.
            saveChunks(level, System.nanoTime() + slice);
            handWhenDone();
        }
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (LISTS.isEmpty()) {
            return;
        }
        ticks++;
        long end = System.nanoTime() + slice;
        for (ServerLevel level : List.copyOf(NEEDED.keySet())) {
            saveChunks(level, end);
        }
        handWhenDone();
    }

    private static void saveChunks(ServerLevel level, long end) {
        LongOpenHashSet needed = NEEDED.get(level);
        if (needed == null || needed.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        // No tick comes after this one when the server stops or a player's own world is paused, so there all is saved at once.
        boolean bounded = level.getServer().isRunning() && !level.getServer().isPaused();
        LongOpenHashSet away = new LongOpenHashSet();
        boolean any = false;
        // Saving a chunk takes it out of the set, so this goes over a copy.
        for (LongIterator each = new LongOpenHashSet(needed).iterator(); each.hasNext();) {
            long at = each.nextLong();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
            if (chunk == null) {
                away.add(at);
            } else if (chunk.isUnsaved()) {
                if (bounded && any && System.nanoTime() > end) {
                    break;
                }
                any = true;
                save(level, chunk);
            }
            needed.remove(at);
        }
        if (ticks < AWAY) {
            needed.addAll(away);
        }
        long took = System.nanoTime() - start;
        spent += took;
        longest = Math.max(longest, took);
    }

    /** As the game does it, without its ten seconds. */
    private static void save(ServerLevel level, LevelChunk chunk) {
        try {
            level.getPoiManager().flush(chunk.getPos());
            chunk.setUnsaved(false);
            CompoundTag tag = ChunkSerializer.write(level, chunk);
            NeoForge.EVENT_BUS.post(new ChunkDataEvent.Save(chunk, level, tag));
            WRITES.add(level.getChunkSource().chunkMap.write(chunk.getPos(), tag));
            saved++;
        } catch (RuntimeException e) {
            // The game tries again, and says so if it cannot either.
            chunk.setUnsaved(true);
            WrightsMod.LOGGER.warn("Could not save chunk {} together with the jobs", chunk.getPos(), e);
        }
    }

    private static void handWhenDone() {
        if (NEEDED.values().stream().allMatch(LongOpenHashSet::isEmpty)) {
            hand(true);
        }
    }

    private static void hand(boolean wait) {
        List<CompletableFuture<Void>> before = new ArrayList<>(WRITES);
        for (ServerLevel level : NEEDED.keySet()) {
            // Also those the game has handed over itself. Another mod may write the chunks: then only ours are known.
            if (wait && level.getChunkSource().chunkMap.chunkScanner() instanceof IOWorker worker) {
                before.add(worker.synchronize(false));
            }
        }
        Map<File, Waiting> lists = new LinkedHashMap<>(LISTS);
        List<CompletableFuture<Void>> tell = List.copyOf(TELL);
        CompletableFuture<Void> chunks = wait ? CompletableFuture.allOf(before.toArray(CompletableFuture[]::new)) : CompletableFuture.completedFuture(null);
        // The game waits for this thread when the server stops or everything must be on the disk.
        IOUtilities.withIOWorker(() -> {
            try {
                chunks.get(LONGEST, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                WrightsMod.LOGGER.warn("Some chunks may not be saved. The jobs are saved without them", e);
            }
            lists.forEach((file, list) -> {
                try {
                    list.rest().accept(Nbt.getCompound(list.tag(), "data"));
                    IOUtilities.writeNbtCompressed(list.tag(), file.toPath());
                } catch (IOException | RuntimeException e) {
                    // Nothing may get out of here, or the game would never save such a file again.
                    WrightsMod.LOGGER.error("Could not save {}", file, e);
                }
            });
            tell.forEach(done -> done.complete(null));
        });
        last = new Cost(saved, ticks + 1, spent, longest);
        LISTS.clear();
        NEEDED.clear();
        WRITES.clear();
        TELL.clear();
        saved = 0;
        spent = 0L;
        longest = 0L;
    }

    /** Done when every list saved so far is written, also those that wait for their chunks. Does not hold up the server. */
    public static CompletableFuture<Void> onDisk() {
        CompletableFuture<Void> done = new CompletableFuture<>();
        if (LISTS.isEmpty()) {
            IOUtilities.withIOWorker(() -> done.complete(null));
        } else {
            TELL.add(done);
        }
        return done;
    }

    /** True while a list waits for its chunks. */
    static boolean waiting() {
        return !LISTS.isEmpty();
    }

    static Cost lastCost() {
        return last;
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        if (!LISTS.isEmpty()) {
            // The last save of the game should have handed them over. The chunks are closed by now.
            hand(false);
            IOUtilities.waitUntilIOWorkerComplete();
        }
        CHANGED.clear();
        NEEDED.clear();
    }
}
