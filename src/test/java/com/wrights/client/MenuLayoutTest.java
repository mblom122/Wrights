package com.wrights.client;

import org.junit.jupiter.api.Test;

import com.wrights.client.QuickEditLayout.Area;

import static org.junit.jupiter.api.Assertions.*;

class MenuLayoutTest {
    /** 1920 x 1080 at GUI scale 1 to 4, 854 x 480 at 1 to 2, and the smallest the game makes. */
    private static final int[][] SCREENS = {{1920, 1080}, {960, 540}, {640, 360}, {480, 270}, {854, 480}, {427, 240}, {320, 240}};

    @Test
    void theWindowIsOnTheScreenAtEveryGuiScale() {
        for (int[] screen : SCREENS) {
            MenuLayout at = MenuLayout.of(screen[0], screen[1]);
            Area window = MenuLayout.WINDOW;
            assertTrue(at.toScreenX(window.x()) >= 0 && at.toScreenY(window.y()) >= 0);
            assertTrue(at.toScreenX(window.x() + window.w()) <= screen[0]);
            assertTrue(at.toScreenY(window.y() + window.h()) <= screen[1]);
            assertTrue(at.scale() <= 1F);
        }
    }

    @Test
    void theMouseIsWhereItIsDrawn() {
        for (int[] screen : SCREENS) {
            MenuLayout at = MenuLayout.of(screen[0], screen[1]);
            assertEquals(312, at.toCanvasX(at.toScreenX(312)), 0.001);
            assertEquals(226, at.toCanvasY(at.toScreenY(226)), 0.001);
        }
    }

    @Test
    void itIsInTheMiddle() {
        MenuLayout at = MenuLayout.of(960, 540);
        assertEquals(1F, at.scale());
        assertEquals(240, at.toScreenX(0), 0.001);
        assertEquals(135, at.toScreenY(0), 0.001);
    }

    @Test
    void theFixedPlacesAreInTheWindowAndApart() {
        Area[] places = {MenuLayout.NOTICE, MenuLayout.CORNER, MenuLayout.HOME, MenuLayout.BACK, MenuLayout.FOOT, MenuLayout.ACTION};
        for (int i = 0; i < places.length; i++) {
            MenuChecks.inside(places[i], MenuLayout.WINDOW);
            for (int j = i + 1; j < places.length; j++) {
                assertFalse(MenuChecks.overlap(places[i], places[j]), places[i] + " on " + places[j]);
            }
        }
    }

    /** The page items are dragged onto from JEI leaves room for its list to the right, in every window. */
    @Test
    void besideJeiTheWindowFitsAndLeavesRoom() {
        for (int[] screen : new int[][] {{480, 270}, {640, 360}, {960, 540}, {427, 240}, {320, 240}}) {
            MenuLayout at = MenuLayout.beside(screen[0], screen[1], 112);
            assertTrue(at.toScreenX(MenuLayout.WINDOW.x()) >= 0, "Left of the screen");
            assertTrue(at.toScreenX(MenuLayout.WINDOW.x() + MenuLayout.WINDOW.w()) <= screen[0] - 112 + 0.01, "No room for JEI in " + screen[0]);
            assertTrue(at.toScreenY(MenuLayout.WINDOW.y()) >= 0 && at.toScreenY(MenuLayout.WINDOW.y() + MenuLayout.WINDOW.h()) <= screen[1] + 0.01, "Too high");
            assertEquals(100, at.toCanvasX(at.toScreenX(100)), 0.01);
        }
    }
}
