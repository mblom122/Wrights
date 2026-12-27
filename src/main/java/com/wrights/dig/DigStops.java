package com.wrights.dig;

import java.util.function.DoubleUnaryOperator;
import java.util.function.ToDoubleFunction;

/**
 * Where a wright hangs while it digs or builds. Plain numbers only, no world: the same rule for every tier, every shape and
 * every size. The best stop is the one that takes the most blocks per tick, with the flight to it counted in, so a
 * wright uses its whole reach and does not nibble along an edge. It still works its way along: a stop is never far from
 * the nearest block that is left, and one further off has to be clearly better.
 */
public final class DigStops {
    /** How far from the block it was sent to a stop can lie, along each axis. */
    public static final int RADIUS = 3;
    /** Blocks one further away are still within reach of the outermost stops. */
    public static final int EDGE = RADIUS + 1;
    public static final int SIDE = 2 * EDGE + 1;

    /** This far a wright moves on without it counting against the stop, in blocks. */
    private static final double NEAR = 2;
    /** How much each block beyond that takes off a stop. Also for a fast wright, which flies there in no time. */
    private static final double FURTHER = 0.25;
    /**
     * A stop is chosen as if a full reach is dug in at most this many rounds. For a wright that digs only a few at a time
     * the flight hardly counts beside the digging, so it would nibble along an edge and make more stops for nothing.
     */
    private static final int ROUNDS = 3;

    private DigStops() {
    }

    /** A cell or a stop, as steps from the block the wright was sent to. */
    public record Step(int x, int y, int z) {
    }

    /** The open blocks round the one the wright was sent to. */
    public static final class Field {
        private final int[] ticks = new int[SIDE * SIDE * SIDE];
        private final boolean[] own = new boolean[SIDE * SIDE * SIDE];

        private static int at(int x, int y, int z) {
            return ((y + EDGE) * SIDE + x + EDGE) * SIDE + z + EDGE;
        }

        /** @param ticks how long it takes to dig, 0 for no time, @param own whether it is in this wright's own share */
        public void open(int x, int y, int z, int ticks, boolean own) {
            this.ticks[at(x, y, z)] = ticks + 1;
            this.own[at(x, y, z)] = own;
        }
    }

    /**
     * @param reach  squared reach of the build head
     * @param atOnce how many blocks it works on at a time
     * @param away   how many blocks it is to a stop, or -1 when it cannot hang there
     * @param flight how many ticks it takes to fly that many blocks
     * @return the best stop that takes at least one block of its own share, or null when there is none. Of equal ones the highest, for digging
     */
    public static Step best(Field field, int reach, int atOnce, ToDoubleFunction<Step> away, DoubleUnaryOperator flight) {
        return best(field, reach, atOnce, away, flight, false);
    }

    /** @param up of equal ones the lowest, for building */
    public static Step best(Field field, int reach, int atOnce, ToDoubleFunction<Step> away, DoubleUnaryOperator flight, boolean up) {
        int full = reach <= 0 ? 1 : reach == 1 ? 7 : 19;
        int round = Math.max(atOnce, Math.ceilDiv(full, ROUNDS));
        Step best = null;
        double bestRate = 0;
        int bestCount = 0;
        for (int layer = 0, y = up ? -RADIUS : RADIUS; layer <= 2 * RADIUS; layer++, y += up ? 1 : -1) {
            for (int x = -RADIUS; x <= RADIUS; x++) {
                for (int z = -RADIUS; z <= RADIUS; z++) {
                    int count = 0;
                    int ticks = 0;
                    boolean own = false;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dz = -1; dz <= 1; dz++) {
                                int cell = Field.at(x + dx, y + dy, z + dz);
                                if (field.ticks[cell] == 0 || dx * dx + dy * dy + dz * dz > reach) {
                                    continue;
                                }
                                count++;
                                ticks += field.ticks[cell] - 1;
                                own |= field.own[cell];
                            }
                        }
                    }
                    if (!own) {
                        continue;
                    }
                    Step step = new Step(x, y, z);
                    double far = away.applyAsDouble(step);
                    if (far < 0) {
                        continue;
                    }
                    double rate = count / (time(count, ticks, round) + flight.applyAsDouble(far)) / (1 + FURTHER * Math.max(0, far - NEAR));
                    if (rate > bestRate + 1e-9 || rate > bestRate - 1e-9 && count > bestCount) {
                        best = step;
                        bestRate = rate;
                        bestCount = count;
                    }
                }
            }
        }
        return best;
    }

    /** Blocks are dug in rounds: seven at three a time take three rounds. */
    private static double time(int count, int ticks, int atOnce) {
        double each = (double) ticks / count;
        return Math.ceilDiv(count, Math.max(1, atOnce)) * Math.max(1, each) + (ticks > 0 ? 1 : 0);
    }
}
