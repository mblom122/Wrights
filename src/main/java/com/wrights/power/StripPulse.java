package com.wrights.power;

/**
 * The pulse of light that runs up the cyan strips on a burning Crystal Generator's four arms: from the foot of the strip on the
 * lower post, up it, and on up the strip of the claw to the gold tip that shoots the laser, which flashes as it arrives. Between
 * two pulses the strips of a burning generator are dimmer than those of a still one, so the pulse stands out in daylight. It
 * follows the world's clock, so every strip, every generator and every game shows it at the same height. Heights are in model
 * pixels above the floor.
 */
public final class StripPulse {
    /** Ticks from one pulse to the next. */
    public static final float EVERY = 24.0F;
    public static final float EVERY_OVERDRIVE = 12.0F;
    /** The strip on the lower post, and the strip on the claw over it. The pulse passes unseen between the two. */
    public static final float BOTTOM = 5.2F;
    public static final float POST_TOP = 11.0F;
    public static final float CLAW_BOTTOM = 13.6F;
    public static final float TOP = 23.6F;
    /** How far the light reaches ahead of the pulse. */
    public static final float FRONT = 0.6F;
    /** The bright head of the pulse: about a quarter of the two strips together. */
    public static final float HEAD = 4.0F;
    /** The tail that fades behind the head. */
    public static final float TAIL = 6.0F;
    /** How bright the strips of a burning generator are between two pulses, where a still one's are 1. */
    public static final float DIM = 0.6F;
    /** The flash at the gold tip: the part of a pulse it takes to come, and to go. */
    private static final float FLASH_IN = 0.03F;
    private static final float FLASH_OUT = 0.26F;
    /** The spot of light at the head comes and goes over this much of a strip's end. */
    private static final float SOFT_END = 0.6F;

    private StripPulse() {
    }

    /**
     * How far the pulse that runs now has come: 0 as it begins, up to 1 as it ends.
     *
     * @param now the world's game time, with the part of the tick that has passed
     */
    public static float phase(double now, boolean overdrive) {
        double every = overdrive ? EVERY_OVERDRIVE : EVERY;
        double part = now % every / every;
        return (float) (part < 0.0 ? part + 1.0 : part);
    }

    /**
     * The height of the front of the pulse's bright head. It starts just under the lower strip and ends so far over the upper one
     * that its tail has left it, so nothing shows as one pulse ends and the next begins.
     */
    public static float head(float phase) {
        float from = BOTTOM - FRONT;
        return from + phase * (TOP + HEAD + TAIL - from);
    }

    /**
     * How bright the pulse makes a strip at {@code height}, from 0 to 1: a short soft front, full over the whole head, and a long
     * fading tail behind it.
     */
    public static float brightness(float height, float head) {
        float behind = head - height;
        if (behind < 0.0F) {
            return Math.max(0.0F, 1.0F + behind / FRONT);
        }
        if (behind <= HEAD) {
            return 1.0F;
        }
        float left = Math.max(0.0F, 1.0F - (behind - HEAD) / TAIL);
        return left * left;
    }

    /** How strong the whole pulse is: a little brighter under Resonance Overdrive. */
    public static float strength(boolean overdrive) {
        return overdrive ? 1.0F : 0.85F;
    }

    /** How bright the strips themselves are: 1 on a still generator, down to {@link #DIM} as it comes to burn fully. */
    public static float strips(float glow) {
        return 1.0F - (1.0F - DIM) * Math.clamp(glow, 0.0F, 1.0F);
    }

    /** The part of a pulse at which its head reaches the top of the upper strip, by the gold tip. */
    public static float arrives() {
        float from = BOTTOM - FRONT;
        return (TOP - from) / (TOP + HEAD + TAIL - from);
    }

    /** The flash at the gold tip, from 0 to 1: it comes at once as the pulse arrives and fades while the head passes. */
    public static float flash(float phase) {
        float since = phase - arrives();
        if (since < 0.0F) {
            return Math.max(0.0F, 1.0F + since / FLASH_IN);
        }
        float left = Math.max(0.0F, 1.0F - since / FLASH_OUT);
        return left * left;
    }

    /** 1 where {@code height} lies on one of the two strips, 0 off them, and between the two near a strip's end. */
    public static float onStrip(float height) {
        float inPost = Math.min(height - BOTTOM, POST_TOP - height);
        float inClaw = Math.min(height - CLAW_BOTTOM, TOP - height);
        return Math.clamp(Math.max(inPost, inClaw) / SOFT_END, 0.0F, 1.0F);
    }
}
