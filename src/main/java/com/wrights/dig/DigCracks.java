package com.wrights.dig;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The cracks in the blocks wrights are digging. A crack that nobody keeps up goes away by itself, so a wright that is
 * called home, a job that stops or a block that is swapped never leaves one behind.
 */
public final class DigCracks {
    /** Ticks a crack stays when its wright no longer digs. */
    private static final int KEPT = 2;
    /** Ticks between two pictures of the same crack. */
    private static final int EVERY = 2;

    private static final Map<Integer, Crack> CRACKS = new HashMap<>();
    /** Below zero: players and mobs that break blocks have the numbers above. */
    private static int last = -1;

    private static final class Crack {
        private final ServerLevel level;
        private final BlockPos pos;
        private long seen;
        private long sent = Long.MIN_VALUE / 2;
        private int stage = -1;

        private Crack(ServerLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
        }
    }

    private DigCracks() {
    }

    /** A new crack's number. */
    static int next() {
        last = last <= -1_000_000_000 ? -2 : last - 1;
        return last;
    }

    /** Players within 32 blocks see the block that far broken, 0 to 9. */
    public static void show(int id, ServerLevel level, BlockPos pos, int stage) {
        long now = level.getGameTime();
        Crack crack = CRACKS.computeIfAbsent(id, key -> new Crack(level, pos));
        crack.seen = now;
        if (stage != crack.stage && now - crack.sent >= EVERY) {
            crack.stage = stage;
            crack.sent = now;
            level.destroyBlockProgress(id, pos, stage);
        }
    }

    public static void clear(int id) {
        Crack crack = CRACKS.remove(id);
        if (crack != null) {
            crack.level.destroyBlockProgress(id, crack.pos, -1);
        }
    }

    /** Once each server tick. */
    public static void tick() {
        for (Iterator<Map.Entry<Integer, Crack>> all = CRACKS.entrySet().iterator(); all.hasNext();) {
            Map.Entry<Integer, Crack> entry = all.next();
            Crack crack = entry.getValue();
            if (crack.level.getGameTime() - crack.seen > KEPT) {
                crack.level.destroyBlockProgress(entry.getKey(), crack.pos, -1);
                all.remove();
            }
        }
    }

    /** The world closes. */
    public static void forget() {
        CRACKS.clear();
    }

    /** How many are showing in that box. For tests. */
    public static long count(ServerLevel level, BlockPos from, BlockPos to) {
        return CRACKS.values().stream().filter(crack -> crack.level == level
                && net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(from, to).isInside(crack.pos)).count();
    }
}
