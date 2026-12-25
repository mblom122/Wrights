package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.wrights.client.CaptureClicks.Do;

class CaptureClicksTest {
    @Test
    void twoPlainClicksSetTheTwoCorners() {
        assertEquals(Do.FIRST, CaptureClicks.corner(false, false, false));
        assertEquals(Do.SECOND, CaptureClicks.corner(true, false, false));
    }

    @Test
    void shiftNeverLosesTheFirstCorner() {
        assertEquals(Do.NOTHING, CaptureClicks.corner(false, false, true));
        assertEquals(Do.SECOND, CaptureClicks.corner(true, false, true));
        assertEquals(Do.SECOND, CaptureClicks.corner(true, true, true));
    }

    @Test
    void withBothCornersTheNextClickCopies() {
        assertEquals(Do.COPY, CaptureClicks.next(true, true, false, true));
        assertEquals(Do.SECOND, CaptureClicks.next(true, false, false, true));
        assertEquals(Do.FIRST, CaptureClicks.next(false, false, false, true));
        // Shift still moves corner 2.
        assertEquals(Do.SECOND, CaptureClicks.next(true, true, true, true));
        // Changing the box of a saved blueprint goes on as before.
        assertEquals(Do.FIRST, CaptureClicks.next(true, true, false, false));
    }

    @Test
    void leftClickIsBackOnlyWhileThereIsSomethingToUndo() {
        assertEquals(false, CaptureClicks.back(false, false, false, false));
        assertEquals(true, CaptureClicks.back(false, true, false, false));
        assertEquals(true, CaptureClicks.back(true, false, false, false));
        // Move with its box: only a move in hand is let go of.
        assertEquals(false, CaptureClicks.back(false, true, true, false));
        assertEquals(true, CaptureClicks.back(false, true, true, true));
    }

    @Test
    void theCopyIsPlacedOnlyByANewClickAfterItShows() {
        int wait = CaptureClicks.SHOWN;
        // The button of corner 2 is still down.
        for (int tick = 0; tick < 40; tick++) {
            wait = CaptureClicks.wait(wait, true);
        }
        assertEquals(CaptureClicks.SHOWN, wait);
        wait = CaptureClicks.wait(wait, false);
        assertEquals(true, wait > 0);
        // The second click of a double-click starts the wait again.
        wait = CaptureClicks.wait(wait, true);
        assertEquals(CaptureClicks.SHOWN, wait);
        for (int tick = 0; tick < CaptureClicks.SHOWN; tick++) {
            wait = CaptureClicks.wait(wait, false);
        }
        assertEquals(0, wait);
        assertEquals(0, CaptureClicks.wait(0, true));
    }
}
