package com.wrights.energy;

/**
 * The sums behind the personal wrightport's generator modules. No game classes, so the rules
 * can be tested on their own: nothing is made when the buffer is full, and fuel is never lit
 * just to be wasted.
 */
public final class GeneratorMath {
    /** A longer step than this in one tick is a teleport, not movement. */
    public static final double MAX_STRIDE = 10.0D;

    private GeneratorMath() {
    }

    /**
     * Forge Energy a solar module makes over {@code ticks} ticks. It needs daylight and open
     * sky above the player; rain halves it.
     */
    public static int solar(int perTick, int ticks, boolean day, boolean sky, boolean rain, int room) {
        if (perTick <= 0 || ticks <= 0 || room <= 0 || !day || !sky) {
            return 0;
        }
        long made = (long) perTick * ticks;
        if (rain) {
            made /= 2;
        }
        return (int) Math.min(room, made);
    }

    /** Forge Energy a kinetic charger makes from that many blocks of movement. Part blocks are dropped. */
    public static int kinetic(double blocks, int perBlock, int room) {
        if (perBlock <= 0 || room <= 0 || !(blocks >= 1.0D)) {
            return 0;
        }
        long made = (long) Math.floor(blocks) * perBlock;
        return (int) Math.min(room, made);
    }

    /** How far one tick moved the player, in blocks. A teleport counts as nothing. */
    public static double stride(double dx, double dy, double dz) {
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return length > MAX_STRIDE || Double.isNaN(length) ? 0.0D : length;
    }

    /**
     * What a fuel generator does over one stretch of {@code window} ticks.
     *
     * @param left     ticks the fuel item that is burning now still has
     * @param fuel     fuel items waiting in the slot
     * @param burnTime ticks one of those items burns for
     * @param perTick  Forge Energy made per burning tick
     * @param window   ticks in this stretch
     * @param room     free space in the buffer
     */
    public static Burned burn(int left, int fuel, int burnTime, int perTick, int window, int room) {
        left = Math.max(0, left);
        int lit = 0;
        int gain = 0;
        if (perTick <= 0) {
            return new Burned(left, lit, gain);
        }
        int ticks = Math.max(0, window);
        while (ticks > 0 && room > 0) {
            if (left <= 0) {
                if (lit >= fuel || burnTime <= 0) {
                    break;
                }
                lit++;
                left = burnTime;
            }
            // Enough ticks to fill the buffer, and no more: the fire pauses when it is full.
            long wanted = ((long) room + perTick - 1) / perTick;
            int run = (int) Math.min(Math.min(left, ticks), wanted);
            int made = (int) Math.min(room, (long) run * perTick);
            left -= run;
            ticks -= run;
            room -= made;
            gain += made;
        }
        return new Burned(left, lit, gain);
    }

    /**
     * @param left ticks the burning item has left afterwards
     * @param lit  fuel items taken from the slot and lit
     * @param gain Forge Energy made
     */
    public record Burned(int left, int lit, int gain) {
    }
}
