package com.wrights.client;

/** What the clicks of the Copy tool do: right-click is on, left-click is back. */
final class CaptureClicks {
    enum Do {
        FIRST, SECOND, COPY, NOTHING
    }

    private CaptureClicks() {
    }

    /**
     * The first click sets corner 1 and the next one corner 2, without any key. Shift + right-click sets corner 2 too,
     * as it always has, and never touches corner 1.
     */
    static Do corner(boolean first, boolean second, boolean shift) {
        if (shift) {
            return first ? Do.SECOND : Do.NOTHING;
        }
        return first && !second ? Do.SECOND : Do.FIRST;
    }

    /**
     * What a right-click does with Two corners.
     *
     * @param quick whether the copy goes straight on to paste. Not when the box of a saved blueprint is changed.
     */
    static Do next(boolean first, boolean second, boolean shift, boolean quick) {
        return quick && first && second && !shift ? Do.COPY : corner(first, second, shift);
    }

    /**
     * Whether a left-click goes one step back. Else it is the ordinary one.
     *
     * @param later   whether the box is being copied, or the copy is in hand
     * @param first   whether corner 1 is set
     * @param move    whether the way of copying is Move, which can do nothing without its box
     * @param grabbed whether the box is being moved
     */
    static boolean back(boolean later, boolean first, boolean move, boolean grabbed) {
        return later || (move ? grabbed : first);
    }

    /** Ticks the copy hangs there, with the button up, before a click places it. */
    static final int SHOWN = 5;

    /** The ticks left to wait: from the start again while the button is down, so a double-click never places anything. */
    static int wait(int left, boolean down) {
        return left <= 0 ? 0 : down ? SHOWN : left - 1;
    }
}
