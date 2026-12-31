package com.wrights.schematic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import com.wrights.job.BuildJob;
import com.wrights.platform.Chunks;

/**
 * Where the jobs are, in squares of 64 by 64 blocks. A job that waits for its ground asks every tick what else is there, and
 * without this it looked at every job of every player on the server.
 */
final class JobPlaces {
    private static final int SQUARE = 6;
    /** A job over more squares than this is looked at by everybody. */
    private static final int MOST_SQUARES = 64;

    private record Placed(int order, BuildJob job, BlockPos min, BlockPos max) {
    }

    private record Square(ResourceKey<Level> dimension, long at) {
    }

    private final Map<Square, List<Placed>> squares = new HashMap<>();
    private final List<Placed> wide = new ArrayList<>();
    private boolean known;
    private int changes;

    void forget() {
        known = false;
    }

    List<BuildJob> near(Collection<BuildJob> jobs, ResourceKey<Level> dimension, BlockPos min, BlockPos max) {
        if (!known || changes != BuildJob.placeChanges()) {
            sort(jobs);
        }
        if (count(min, max) > MOST_SQUARES) {
            return List.copyOf(jobs);
        }
        List<Placed> found = new ArrayList<>();
        add(found, wide, dimension, min, max);
        for (int x = min.getX() >> SQUARE; x <= max.getX() >> SQUARE; x++) {
            for (int z = min.getZ() >> SQUARE; z <= max.getZ() >> SQUARE; z++) {
                add(found, squares.get(new Square(dimension, Chunks.key(x, z))), dimension, min, max);
            }
        }
        if (found.size() < 2) {
            return found.isEmpty() ? List.of() : List.of(found.getFirst().job());
        }
        // One that lies in several squares is found several times.
        return found.stream().sorted(java.util.Comparator.comparingInt(Placed::order)).distinct().map(Placed::job).toList();
    }

    private static void add(List<Placed> found, List<Placed> from, ResourceKey<Level> dimension, BlockPos min, BlockPos max) {
        if (from == null) {
            return;
        }
        for (Placed placed : from) {
            BlockPos one = placed.min();
            BlockPos two = placed.max();
            if (min.getX() <= two.getX() && max.getX() >= one.getX() && min.getY() <= two.getY() && max.getY() >= one.getY()
                    && min.getZ() <= two.getZ() && max.getZ() >= one.getZ() && placed.job().dimension().equals(dimension)) {
                found.add(placed);
            }
        }
    }

    private void sort(Collection<BuildJob> jobs) {
        squares.clear();
        wide.clear();
        known = true;
        changes = BuildJob.placeChanges();
        int order = 0;
        for (BuildJob job : jobs) {
            BlockPos min = job.min();
            BlockPos max = job.boxMax();
            Placed placed = new Placed(order++, job, min, max);
            if (count(min, max) > MOST_SQUARES) {
                wide.add(placed);
                continue;
            }
            for (int x = min.getX() >> SQUARE; x <= max.getX() >> SQUARE; x++) {
                for (int z = min.getZ() >> SQUARE; z <= max.getZ() >> SQUARE; z++) {
                    squares.computeIfAbsent(new Square(job.dimension(), Chunks.key(x, z)), at -> new ArrayList<>()).add(placed);
                }
            }
        }
    }

    private static long count(BlockPos min, BlockPos max) {
        return ((max.getX() >> SQUARE) - (min.getX() >> SQUARE) + 1L) * ((max.getZ() >> SQUARE) - (min.getZ() >> SQUARE) + 1L);
    }
}
