package com.wrights.job;

import com.wrights.platform.Chunks;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The places where the crystals of a harvest can stand: the six sides of each block they grow on. A harvest looks at these
 * few places often, and at its whole area only now and then.
 */
final class HarvestSpots {
    private final LongLinkedOpenHashSet spots = new LongLinkedOpenHashSet();
    /** Crystals the wrights came for and could not take. */
    private final LongOpenHashSet left = new LongOpenHashSet();
    private int leftUntil;
    private int refreshAt = Integer.MIN_VALUE;

    /** What is looked after has changed. */
    void forget() {
        refreshAt = Integer.MIN_VALUE;
    }

    /** It starts afresh, also with the crystals that were left alone. */
    void startOver() {
        forget();
        left.clear();
    }

    void leave(BlockPos pos, int now) {
        if (left.isEmpty()) {
            leftUntil = now + HarvestJobs.SKIP_TICKS;
        }
        left.add(pos.asLong());
    }

    /** Finds the places again. Returns how many blocks there are that crystals grow on. */
    int refresh(ServerLevel level, List<int[]> areas, int now) {
        // Not all harvests in the same tick.
        refreshAt = now + HarvestJobs.REFRESH_TICKS + (areas.isEmpty() ? 0 : Math.floorMod(java.util.Arrays.hashCode(areas.getFirst()), 100));
        spots.clear();
        LongOpenHashSet growing = new LongOpenHashSet();
        for (int[] area : areas) {
            BlockPos min = new BlockPos(area[0], area[1], area[2]);
            BlockPos max = new BlockPos(area[3], area[4], area[5]);
            for (BlockPos block : HarvestJobs.find(level, min, max, HarvestJobs.BUDS)) {
                if (growing.add(block.asLong())) {
                    for (Direction side : Direction.values()) {
                        spots.add(BlockPos.offset(block.asLong(), side));
                    }
                }
            }
            HarvestJobs.find(level, min, max, HarvestJobs.CLUSTERS).forEach(crystal -> spots.add(crystal.asLong()));
        }
        return growing.size();
    }

    /** The full-grown crystals that may be taken, where the world is loaded. */
    List<BlockPos> grown(ServerLevel level, List<int[]> areas, int now, Predicate<BlockPos> may) {
        if (now >= refreshAt) {
            refresh(level, areas, now);
        }
        if (now >= leftUntil) {
            left.clear();
        }
        List<BlockPos> grown = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LevelChunk chunk = null;
        long at = Long.MIN_VALUE;
        for (LongIterator each = spots.iterator(); each.hasNext();) {
            long spot = each.nextLong();
            pos.set(spot);
            long in = Chunks.key(pos);
            if (in != at) {
                at = in;
                chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            }
            if (chunk != null && chunk.getBlockState(pos).is(HarvestJobs.CLUSTERS) && !left.contains(spot) && may.test(pos)) {
                grown.add(pos.immutable());
            }
        }
        return grown;
    }
}
