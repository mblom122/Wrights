package com.wrights.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HudMessageTest {
    /** Where the game centres the message for that height. */
    private static int middle(int screen, int bars) {
        return screen - Math.max(bars + 9, 68);
    }

    @Test
    void theMessageStandsRightAboveThePanel() {
        int screen = 270;
        for (int height : new int[] {30, 44, 56, 68}) {
            int bottom = screen - HudAnchor.HOTBAR_CLEARANCE;
            int top = bottom - height;
            int middle = middle(screen, HudAnchor.messageHeight(screen, 49, top, bottom));
            // The game writes from 4 above the middle to 5 under it.
            assertTrue(middle + 5 <= top, "It covers the panel");
            assertTrue(middle + 12 >= top, "It is far away from the panel");
        }
    }

    @Test
    void withNothingInTheWayItStaysWhereTheGamePutsIt() {
        assertEquals(49, HudAnchor.messageHeight(270, 49, -1, -1));
        assertEquals(49, HudAnchor.messageHeight(270, 49, 6, 60), "A panel at the top");
        assertEquals(39, HudAnchor.messageHeight(270, 39, 210, 224), "Only the short title, under the message");
    }
}
