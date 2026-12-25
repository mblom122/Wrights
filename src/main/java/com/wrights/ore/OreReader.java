package com.wrights.ore;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.ints.IntArrayList;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import com.wrights.blueprint.OreScan;

/**
 * Reads the ores of whole chunks, one after another, a little each tick. Everyone shares one reader, so many surveys
 * take longer and never cost more. A chunk is read whole or not at all: from the start again when it was loaded anew
 * on the way, and given up when it is no longer loaded. It never loads one itself.
 */
public final class OreReader {
    /** Where chunks come from. Null for one that is not loaded. */
    @FunctionalInterface
    public interface Chunks {
        @Nullable
        LevelChunk get(ServerLevel level, OrePlace place);
    }

    @FunctionalInterface
    public interface Result {
        /**
         * @param ores    what is in the chunk, or null when it is not loaded
         * @param touched whether its ores changed while it was read, so it should be read again
         */
        void read(@Nullable OreChunk ores, boolean touched);

        /** The same, with where the blocks of each kind are, as {@link Veins#cell} counts them. */
        default void read(@Nullable OreChunk ores, Map<String, int[]> cells, boolean touched) {
            read(ores, touched);
        }
    }

    private static final class Task {
        private final ServerLevel level;
        private final OrePlace place;
        private final Result result;
        @Nullable
        private LevelChunk chunk;
        private int section;
        private Map<String, IntArrayList> found = new HashMap<>();
        private boolean touched;

        private Task(ServerLevel level, OrePlace place, Result result) {
            this.level = level;
            this.place = place;
            this.result = result;
        }
    }

    private final Chunks chunks;
    private final Deque<Task> tasks = new ArrayDeque<>();

    public OreReader(Chunks chunks) {
        this.chunks = chunks;
    }

    public void add(ServerLevel level, OrePlace place, Result result) {
        tasks.add(new Task(level, place, result));
    }

    /** An ore in that chunk came or went. */
    public void touched(OrePlace place) {
        for (Task task : tasks) {
            if (task.chunk != null && task.place.equals(place)) {
                task.touched = true;
            }
        }
    }

    void clear() {
        tasks.clear();
    }

    /** Once a tick. Reads one section at most; those that hold no ore at all are told apart at a glance and cost nothing. */
    public void step() {
        Task task = tasks.peek();
        if (task == null) {
            return;
        }
        LevelChunk chunk = chunks.get(task.level, task.place);
        if (chunk == null) {
            tasks.remove();
            task.result.read(null, Map.of(), false);
            return;
        }
        if (chunk != task.chunk) {
            task.chunk = chunk;
            task.section = 0;
            task.found = new HashMap<>();
        }
        while (task.section < chunk.getSectionsCount()) {
            LevelChunkSection section = chunk.getSection(task.section++);
            if (!section.hasOnlyAir() && section.maybeHas(OreScan::ore)) {
                read(section, (task.section - 1) * 16, task.found);
                if (task.section < chunk.getSectionsCount()) {
                    return;
                }
            }
        }
        tasks.remove();
        Map<String, int[]> cells = new HashMap<>();
        task.found.forEach((kind, at) -> cells.put(kind, at.toIntArray()));
        task.result.read(OreChunk.of(task.level.getGameTime(), cells), cells, task.touched);
    }

    private static void read(LevelChunkSection section, int bottom, Map<String, IntArrayList> found) {
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    String kind = OreKinds.of(section.getBlockState(x, y, z));
                    if (kind != null) {
                        found.computeIfAbsent(kind, name -> new IntArrayList()).add(Veins.cell(x, bottom + y, z));
                    }
                }
            }
        }
    }
}
