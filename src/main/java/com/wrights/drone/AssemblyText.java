package com.wrights.drone;

import org.jetbrains.annotations.Nullable;

/** Why an assembler bench cannot start, as one line for its screen. */
public final class AssemblyText {
    private static final String PREFIX = "screen.wrights.assembler_";
    public static final String EMPTY = PREFIX + "empty";
    public static final String BEST = PREFIX + "best";
    public static final String ADVANCED = PREFIX + "advanced";
    public static final String RESEARCH = PREFIX + "research";
    /** "Needs 4 Ranger rotors", with nothing of it in the slot. */
    public static final String NEED = PREFIX + "need";
    /** "Needs 2 more Ranger rotors". */
    public static final String NEED_MORE = PREFIX + "need_more";
    /** "Needs a finished Scout": the count is that wright's tier. */
    public static final String NEED_WRIGHT = PREFIX + "need_wright";
    /** The result slot does not take the next wright. */
    public static final String ROOM_RESULT = PREFIX + "room_result";
    public static final String ROOM_PARTS = PREFIX + "room_parts";

    /** @param slot the part that is missing, {@code count} of it; null in the other reasons */
    public record Reason(String key, int count, @Nullable PartSlot slot) {
        private Reason(String key) {
            this(key, 0, null);
        }
    }

    /** A finished wright of that tier is missing. */
    public static Reason needsWright(int tier) {
        return new Reason(NEED_WRIGHT, tier, null);
    }

    private AssemblyText() {
    }

    /**
     * The first thing that is in the way, or null when the bench can start.
     *
     * @param target the tier it would build, or 0
     * @param wright whether there is a wright to work on
     * @param have parts of that tier in the slots, by {@link PartSlot#ordinal()}
     * @param full {@link #ROOM_RESULT} or {@link #ROOM_PARTS} when what comes out has nowhere to go, or null
     */
    @Nullable
    public static Reason reason(int target, boolean wright, int[] have, int[] needs, boolean researched, @Nullable String full) {
        if (target < WrightTier.SCOUT) {
            return new Reason(wright ? BEST : EMPTY);
        }
        if (target > AssemblyPlan.BASIC_TOP) {
            return new Reason(ADVANCED);
        }
        if (!researched) {
            return new Reason(RESEARCH);
        }
        for (PartSlot slot : PartSlot.UPGRADE_ORDER) {
            int missing = needs[slot.ordinal()] - have[slot.ordinal()];
            if (missing > 0) {
                return new Reason(have[slot.ordinal()] > 0 ? NEED_MORE : NEED, missing, slot);
            }
        }
        return full == null ? null : new Reason(full);
    }
}
