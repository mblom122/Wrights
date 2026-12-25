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
}
