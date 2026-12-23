package com.wrights.client;

import java.util.List;

import com.wrights.client.QuickEditLayout.Area;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class QuickEditLayoutTest {
    private static final int[] FEW = {16, 16};
    /** Ten form tiles and every row the Box shape can have. */
    private static final int[] BOX = {88, 16, 16, 16, 16, 16, 16};
    private static final int[] TOO_MANY = {88, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16};
    private static final int[][] SCREENS = {{480, 270}, {320, 240}, {400, 240}, {640, 360}, {960, 540}};

    private static boolean overlap(Area a, Area b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    private static void inside(Area inner, Area outer) {
        assertTrue(inner.w() > 0 && inner.h() > 0, "empty " + inner);
        assertTrue(inner.x() >= outer.x() && inner.y() >= outer.y() && inner.x() + inner.w() <= outer.x() + outer.w()
                && inner.y() + inner.h() <= outer.y() + outer.h(), inner + " in " + outer);
    }

    @Test
    void everythingStaysOnTheScreenAndApart() {
        for (int[] screen : SCREENS) {
            for (int[] rows : new int[][] {FEW, BOX, TOO_MANY}) {
                QuickEditLayout layout = QuickEditLayout.of(screen[0], screen[1], rows);
                Area all = new Area(0, 0, screen[0], screen[1]);
                inside(layout.panel(), all);
                inside(layout.view(), layout.panel());
                inside(layout.footer(), layout.panel());
                assertFalse(overlap(layout.view(), layout.footer()));
                if (layout.left() != null) {
                    inside(layout.left(), all);
                    assertFalse(overlap(layout.left(), layout.panel()));
                }
            }
        }
    }

    @Test
    void rowsNeverOverlapAndEveryRowCanBeScrolledIntoView() {
        for (int[] screen : SCREENS) {
            for (int[] rows : new int[][] {FEW, BOX, TOO_MANY}) {
                QuickEditLayout layout = QuickEditLayout.of(screen[0], screen[1], rows);
                for (int i = 0; i < rows.length; i++) {
                    if (i > 0) {
                        assertTrue(layout.rowTops()[i] >= layout.rowTops()[i - 1] + rows[i - 1], "row " + i);
                    }
                    int scroll = layout.scrollTo(i, rows[i], 0);
                    assertTrue(scroll >= 0 && scroll <= layout.maxScroll());
                    int top = layout.rowTops()[i] - scroll;
                    assertTrue(top >= 0 && top + rows[i] <= layout.view().h(), "row " + i + " at " + top);
                }
            }
        }
    }

    @Test
    void scrollsOnlyWhenTheRowsDoNotFit() {
        assertEquals(0, QuickEditLayout.of(480, 270, BOX).maxScroll());
        QuickEditLayout small = QuickEditLayout.of(320, 240, TOO_MANY);
        assertEquals(small.contentHeight() - small.view().h(), small.maxScroll());
        assertTrue(small.maxScroll() > 0);
    }

    @Test
    void aRowAlreadyInViewDoesNotMoveTheScroll() {
        QuickEditLayout layout = QuickEditLayout.of(320, 240, TOO_MANY);
        assertEquals(20, layout.scrollTo(3, 16, 20));
    }

    @Test
    void theHologramIsLeftOutOnNarrowScreens() {
        assertNull(QuickEditLayout.of(399, 270, BOX).left());
        assertNotNull(QuickEditLayout.of(400, 270, BOX).left());
    }

    @Test
    void splittingFillsTheRowWithoutOverlap() {
        Area row = new Area(7, 3, 201, 16);
        for (int count = 1; count <= 5; count++) {
            List<Area> parts = QuickEditLayout.split(row, count, 4);
            assertEquals(count, parts.size());
            assertEquals(7, parts.getFirst().x());
            assertEquals(208, parts.getLast().x() + parts.getLast().w());
            for (int i = 1; i < count; i++) {
                assertEquals(4, parts.get(i).x() - parts.get(i - 1).x() - parts.get(i - 1).w());
            }
        }
    }

    @Test
    void theBarGrowsWithTheValueAndIsNeverEmpty() {
        for (int max : new int[] {9, 12, 64, 512}) {
            int last = 0;
            for (int value = 1; value <= max; value++) {
                int lit = QuickEditLayout.barSegments(value, 1, max, 16);
                assertTrue(lit >= Math.max(1, last) && lit <= 16, value + " of " + max + " is " + lit);
                last = lit;
            }
            assertEquals(16, last);
        }
        assertEquals(16, QuickEditLayout.barSegments(1, 1, 1, 16));
    }
}
