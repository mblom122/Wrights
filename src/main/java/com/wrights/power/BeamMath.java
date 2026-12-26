package com.wrights.power;

/** The sums of one Beam Link: who is in reach, and what goes through it. How a network shares its power is in {@link BeamFlow}. */
public final class BeamMath {
    private BeamMath() {
    }

    /** Whether two blocks are within {@code range} blocks of each other, from middle to middle. */
    public static boolean inRange(int dx, int dy, int dz, int range) {
        return range > 0 && (long) dx * dx + (long) dy * dy + (long) dz * dz <= (long) range * range;
    }

    /** How far apart they are in whole blocks, rounded up: the smallest range that reaches. */
    public static int distance(int dx, int dy, int dz) {
        long square = (long) dx * dx + (long) dy * dy + (long) dz * dz;
        int whole = (int) Math.sqrt((double) square);
        while ((long) whole * whole < square) {
            whole++;
        }
        while (whole > 0 && (long) (whole - 1) * (whole - 1) >= square) {
            whole--;
        }
        return whole;
    }

    /** Forge Energy per tick, from what went through in the ticks of one second. */
    public static int perTick(long inASecond) {
        return (int) Math.min(Integer.MAX_VALUE, (inASecond + 10) / 20);
    }
}
