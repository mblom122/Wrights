package com.wrights.power;

/** The sums of a Solar Panel. No game classes, so they can be tested on their own. */
public final class SolarMath {
    /** What the sky gives a panel. */
    public enum Sun {
        NONE, HALF, FULL
    }

    private SolarMath() {
    }

    /**
     * @param skyLight whether the dimension has a sky that gives light at all
     * @param day      whether it is day
     * @param open     whether the panel sees the sky
     * @param rain     whether it rains or thunders
     */
    public static Sun sun(boolean skyLight, boolean day, boolean open, boolean rain) {
        if (!skyLight || !day || !open) {
            return Sun.NONE;
        }
        return rain ? Sun.HALF : Sun.FULL;
    }

    /**
     * Forge Energy made in one tick. In rain an odd rate gives the odd one every second tick, so two ticks make exactly one
     * tick's worth of full sun.
     *
     * @param tick the game tick, which decides who gets the odd one
     */
    public static int made(int perTick, Sun sun, long tick, int room) {
        if (perTick <= 0 || room <= 0 || sun == Sun.NONE) {
            return 0;
        }
        int made = sun == Sun.FULL ? perTick : (perTick + (int) (tick & 1)) / 2;
        return Math.min(room, made);
    }

    /** What a panel holds: that many seconds of full sun, and never less than one tick's worth. */
    public static int capacity(int perTick, int seconds) {
        return (int) Math.clamp((long) perTick * 20 * Math.max(0, seconds), Math.max(1, perTick), Integer.MAX_VALUE);
    }
}
