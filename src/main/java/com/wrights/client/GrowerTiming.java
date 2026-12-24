package com.wrights.client;

/**
 * When the lights on a Crystal Grower shine, counted in ticks of game time. On each arm a light runs up the strip; when it
 * is at the top the emitter lights up and a pulse leaves for the crystal. The arms take turns, a quarter of a round apart.
 */
final class GrowerTiming {
    static final int ARMS = 4;
    static final float ROUND = 40.0F;
    /** The light needs this long from the foot of the strip to its top. */
    static final float CHARGE = 20.0F;
    /** The pulse needs this long from the emitter to the crystal. */
    static final float SHOT = 8.0F;
    private static final float WARM = 3.0F;
    private static final float COOL = 6.0F;
    private static final float HIT = 9.0F;
    /** The sparks are gone before the arm charges again. */
    private static final float SPARK = 10.0F;

    private GrowerTiming() {
    }

    /** Where an arm is in its round, 0 to {@link #ROUND}. */
    static float phase(double now, int arm) {
        double phase = (now - arm * (ROUND / ARMS)) % ROUND;
        return (float) (phase < 0 ? phase + ROUND : phase);
    }

    /** How far up the strip the light is, 0 to 1, or -1 when there is none. */
    static float strip(float phase) {
        return phase < CHARGE ? phase / CHARGE : -1.0F;
    }

    /** How strong the emitter shines, 0 to 1: strongest from when the pulse leaves until it arrives. */
    static float emitter(float phase) {
        if (phase < CHARGE) {
            return Math.max(0.0F, 1.0F - (CHARGE - phase) / WARM);
        }
        return phase <= CHARGE + SHOT ? 1.0F : Math.max(0.0F, 1.0F - (phase - CHARGE - SHOT) / COOL);
    }

    /** How far from the emitter to the crystal the pulse is, 0 to 1, or -1 when there is none. */
    static float pulse(float phase) {
        return phase >= CHARGE && phase < CHARGE + SHOT ? (phase - CHARGE) / SHOT : -1.0F;
    }

    /** How strong the crystal glows where the pulse arrived, 0 to 1. */
    static float hit(float phase) {
        float since = phase - CHARGE - SHOT;
        return since < 0.0F ? 0.0F : Math.max(0.0F, 1.0F - since / HIT);
    }

    /** How far the sparks from where the pulse arrived have come, 0 to 1, or -1 when there are none. */
    static float spark(float phase) {
        float since = phase - CHARGE - SHOT;
        return since >= 0.0F && since < SPARK ? since / SPARK : -1.0F;
    }

    /** Which shot of an arm this is, so its sparks fly another way than the last ones. */
    static int round(double now, int arm) {
        return (int) (long) Math.floor((now - arm * (ROUND / ARMS)) / ROUND);
    }

    /** How strong the ring round the deck shines, 0 to 1: up with every shot, whichever arm it came from. */
    static float ring(double now) {
        float strongest = 0.0F;
        for (int arm = 0; arm < ARMS; arm++) {
            float since = phase(now, arm) - CHARGE;
            if (since >= 0.0F) {
                strongest = Math.max(strongest, 1.0F - since / SHOT);
            }
        }
        return strongest;
    }

    /** A slow, even breath from 0 to 1 and back in {@code period} ticks. */
    static float breath(double now, float period) {
        return 0.5F - 0.5F * (float) Math.cos(now % period / period * Math.PI * 2.0);
    }
}
