package com.wrights.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Nothing on the screen covers the words of the Controller, in a large window or a small one. */
class HudPlacesTest {
    private static final int[][] SCREENS = {{480, 270}, {427, 240}, {320, 240}, {320, 180}, {640, 360}, {960, 540}};

    private static boolean meet(int[] box, int width, int height, int left, int top, int right, int bottom) {
        return box[0] < right && box[0] + width > left && box[1] < bottom && box[1] + height > top;
    }

    @Test
    void aBoxBesideTheHotbarNeverRunsBehindIt() {
        for (int[] screen : SCREENS) {
            int w = screen[0];
            int h = screen[1];
            for (int width : new int[] {80, 150, 230}) {
                int top = h - HudAnchor.HOTBAR_CLEARANCE - 46;
                int[] help = {w / 2 - 100, top, w / 2 + 100, h - HudAnchor.HOTBAR_CLEARANCE};
                // Where "Left" puts it, as the player has it at first.
                int x = Math.max(2, HudAnchor.hotbarLeft(w) - HudAnchor.HOTBAR_GAP - width);
                for (int hand = 0; hand < 3; hand++) {
                    // Nothing in the other hand, a slot for it on the left, or on the right.
                    int[] bar = HudAnchor.hotbar(w, hand == 1, hand == 2);
                    int[] box = HudAnchor.clear(HudAnchor.beside(x, HudAnchor.LEFT, w, width, bar), h - 24, w, h, width, 22, help, bar);
                    String where = width + " wide on " + w + " x " + h + ", hand " + hand;
                    assertFalse(meet(box, width, 22, bar[0], h - 39, bar[1], h), where + " is behind the hotbar");
                    assertFalse(meet(box, width, 22, help[0], help[1], help[2], help[3]), where + " is on the help");
                    assertTrue(box[0] >= 0 && box[0] + width <= w && box[1] >= 0 && box[1] + 22 <= h, where + " is off the screen");
                }
            }
        }
        assertArrayEquals(new int[] {65, 246}, HudAnchor.clear(65, 246, 480, 270, 80, 22, new int[] {180, 180, 300, 224}, HudAnchor.hotbar(480, false, false)), "With room it stays beside the hotbar");
        assertEquals(36, HudAnchor.beside(65, HudAnchor.LEFT, 480, 80, HudAnchor.hotbar(480, true, false)), "It goes further out for the slot of the other hand");
        assertEquals(364, HudAnchor.beside(335, HudAnchor.RIGHT, 480, 80, HudAnchor.hotbar(480, false, true)), "The same on the right");
    }

    @Test
    void messagesNeverStandOnTheHelp() {
        for (int[] screen : SCREENS) {
            int h = screen[1];
            for (int size : new int[] {40, 60}) {
                for (int[] help : new int[][] {{h - 100, h - 46}, {6, 60}}) {
                    for (int y = 2; y <= h - size - 2; y += 3) {
                        int at = HudAnchor.apart(y, size, h, help[0], help[1]);
                        assertTrue(at + size <= help[0] || at >= help[1], size + " high at " + y + " on " + h);
                        assertTrue(at >= 0 && at + size <= h, size + " high at " + y + " is off the screen of " + h);
                    }
                }
            }
        }
        assertTrue(HudAnchor.apart(50, 60, 270, -1, -1) == 50, "Without help they stay");
    }

    @Test
    void theKeyListLeavesTheMiddleFree() {
        for (int[] screen : new int[][] {{480, 270}, {640, 360}, {960, 540}}) {
            assertTrue(2 + 285 * HudAnchor.besideMiddle(screen[0], 285) <= screen[0] / 2F - 80, "On " + screen[0]);
        }
    }

    @Test
    void messagesAtTheSideLeaveTheMiddleFree() {
        for (int[] screen : new int[][] {{480, 270}, {640, 360}, {960, 540}}) {
            assertTrue(6 + HudAnchor.messageWidth(screen[0], 280) <= screen[0] / 2 - 76, "On " + screen[0]);
        }
    }

    @Test
    void aLineOfHelpFitsTheScreen() {
        for (int[] screen : SCREENS) {
            assertTrue(HudAnchor.lineWidth(screen[0]) + 16 <= screen[0] - 4, "On " + screen[0]);
            assertTrue(HudAnchor.lineWidth(screen[0]) >= 280, "Too narrow on " + screen[0]);
        }
    }

    @Test
    void theNamesOfTheRolesStandOverTheHearts() {
        for (int[] screen : SCREENS) {
            for (int bars : new int[] {39, 49, 59}) {
                StorageHud.Places places = StorageHud.places(screen[0], screen[1], bars);
                String where = screen[0] + " x " + screen[1] + " with bars " + bars;
                float bottom = screen[1] - (HoldMenuLayout.HEIGHT - places.rowBottom()) * places.scale();
                assertTrue(bottom <= screen[1] - bars, where + ": the names are on the hearts");
                assertTrue(places.headBottom() <= places.row() - 28, where + ": the head is on the roles");
                float aim = HoldMenuLayout.HEIGHT - screen[1] / 2F / places.scale();
                assertTrue(places.headTop() >= aim + 6 || places.headBottom() <= aim - 6, where + ": the head hides what is aimed at");
                float top = screen[1] - (HoldMenuLayout.HEIGHT - places.headTop()) * places.scale();
                assertTrue(top >= 0, where + ": the head is off the screen");
            }
        }
    }

    @Test
    void theGamesMessageStandsClearOfTheRoles() {
        for (int[] screen : SCREENS) {
            for (int bars : new int[] {39, 49, 59}) {
                int[] panel = StorageHud.panel(StorageHud.places(screen[0], screen[1], bars), screen[0], screen[1]);
                String where = screen[0] + " x " + screen[1] + " with bars " + bars;
                // The game writes from 4 above that height to 5 under it.
                int middle = screen[1] - Math.max(HudAnchor.messageHeight(screen[1], bars, panel[1], panel[3]) + 9, 68);
                assertTrue(middle + 5 <= panel[1], where + ": the message is on the roles or the words over them");
                assertTrue(middle - 4 >= 0, where + ": the message is off the screen");
            }
        }
    }

    @Test
    void helpThePlayerHasMovedIsLiftedOffTheHearts() {
        assertEquals(240 - HudAnchor.HOTBAR_CLEARANCE - 70, HudAnchor.overBars(10, 155, 300, 70, 320, 240), "five lines near the bottom");
        assertEquals(100, HudAnchor.overBars(10, 100, 300, 70, 320, 240), "clear of the bars already");
        assertEquals(170, HudAnchor.overBars(2, 170, 60, 60, 320, 240), "beside the hotbar");
        assertEquals(200, HudAnchor.overBars(10, 200, 300, 14, 320, 240), "put on the bars on purpose");
    }
}
