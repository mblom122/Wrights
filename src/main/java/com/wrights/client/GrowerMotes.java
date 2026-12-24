package com.wrights.client;

import net.minecraft.util.Mth;

/**
 * The small lights that build the crystal on a Crystal Grower. Each one appears by an emitter or beside the arms, comes in
 * to the crystal, slows down and lands on its side. They only ever move towards it. Everything follows from the game time.
 * Sizes are in model pixels, with the middle of the block at 0, 0.
 */
final class GrowerMotes {
    /** Two for each beam, and the rest from the openings between the arms. */
    static final int BEAMS = GrowerTiming.ARMS * 2;
    static final int COUNT = BEAMS + 12;
    /** Ticks from one appears until the next takes its place. */
    static final float LIFE = 52.0F;
    /** The part of its life one is on the way; after that it only glints where it landed. */
    static final float LANDS = 0.8F;
    private static final float APPEARS = 0.15F;

    /**
     * The crystal as it stands now.
     *
     * @param half how far its sides are from the middle
     * @param low  where its body begins
     * @param high where its body ends
     * @param top  its tip
     */
    record Body(float half, float low, float high, float top) {
        /** How high up on the crystal the beams arrive. */
        float hit() {
            return Mth.lerp(0.7F, low, high);
        }

        /** How far out the side is in that direction. The sides face the arms. */
        float side(float angle) {
            float off = Mth.positiveModulo(angle, Mth.HALF_PI) - Mth.HALF_PI / 2.0F;
            return half / Mth.cos(off);
        }
    }

    /**
     * @param shine how clear it is on its way, 0 to 1
     * @param glint how strong the light is where it landed, 0 to 1
     */
    record Mote(float x, float y, float z, float shine, float glint) {
    }

    private GrowerMotes() {
    }

    /** How old a mote is, 0 to 1. They are spread evenly, so some always land. */
    static float age(double now, int mote) {
        double turn = turn(now, mote);
        return (float) (turn - Math.floor(turn));
    }

    private static double turn(double now, int mote) {
        return now / LIFE + mote * 0.618034;
    }

    /** How much of the way it has come, 0 to 1: fast at first and slower and slower. */
    static float way(float age) {
        float left = 1.0F - Math.min(1.0F, age / LANDS);
        return 1.0F - left * left;
    }

    static Mote at(double now, int mote, Body body) {
        float age = age(now, mote);
        float way = way(age);
        long dice = Mth.getSeed((int) (long) Math.floor(turn(now, mote)), mote, 7);
        float a = (dice & 255) / 255.0F;
        float b = (dice >> 8 & 255) / 255.0F;
        float c = (dice >> 16 & 255) / 255.0F;
        float shine = age < LANDS ? Math.min(1.0F, age / APPEARS) : 0.0F;
        float glint = age < LANDS ? 0.0F : Mth.sin((age - LANDS) / (1.0F - LANDS) * Mth.PI);
        return mote < BEAMS ? alongBeam(mote % GrowerTiming.ARMS, way, a, b, body, shine, glint) : spiral(mote - BEAMS, way, a, b, c, body, shine, glint);
    }

    private static Mote alongBeam(int arm, float way, float a, float b, Body body, float shine, float glint) {
        float across = Mth.lerp(way, (a - 0.5F) * 0.9F, (a - 0.5F) * body.half());
        float y = Mth.lerp(way, GrowerLights.BEAM_Y, body.hit() + (b - 0.5F) * 0.5F * (body.high() - body.low()));
        float out = Mth.lerp(way, GrowerLights.BEAM_Z, body.half());
        float angle = angle(arm);
        return new Mote(out * Mth.sin(angle) + across * Mth.cos(angle), y, out * Mth.cos(angle) - across * Mth.sin(angle), shine, glint);
    }

    /** From an opening between two arms, round and in. It is well inside the arms by the time it passes one. */
    private static Mote spiral(int mote, float way, float a, float b, float c, Body body, float shine, float glint) {
        float round = (mote & 1) == 0 ? 1.0F : -1.0F;
        float from = (mote >> 1 & 3) * Mth.HALF_PI - round * 20.0F * Mth.DEG_TO_RAD;
        float to = from + round * Mth.lerp(a, 75.0F, 110.0F) * Mth.DEG_TO_RAD;
        float angle = Mth.lerp(way, from, to);
        float out = Mth.lerp(way, 4.6F + b, body.side(to));
        float y = Mth.lerp(c, body.low(), body.high());
        return new Mote(out * Mth.sin(angle), Mth.lerp(way, y + (b - 0.3F) * 2.0F, y), out * Mth.cos(angle), shine, glint);
    }

    private static float angle(int arm) {
        return (45.0F + arm * 90.0F) * Mth.DEG_TO_RAD;
    }
}
