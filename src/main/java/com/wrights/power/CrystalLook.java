package com.wrights.power;

import com.wrights.power.CrystalFuel.Kind;

/**
 * What stands on a Crystal Generator's pedestal for each fuel, in model pixels: a cluster of rough amethyst shards, a small
 * Amethyst Block on one corner, or a Resonance Crystal. It stands still; only the ring round it turns. Lasers and splinters go by
 * these sizes, so they meet what is shown.
 *
 * @param foot    the height it stands at
 * @param tall    how tall it is
 * @param half    how far its sides are from the middle of the block
 * @param pointed whether it narrows to a point at the top
 * @param laserY  the height at which the four lasers meet it
 * @param laserOut how far from the middle they meet it
 */
public record CrystalLook(float foot, float tall, float half, boolean pointed, float laserY, float laserOut) {
    /** The top of the pedestal. */
    public static final float PEDESTAL = 11.6F;
    /** The side of the small Amethyst Block, and how it is turned to stand on one corner: about x first, then about z. */
    public static final float BLOCK_SIZE = 4.5F;
    public static final float BLOCK_TURN_X = 45.0F;
    public static final float BLOCK_TURN_Z = (float) Math.toDegrees(Math.atan(1.0 / Math.sqrt(2.0)));
    /** From the lowest corner of that block to its highest. */
    public static final float BLOCK_TALL = BLOCK_SIZE * (float) Math.sqrt(3.0);
    private static final CrystalLook SHARDS = new CrystalLook(PEDESTAL, 9.28F, 3.48F, true, 18.8F, 0.87F);
    private static final CrystalLook BLOCK = new CrystalLook(PEDESTAL, BLOCK_TALL, BLOCK_SIZE * (float) Math.sqrt(2.0 / 3.0), true, PEDESTAL + BLOCK_TALL - 0.8F, 0.5F);
    private static final CrystalLook CRYSTAL = new CrystalLook(PEDESTAL, 10.9F, 2.3F, true, 19.7F, 1.45F);

    public static CrystalLook of(Kind kind) {
        return switch (kind) {
            case SHARD -> SHARDS;
            case BLOCK -> BLOCK;
            case CRYSTAL -> CRYSTAL;
        };
    }

    public float top() {
        return foot + tall;
    }
}
