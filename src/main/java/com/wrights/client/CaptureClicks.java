package com.wrights.client;

/** What a right-click does with Two corners. */
final class CaptureClicks {
    enum Do {
        FIRST, SECOND, NOTHING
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
}
