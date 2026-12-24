package com.wrights.block;

/** What a click on a Crystal Grower does. */
public enum GrowerClick {
    /** Puts in from the hand what one crystal still needs. */
    INSERT,
    /** Takes the finished crystal. */
    TAKE,
    /** Opens the window. */
    OPEN;

    /** How many of an ingredient go in from the hand: what one crystal still misses, and no more. */
    public static int insert(int inHand, int have, int need) {
        return Math.clamp(need - have, 0, Math.max(0, inHand));
    }

    /** @param insert how many the hand can put in */
    public static GrowerClick of(int insert, boolean emptyHand, boolean finished) {
        return insert > 0 ? INSERT : emptyHand && finished ? TAKE : OPEN;
    }
}
