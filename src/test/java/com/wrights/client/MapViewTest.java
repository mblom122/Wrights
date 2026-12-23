package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MapViewTest {
    private static final ResearchMapLayout.Bounds BOUNDS = new ResearchMapLayout.Bounds(-800, -500, 800, 500);
    private MapView view;

    @BeforeEach
    void setUp() {
        view = new MapView(BOUNDS);
        view.place(12, 37, 456, 192);
    }

    @Test
    void itStartsWithTheLabInTheMiddle() {
        assertEquals(240, view.toScreenX(0), 0.01);
        assertEquals(133, view.toScreenY(0), 0.01);
    }

    @Test
    void screenAndMapAreEachOthersOpposite() {
        view.pan(-70, 33);
        view.zoom(2, 100, 90);
        assertEquals(123, view.toMapX(view.toScreenX(123)), 0.01);
        assertEquals(-45, view.toMapY(view.toScreenY(-45)), 0.01);
    }

    @Test
    void zoomKeepsThePointUnderTheMouse() {
        for (int steps : new int[] {1, 2, -1, -3, 1}) {
            double x = view.toMapX(300);
            double y = view.toMapY(80);
            view.zoom(steps, 300, 80);
            assertEquals(x, view.toMapX(300), 0.01);
            assertEquals(y, view.toMapY(80), 0.01);
        }
    }

    @Test
    void zoomStopsAtBothEnds() {
        view.zoom(100, 200, 100);
        assertEquals(1.5, view.zoom(), 1e-6);
        view.zoom(-100, 200, 100);
        assertEquals(0.35, view.zoom(), 1e-6);
    }

    @Test
    void draggingMovesTheMapWithTheMouse() {
        double before = view.toScreenX(0);
        view.pan(25, -10);
        assertEquals(before + 25, view.toScreenX(0), 0.01);
        assertEquals(123, view.toScreenY(0), 0.01);
    }

    @Test
    void theMapCannotBeDraggedAway() {
        for (int[] way : new int[][] {{1, 1}, {-1, 1}, {1, -1}, {-1, -1}, {0, 1}, {1, 0}}) {
            for (int i = 0; i < 200; i++) {
                view.pan(way[0] * 500, way[1] * 500);
            }
            double x = view.toMapX(240);
            double y = view.toMapY(133);
            assertTrue(Math.hypot(x / 800, y / 500) <= 1.001, "The middle of the view is off the map: " + x + ", " + y);
        }
    }

    @Test
    void flyingEndsExactlyThereAndDraggingStopsIt() {
        view.flyTo(200, -100, 1);
        for (int i = 0; i < 100 && view.flying(); i++) {
            view.tick(0.05);
        }
        assertFalse(view.flying());
        assertEquals(240, view.toScreenX(200), 0.01);
        assertEquals(133, view.toScreenY(-100), 0.01);
        assertEquals(1, view.zoom(), 1e-6);
        view.flyTo(0, 0, 0.5);
        view.tick(0.05);
        view.pan(3, 3);
        assertFalse(view.flying());
    }

    @Test
    void aFlightTakesTheSameTimeAtAnyFrameRate() {
        view.flyTo(300, 0, 1);
        view.tick(0.2);
        double slow = view.toMapX(240);
        MapView fast = new MapView(BOUNDS);
        fast.place(12, 37, 456, 192);
        fast.flyTo(300, 0, 1);
        for (int i = 0; i < 20; i++) {
            fast.tick(0.01);
        }
        assertEquals(slow, fast.toMapX(240), 0.5);
    }

    @Test
    void aNewWindowSizeKeepsTheSamePlaceInTheMiddle() {
        view.flyTo(150, 60, 0.8);
        view.tick(10);
        view.place(4, 30, 300, 150);
        assertEquals(154, view.toScreenX(150), 0.01);
        assertEquals(105, view.toScreenY(60), 0.01);
    }
}
