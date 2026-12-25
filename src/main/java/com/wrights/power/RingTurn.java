package com.wrights.power;

/**
 * How the ring of a Crystal Generator turns round its crystal. Each player's game turns it by itself, but while it burns every
 * game pulls its ring gently toward the angle the world's clock gives, so all players soon see the same ring. It never jumps: it
 * speeds up, slows down, and comes to rest wherever it is when the fire goes out.
 */
public final class RingTurn {
    /** Ticks for one turn while it burns, and under Resonance Overdrive. */
    public static final int TURN_TICKS = 150;
    public static final int OVERDRIVE_TICKS = 75;
    /** How fast its speed follows what is wanted, in a tick. */
    private static final float EASE = 0.04F;
    /** How much faster or slower it goes for each degree it is behind or ahead of the clock, and at most how much of its speed. */
    private static final float PULL = 0.02F;
    private static final float MOST = 0.35F;
    private static final float STILL = 0.005F;

    private RingTurn() {
    }

    /** Degrees in a tick at full speed. */
    public static float full(boolean overdrive) {
        return 360.0F / (overdrive ? OVERDRIVE_TICKS : TURN_TICKS);
    }

    /** The angle the world's clock gives a ring that burns steadily, 0 to 360. */
    public static float clock(long gameTime, boolean overdrive) {
        int ticks = overdrive ? OVERDRIVE_TICKS : TURN_TICKS;
        return Math.floorMod(gameTime, (long) ticks) * 360.0F / ticks;
    }

    /**
     * Its speed in the next tick, in degrees.
     *
     * @param angle where it is now, in degrees
     * @param speed its speed now
     * @param gameTime the tick that begins
     */
    public static float speed(float angle, float speed, boolean lit, boolean overdrive, long gameTime) {
        if (!lit) {
            float slower = speed * (1.0F - EASE);
            return Math.abs(slower) < STILL ? 0.0F : slower;
        }
        float full = full(overdrive);
        float behind = wrap(clock(gameTime, overdrive) - angle);
        // No pull while it starts: that would only make the start uneven.
        float running = Math.clamp(speed / full, 0.0F, 1.0F);
        float pull = Math.clamp(behind * PULL, -MOST * full, MOST * full) * running;
        return speed + (full + pull - speed) * EASE;
    }

    /** The same angle between -180 and 180. */
    static float wrap(float degrees) {
        float turned = degrees % 360.0F;
        return turned >= 180.0F ? turned - 360.0F : turned < -180.0F ? turned + 360.0F : turned;
    }
}
