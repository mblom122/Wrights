package com.wrights.block;

/**
 * The Resonance Crystal in a Research Lab's window, as clients are told about it.
 *
 * @param growing  whether it grows right now
 * @param finished whether a finished one is waiting to be taken out; that one is shown until it is gone
 * @param grown    ticks the next one has grown when this was sent
 * @param total    ticks one takes
 */
public record CrystalDisplay(boolean growing, boolean finished, int grown, int total) {
    public static final CrystalDisplay NONE = new CrystalDisplay(false, false, 0, 1);
    /** How big a crystal is when it starts. */
    public static final float SMALLEST = 0.25F;

    public CrystalDisplay {
        total = Math.max(1, total);
        grown = Math.clamp(grown, 0, total);
    }

    /** How big it is, from {@link #SMALLEST} to 1, or 0 when there is none; {@code since} is the ticks gone by since this was sent. */
    public float size(double since) {
        if (finished) {
            return 1.0F;
        }
        if (!growing && grown == 0) {
            return 0.0F;
        }
        double ticks = grown + (growing ? Math.max(0.0D, since) : 0.0D);
        return SMALLEST + (1.0F - SMALLEST) * (float) Math.min(1.0D, ticks / total);
    }
}
