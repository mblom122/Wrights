package com.wrights.drone;

import java.util.Locale;

import net.minecraft.network.chat.Component;

/**
 * Part tiers, Basic (no part fitted) through Apex. Every {@link PartSlot} uses the same ladder.
 * A rotor tier sets flight speed and energy draw; a fabricator tier sets actions/tick (place, mine, void, …)
 * and its own energy draw; a Power Core tier sets how much of the rotor's draw it covers.
 */
public final class WrightTier {
    public static final int BASIC = 0;
    public static final int SCOUT = 1;
    public static final int RANGER = 2;
    public static final int VECTOR = 3;
    public static final int TEMPEST = 4;
    public static final int APEX = 5;

    /** Basic wright speed score. */
    public static final int SPEED_BASIC = 200;
    /** Apex wright speed score. */
    public static final int SPEED_APEX = 1200;

    private WrightTier() {
    }

    public static int clamp(int tier) {
        return Math.clamp(tier, BASIC, APEX);
    }

    /** Flight score for a rotor tier (Basic 200 … Apex 1200). */
    public static int speed(int tier) {
        return switch (clamp(tier)) {
            case SCOUT -> 300;
            case RANGER -> 450;
            case VECTOR -> 700;
            case TEMPEST -> 900;
            case APEX -> SPEED_APEX;
            default -> SPEED_BASIC;
        };
    }

    public static int textColor(int tier) {
        return switch (clamp(tier)) {
            case SCOUT -> 0xFFFFB45A;
            case RANGER -> 0xFF8CF59C;
            case VECTOR -> 0xFF7FE0FF;
            case TEMPEST -> 0xFFC6A2FF;
            case APEX -> 0xFFFF6F86;
            default -> 0xFFD5DCE4;
        };
    }

    public static String nameKey(int tier) {
        return "tier.wrights." + clamp(tier);
    }

    /** The tier where a wright is told about: "Scout, Tier 1". Basic has no number. */
    public static Component called(int tier) {
        return numbered(Component.translatable(nameKey(tier)), tier);
    }

    /** What is said of a wright, with its tier's number after it. */
    public static Component numbered(Component said, int tier) {
        return clamp(tier) == BASIC ? said : Component.translatable("tier.wrights.called", said, clamp(tier));
    }

    /** "Tier 1", where the tier's name already stands beside it. */
    public static Component number(int tier) {
        return Component.translatable("tier.wrights.number", clamp(tier));
    }

    /**
     * Blocks one wright does in one operation (place, mine, void, exchange, or undo), Basic to Apex: at the start, and
     * after each level of the project that adds to it ({@code WorkLevels}). A Scout begins with one block, and an Apex ends with 27, all of the 3×3×3 round it.
     */
    private static final int[][] ACTIONS = {
            {1},
            {1, 2},
            {2, 3, 4},
            {4, 6, 8},
            {7, 10, 13},
            {13, 15, 17, 19, 20, 21, 22, 23, 24, 25, 26, 27},
    };

    /** Blocks in one operation at that level of the tier's project. */
    public static int actions(int tier, int level) {
        int[] steps = ACTIONS[clamp(tier)];
        return steps[Math.clamp(level, 0, steps.length - 1)];
    }

    /** How many levels the tier's project has. */
    public static int actionLevels(int tier) {
        return ACTIONS[clamp(tier)].length - 1;
    }

    /** Blocks in one operation when the tier's project is done with all its levels. */
    public static int actionsPerTick(int tier) {
        return actions(tier, actionLevels(tier));
    }

    /**
     * Ticks from one operation to the next. A Scout takes a fifth of a second for each, so that every block it
     * does is seen by itself. The others go on in the next tick.
     */
    public static int restTicks(int tier) {
        return clamp(tier) <= SCOUT ? 4 : 1;
    }

    /**
     * Squared block distance from the cell the wright occupies.
     * 0 = standing cell (1), 1 = cell + six faces (7), 2 = 3×3×3 minus corners (19). The corners come one by one, see {@link #corners}.
     */
    public static int operationReachSqr(int tier) {
        return switch (clamp(tier)) {
            case BASIC -> 0;
            case SCOUT -> 1;
            case RANGER, VECTOR, TEMPEST, APEX -> 2;
            default -> 0;
        };
    }

    /** How many cells {@link #operationReachSqr} covers at this fabricator tier. */
    public static int operationReachCells(int tier) {
        return switch (operationReachSqr(tier)) {
            case 0 -> 1;
            case 1 -> 7;
            default -> 19;
        };
    }

    /**
     * How many of the eight corners of the 3×3×3 a wright takes from one stop, when it does that many blocks at a time: each block
     * more than {@link #operationReachCells} holds is one more corner.
     */
    public static int corners(int tier, int atOnce) {
        return Math.clamp(atOnce - operationReachCells(tier), 0, 8);
    }

    /** Flight step in blocks per tick while the wright is within eight blocks of its work. */
    public static double flyClose(int tier) {
        int score = speed(tier);
        // 200 → 0.25, 1200 → 2.75
        return 0.25D + 2.5D * (score - SPEED_BASIC) / (double) (SPEED_APEX - SPEED_BASIC);
    }

    /** Near-build flight distance covered in one second (20 ticks × {@link #flyClose}). */
    public static double flyBlocksPerSecond(int tier) {
        return flyClose(tier) * 20.0D;
    }

    /**
     * Energy a rotor tier draws per block, in percent of Basic. A Power Core of a tier is rated for the rotor of
     * the same tier: it divides by the same figure, so a matched pair works at the Basic cost.
     */
    public static int rotorDraw(int tier) {
        return switch (clamp(tier)) {
            case SCOUT -> 115;
            case RANGER -> 130;
            case VECTOR -> 150;
            case TEMPEST -> 175;
            case APEX -> 200;
            default -> 100;
        };
    }

    /**
     * Energy a fabricator tier draws per block, in percent of Basic. Unlike the rotor's draw, no Power Core
     * covers it: a wright that does more actions per tick pays more for each one, so a fully upgraded wright
     * is never as cheap per block as a Basic one.
     */
    public static int fabricatorDraw(int tier) {
        return switch (clamp(tier)) {
            case SCOUT -> 110;
            case RANGER -> 125;
            case VECTOR -> 140;
            case TEMPEST -> 160;
            case APEX -> 180;
            default -> 100;
        };
    }

    /**
     * Percent of the configured block cost a wright pays: its rotor's draw over its core's rating,
     * times its fabricator's draw.
     */
    public static int energyPercent(int rotor, int fabricator, int core) {
        return Math.round((float) rotorDraw(rotor) * fabricatorDraw(fabricator) / rotorDraw(core));
    }

    /** {@code base} Forge Energy scaled by {@link #energyPercent}, rounded up so a block never becomes free. */
    public static int energyCost(int base, int rotor, int fabricator, int core) {
        if (base <= 0) {
            return base;
        }
        long over = (long) base * rotorDraw(rotor) * fabricatorDraw(fabricator);
        long under = 100L * rotorDraw(core);
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, (over + under - 1) / under));
    }

    /** Short label for tooltips / Manage (e.g. {@code 5}, {@code 17.5}, {@code 55}). */
    public static String flyRateLabel(int tier) {
        double bps = flyBlocksPerSecond(tier);
        if (Math.abs(bps - Math.rint(bps)) < 1.0E-6D) {
            return Integer.toString((int) Math.rint(bps));
        }
        return String.format(Locale.ROOT, "%.1f", bps);
    }
}
