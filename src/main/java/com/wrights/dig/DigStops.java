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
    /**
     * How much it is worth that a full cube of 3 x 3 x 3 lies against what is done already and leaves an even face behind. Such
     * cubes can fill a box with nothing left over, which a wright without corners cannot. The fewer corners it takes the less
     * even its faces are, so it counts for little until it has nearly all.
     */
    private static final double EVEN = 1.15;
    /** The corners of a 3 x 3 x 3. */
    public static final int CORNERS = 8;
    /**
     * Which corners go first when nothing else tells them apart, by where the stop lies. Eight stops side by side share the blocks round
     * the point where they meet, and with this order they leave the same few of those points whole and clear the others.
     */
    private static final int[] TURN = {0, 7, 5, 2, 3, 4, 6, 1};

    private DigStops() {
    }

    /** A cell or a stop, as steps from the block the wright was sent to. */
    public record Step(int x, int y, int z) {
    }

    /** The open blocks round the one the wright was sent to. */
    public static final class Field {
        private final int[] ticks = new int[SIDE * SIDE * SIDE];
        private final boolean[] own = new boolean[SIDE * SIDE * SIDE];
        private final int x;
        private final int y;
        private final int z;

        public Field() {
            this(0, 0, 0);
        }

        /** Where the block it was sent to lies in the job. */
        public Field(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        private boolean isOpen(int x, int y, int z) {
            return Math.abs(x) <= EDGE && Math.abs(y) <= EDGE && Math.abs(z) <= EDGE && ticks[at(x, y, z)] > 0;
        }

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
     * @param reach   squared reach of the build head, 2 at most
     * @param corners how many of the eight corners of the 3 x 3 x 3 it takes as well
     * @param atOnce  how many blocks it works on at a time
     * @param away   how many blocks it is to a stop, or -1 when it cannot hang there
     * @param flight how many ticks it takes to fly that many blocks
     * @return the best stop that takes at least one block of its own share, or null when there is none. Of equal ones the highest, for digging
     */
    public static Step best(Field field, int reach, int corners, int atOnce, ToDoubleFunction<Step> away, DoubleUnaryOperator flight) {
        return best(field, reach, corners, atOnce, away, flight, false);
    }

    /** @param up of equal ones the lowest, for building */
    public static Step best(Field field, int reach, int corners, int atOnce, ToDoubleFunction<Step> away, DoubleUnaryOperator flight, boolean up) {
        int full = (reach <= 0 ? 1 : reach == 1 ? 7 : 19) + corners;
        double even = EVEN * Math.pow((double) corners / CORNERS, 3);
        int round = Math.max(atOnce, Math.ceilDiv(full, ROUNDS));
        Step best = null;
        double bestRate = 0;
        int bestCount = 0;
        for (int layer = 0, y = up ? -RADIUS : RADIUS; layer <= 2 * RADIUS; layer++, y += up ? 1 : -1) {
            for (int x = -RADIUS; x <= RADIUS; x++) {
                for (int z = -RADIUS; z <= RADIUS; z++) {
                    int count = 0;
                    int more = corners;
                    int ticks = 0;
                    boolean own = false;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dz = -1; dz <= 1; dz++) {
                                int cell = Field.at(x + dx, y + dy, z + dz);
                                if (field.ticks[cell] == 0 || dx * dx + dy * dy + dz * dz > reach && (dx * dy * dz == 0 || more-- <= 0)) {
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
                    if (corners > 0) {
                        rate *= 1 + even * even(field, x, y, z) / 54;
                    }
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

    /** The place of a corner in what {@link #corners} answers. */
    public static int corner(int dx, int dy, int dz) {
        return 1 << (dx > 0 ? 4 : 0) + (dy > 0 ? 2 : 0) + (dz > 0 ? 1 : 0);
    }

    /**
     * The corners a wright takes at that stop, no more than {@code corners}. First those that would be left with the fewest
     * others round them, since each of them could cost a stop of its own.
     */
    public static int corners(Field field, Step stop, int corners) {
        if (corners <= 0 || corners >= CORNERS) {
            return corners <= 0 ? 0 : (1 << CORNERS) - 1;
        }
        int taken = 0;
        for (int n = 0; n < corners; n++) {
            int best = 0;
            int least = Integer.MAX_VALUE;
            for (int dx = -1; dx <= 1; dx += 2) {
                for (int dy = -1; dy <= 1; dy += 2) {
                    for (int dz = -1; dz <= 1; dz += 2) {
                        int corner = corner(dx, dy, dz);
                        int turn = TURN[4 * side(field.x + stop.x, dx) + 2 * side(field.y + stop.y, dy) + side(field.z + stop.z, dz)];
                        int order = turn + TURN.length * left(field, stop, dx, dy, dz);
                        if ((taken & corner) == 0 && order < least) {
                            best = corner;
                            least = order;
                        }
                    }
                }
            }
            taken |= best;
        }
        return taken;
    }

    /** Whether the point where that corner meets the next stops, three blocks on, is an even or an odd one. */
    private static int side(int stop, int corner) {
        return Math.floorMod(Math.floorDiv(stop, 3) + (corner + 1) / 2, 2);
    }

    /** How many open blocks touch that corner on the sides away from the stop. A corner with nothing to do comes last: it may have later. */
    private static int left(Field field, Step stop, int dx, int dy, int dz) {
        int x = stop.x + dx;
        int y = stop.y + dy;
        int z = stop.z + dz;
        if (!field.isOpen(x, y, z)) {
            return CORNERS;
        }
        int left = -1;
        for (int n = 0; n < CORNERS; n++) {
            left += field.isOpen(x + (n >> 2) * dx, y + (n >> 1 & 1) * dy, z + (n & 1) * dz) ? 1 : 0;
        }
        return left;
    }

    /** The sides of the blocks it takes that face out of the cube: one more for each against something done, one less for each against a block that is left. */
    private static int even(Field field, int x, int y, int z) {
        int even = 0;
        for (int side = -1; side <= 1; side += 2) {
            for (int u = -1; u <= 1; u++) {
                for (int v = -1; v <= 1; v++) {
                    even += side(field, x + side, y + u, z + v, side, 0, 0) + side(field, x + u, y + side, z + v, 0, side, 0) + side(field, x + u, y + v, z + side, 0, 0, side);
                }
            }
        }
        return even;
    }

    private static int side(Field field, int x, int y, int z, int dx, int dy, int dz) {
        // What lies beyond the field nobody has looked at.
        if (field.ticks[Field.at(x, y, z)] == 0 || Math.abs(x + dx) > EDGE || Math.abs(y + dy) > EDGE || Math.abs(z + dz) > EDGE) {
            return 0;
        }
        return field.ticks[Field.at(x + dx, y + dy, z + dz)] == 0 ? 1 : -1;
    }

    /** Blocks are dug in rounds: seven at three a time take three rounds. */
    private static double time(int count, int ticks, int atOnce) {
        double each = (double) ticks / count;
        return Math.ceilDiv(count, Math.max(1, atOnce)) * Math.max(1, each) + (ticks > 0 ? 1 : 0);
    }
}
