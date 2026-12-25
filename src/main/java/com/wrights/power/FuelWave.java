package com.wrights.power;

/**
 * The white wave that goes through what burns on a Crystal Generator's pedestal: a band of light that rises from its foot to its
 * top, then a short rest, then the next. It follows the world's clock, so every generator shows it at the same height. Heights
 * are in model pixels.
 */
public final class FuelWave {
    /** Ticks from one wave to the next. */
    public static final float EVERY = 44.0F;
    public static final float EVERY_OVERDRIVE = 26.0F;
    /** The part of that time the wave is on its way; it rests for what is left. */
    public static final float TRAVEL = 0.8F;
    /** How far the light reaches above and below the middle of the wave. */
    public static final float REACH = 1.7F;

    private FuelWave() {
    }

    /**
     * How far through its time the wave is: 0 as it begins, up to 1 as the next begins.
     *
     * @param now the world's game time, with the part of the tick that has passed
     */
    public static float phase(double now, boolean overdrive) {
        double every = overdrive ? EVERY_OVERDRIVE : EVERY;
        return (float) ((now % every) / every);
    }

    /**
     * The height of the middle of the wave. It begins just under the foot and ends just over the top, so it comes in and goes
     * out softly, and it stays over the top while it rests.
     */
    public static float middle(float phase, float foot, float top) {
        float way = Math.min(1.0F, Math.max(0.0F, phase) / TRAVEL);
        return foot - REACH + way * (top - foot + 2.0F * REACH);
    }

    /** How bright the wave is at a height, 0 to 1: full in its middle and gone {@link #REACH} from it. */
    public static float light(float height, float middle) {
        float away = Math.abs(height - middle) / REACH;
        if (away >= 1.0F) {
            return 0.0F;
        }
        float near = 1.0F - away * away;
        return near * near;
    }
}
