package com.wrights.block;

/**
 * A growing Resonance Crystal, as clients are told about it.
 *
 * @param state    what it is doing
 * @param finished whether a finished one is waiting to be taken out; that one is shown until it is gone
 * @param grown    ticks the next one has grown when this was sent
 * @param total    ticks one takes
 * @param missing  what one crystal still needs, four bits for each ingredient
 */
public record CrystalDisplay(CrystalGrowth.State state, boolean finished, int grown, int total, int missing) {
    public static final CrystalDisplay NONE = new CrystalDisplay(CrystalGrowth.State.MISSING, false, 0, 1, 0);
    /** The stages it grows in: a seed, then one for each quarter. The last is a finished crystal. */
    public static final int STAGES = 5;
    public static final int FINISHED = STAGES - 1;
    /** No crystal at all. */
    public static final int EMPTY = -1;

    public CrystalDisplay {
        total = Math.max(1, total);
        grown = Math.clamp(grown, 0, total);
    }

    public boolean growing() {
        return state == CrystalGrowth.State.GROWING;
    }

    /** The stage of a crystal that has grown so far: 0 from the start, 1 from 25 %, 2 from 50 %, 3 from 75 % and 4 at 100 %. */
    public static int stageAt(long grown, long total) {
        return (int) Math.clamp(grown * FINISHED / Math.max(1L, total), 0L, FINISHED);
    }

    /** Whether a crystal got further than the highest stage seen of it. The seed it starts as is not news. */
    public static boolean newStage(int highest, int now) {
        return now > highest && now > 0;
    }

    /** The highest stage seen, after one more look. Clients count ahead and may be set back a little; only a new crystal starts over. */
    public static int highest(int before, int now, int grown) {
        return now < before - 1 || now < 0 || grown < 20 ? now : Math.max(before, now);
    }

    /** What a comparator reads at a stage. */
    static int signal(int stage) {
        return stage < 0 ? 0 : stage == FINISHED ? 15 : 1 + stage * 4;
    }

    private long ticks(double since) {
        return Math.min(total, grown + (growing() ? (long) Math.max(0.0D, since) : 0L));
    }

    /** The stage to show, or {@link #EMPTY}; {@code since} is the ticks gone by since this was sent. */
    public int stage(double since) {
        if (finished) {
            return FINISHED;
        }
        if (!growing() && grown == 0) {
            return EMPTY;
        }
        // It is finished when the server says so, and not before.
        return Math.min(FINISHED - 1, stageAt(ticks(since), total));
    }

    /** How far it has grown from the stage it is at to the next, 0 to 1. A finished one grows no more. */
    public float within(double since) {
        int stage = stage(since);
        return stage < 0 || stage == FINISHED ? 0.0F : Math.clamp((float) ticks(since) * FINISHED / total - stage, 0.0F, 1.0F);
    }

    /** Seconds it still needs. */
    public int seconds(double since) {
        return (int) ((total - ticks(since) + 19) / 20);
    }

    /** How many of an ingredient one crystal still needs. */
    public int missing(int slot) {
        return missing >> slot * 4 & 15;
    }

    static int packMissing(int[] counts) {
        int packed = 0;
        for (int slot = 0; slot < counts.length; slot++) {
            packed |= Math.clamp(counts[slot], 0, 15) << slot * 4;
        }
        return packed;
    }
}
