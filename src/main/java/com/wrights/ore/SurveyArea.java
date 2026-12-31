package com.wrights.ore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import com.wrights.drone.WrightHomes;
import com.wrights.platform.Chunks;
import com.wrights.research.ResearchNode;

/** Which chunks round a port wrights survey, and how one flies over a chunk. */
public final class SurveyArea {
    /** Blocks between two lanes of a sweep. */
    private static final int LANE = 4;
    private static final int LANES = 16 / LANE;
    /** From the first block of a lane to its last. */
    private static final double LENGTH = 13;
    private static final double EDGE = 1.5;

    private SurveyArea() {
    }

    /** The project that opens the ring of chunks that far from the port's own, 1 to 3. */
    public static ResearchNode opens(int ring) {
        return ring <= 1 ? ResearchNode.SURVEY : ring == 2 ? ResearchNode.STANDING_ORDER : ResearchNode.DEEP_SCAN;
    }

    /** How many chunks out from the port's own the survey reaches, or -1 without the research. Never past the port's own reach. */
    public static int radius(Predicate<ResearchNode> done) {
        int radius = -1;
        for (int ring = 1; ring <= WrightHomes.PORT_CHUNKS && done.test(opens(ring)); ring++) {
            radius = ring;
        }
        return radius;
    }

    /** The nearest to that chunk first, and always the same order. */
    static Comparator<ChunkPos> nearest(ChunkPos home) {
        return Comparator.<ChunkPos>comparingInt(home::distanceSquared).thenComparingInt(chunk -> Chunks.z(chunk)).thenComparingInt(chunk -> Chunks.x(chunk));
    }

    /** The square of chunks round that one, the nearest first. */
    public static List<ChunkPos> around(ChunkPos home, int radius) {
        List<ChunkPos> chunks = new ArrayList<>();
        int reach = Math.min(radius, WrightHomes.PORT_CHUNKS);
        for (int z = -reach; z <= reach; z++) {
            for (int x = -reach; x <= reach; x++) {
                chunks.add(new ChunkPos(Chunks.x(home) + x, Chunks.z(home) + z));
            }
        }
        chunks.sort(nearest(home));
        return List.copyOf(chunks);
    }

    /** Where a wright is over a chunk: up one lane and down the next. @param done 0 to 1 */
    public static Vec3 sweep(ChunkPos chunk, double y, float done) {
        double way = LANES * LENGTH + (LANES - 1) * LANE;
        double flown = Math.clamp(done, 0F, 1F) * way;
        int lane = Math.min(LANES - 1, (int) (flown / (LENGTH + LANE)));
        double left = flown - lane * (LENGTH + LANE);
        double along = Math.min(left, LENGTH);
        double x = LANE / 2.0 + lane * LANE + Math.max(0, left - LENGTH);
        double z = EDGE + (lane % 2 == 0 ? along : LENGTH - along);
        return new Vec3(chunk.getMinBlockX() + x, y, chunk.getMinBlockZ() + z);
    }
}
