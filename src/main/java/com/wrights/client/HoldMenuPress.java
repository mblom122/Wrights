package com.wrights.client;

/**
 * One mouse button while the Shift menu is about. The game repeats the click of a held button, so this
 * makes one press one step, and keeps a press the menu used away from the world until it is let go.
 */
final class HoldMenuPress {
    enum Result {
        /** The world gets the click. */
        PASS,
        /** Nobody gets it. */
        SWALLOW,
        /** The menu takes one step. */
        STEP
    }

    /** The press was made before the menu could take it. */
    private boolean early;
    /** The menu used this press. */
    private boolean used;
    /** The button went down and the game has not made a click of it yet. */
    private boolean fresh;

    /**
     * The button went down again. The game looks at it only once a tick, so one that is let go of and pressed between
     * two looks would seem to be held all the time, and the second click would be lost.
     */
    void pressed() {
        early = used = false;
        fresh = true;
    }

    void menuOpened(boolean down) {
        early = down && !fresh;
    }

    /** @param takes whether the menu wants this button at the level it is on */
    Result click(boolean open, boolean takes) {
        fresh = false;
        if (used) {
            return Result.SWALLOW;
        }
        if (!open) {
            return Result.PASS;
        }
        if (!takes) {
            early = true;
            return Result.PASS;
        }
        if (early) {
            return Result.SWALLOW;
        }
        used = true;
        return Result.STEP;
    }

    void tick(boolean down) {
        fresh = false;
        if (!down) {
            early = used = false;
        }
    }
}
