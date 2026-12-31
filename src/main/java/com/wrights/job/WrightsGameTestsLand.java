package com.wrights.job;

import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

import net.minecraft.server.level.ServerLevel;

/** The land that tests hold awake outside their own area. Not a test itself. */
public final class WrightsGameTestsLand {
    private static final long MOST_NANOS = 60_000_000_000L;

    private WrightsGameTestsLand() {
    }

    /**
     * Waits until {@code awake}, for a minute at most. Land is made beside the game, and tests go through thousands of ticks in a second,
     * so a slow machine could use up all the ticks of a test before that.
     */
    static void awaken(ServerLevel level, BooleanSupplier awake) {
        long end = System.nanoTime() + MOST_NANOS;
        while (!awake.getAsBoolean() && System.nanoTime() < end) {
            if (!level.getChunkSource().pollTask()) {
                LockSupport.parkNanos(100_000L);
            }
        }
    }
}
