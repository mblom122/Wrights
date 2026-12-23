package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.research.ResearchNode;

class MapViewTest {
    private static final ResearchMapLayout.Bounds BOUNDS = new ResearchMapLayout.Bounds(-800, -500, 800, 500);
    private MapView view;

    @BeforeEach
    void setUp() {
        view = new MapView();
        view.place(12, 37, 456, 192);
        view.keepIn(BOUNDS);
        view.jumpTo(0, 0, 1);
    }

    @Test
    void itStartsWithTheLabInTheMiddle() {
        assertEquals(240, view.toScreenX(0), 0.01);
        assertEquals(133, view.toScreenY(0), 0.01);
    }

    @Test
    void screenAndMapAreEachOthersOpposite() {
        view.pan(-70, 33);
        view.zoom(1.5, 100, 90);
        assertEquals(123, view.toMapX(view.toScreenX(123)), 0.01);
        assertEquals(-45, view.toMapY(view.toScreenY(-45)), 0.01);
    }

    @Test
    void zoomKeepsThePointUnderTheMouse() {
        for (double zoom : new double[] {1.25, 1.5, 1.25, 1}) {
            double x = view.toMapX(300);
            double y = view.toMapY(80);
            view.zoom(zoom, 300, 80);
            // As near as whole pixels allow.
            assertEquals(x, view.toMapX(300), 0.51);
            assertEquals(y, view.toMapY(80), 0.51);
        }
    }

    @Test
    void draggingMovesTheMapWithTheMouse() {
        double before = view.toScreenX(0);
        view.pan(25, -10);
        assertEquals(before + 25, view.toScreenX(0), 0.01);
        assertEquals(123, view.toScreenY(0), 0.01);
    }

    @Test
    void theMiddleStaysInItsPartOfTheMap() {
        view.pan(-90000, 90000);
        assertEquals(800, view.toMapX(240), 0.51);
        assertEquals(-500, view.toMapY(133), 0.51);
    }

    @Test
    void aFlightLandsWhereItShould() {
        view.flyTo(300, -200, 1.5);
        for (int i = 0; i < 200 && view.flying(); i++) {
            view.tick(0.05);
        }
        assertFalse(view.flying());
        assertEquals(1.5, view.zoom(), 1e-9);
        assertEquals(300, view.toMapX(240), 0.51);
    }

    /** What Micke saw: names and marks jumped when the map was dragged. */
    @Test
    void nothingMovesOnItsPlatformWhenTheMapIsDragged() {
        var map = ResearchMapLayout.build(List.of(ResearchNode.values()));
        var random = new Random(4);
        for (double pixel : new double[] {1, 0.5, 1 / 3.0, 1 / 3.6}) {
            view.pixel(pixel);
            view.keepIn(map.bounds());
            for (double zoom : MapView.STEPS) {
                view.jumpTo(0, 0, zoom);
                double[][] first = new double[ResearchNode.values().length][];
                double labX = view.toScreenX(0);
                double labY = view.toScreenY(0);
                for (var node : ResearchNode.values()) {
                    first[node.ordinal()] = marks(map, node, labX, labY);
                }
                for (int i = 0; i < 200; i++) {
                    view.pan(random.nextDouble(-300, 300), random.nextDouble(-200, 200));
                    double x = view.toScreenX(0);
                    double y = view.toScreenY(0);
                    assertEquals(Math.rint(x / pixel), x / pixel, 1e-6, "Not on a whole pixel");
                    assertEquals(Math.rint(y / pixel), y / pixel, 1e-6, "Not on a whole pixel");
                    for (var node : ResearchNode.values()) {
                        double[] now = marks(map, node, x, y);
                        for (int k = 0; k < now.length; k++) {
                            assertEquals(first[node.ordinal()][k], now[k], 1e-6, node + " mark " + k);
                        }
                    }
                }
            }
        }
    }

    /** Where the platform is from the lab, and each mark from the platform. */
    private double[] marks(ResearchMapLayout map, ResearchNode node, double labX, double labY) {
        double x = view.toScreenX(map.at(node).x());
        double y = view.toScreenY(map.at(node).y());
        double zoom = view.zoom();
        var name = MapMarks.name(x, y, zoom, 70);
        var state = MapMarks.state(x, y, zoom);
        var queue = MapMarks.queue(x, y, zoom);
        assertEquals(x, name.left() + name.w() / 2, 1e-6, "The name is in the middle under its platform");
        return new double[] {x - labX, y - labY, name.left() - x, name.top() - y, name.w(), state.left() - x, state.top() - y, queue.left() - x, queue.top() - y};
    }

    @Test
    void namesAndMarksStayInTheRoomTheMapGivesThem() {
        for (double zoom : MapView.STEPS) {
            var spot = new ResearchMapLayout.Spot(0, 0);
            var name = MapMarks.name(0, 0, zoom, 500);
            assertTrue(name.w() <= spot.name().w() * zoom + 0.01 && name.bottom() <= spot.name().bottom() * zoom + 0.01, name + " at " + zoom);
            assertFalse(MapMarks.state(0, 0, zoom).meets(name));
            assertFalse(MapMarks.queue(0, 0, zoom).meets(MapMarks.state(0, 0, zoom)));
        }
    }
}
