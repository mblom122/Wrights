package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.client.ResearchMapLayout.Project;
import com.wrights.research.ResearchNode;

class MapViewTest {
    private static final ResearchMapLayout.Bounds BOUNDS = new ResearchMapLayout.Bounds(-800, -500, 800, 500);
    private static final double WHOLE = 0.28;
    private MapView view;

    @BeforeEach
    void setUp() {
        view = new MapView();
        view.place(12, 37, 456, 192);
        view.keepIn(BOUNDS, WHOLE, 2);
        view.jumpTo(0, 0, 1);
    }

    private void settle() {
        for (int i = 0; i < 400 && view.moving(); i++) {
            view.tick(0.02);
        }
        assertFalse(view.moving());
    }

    @Test
    void itStartsWithTheLabInTheMiddle() {
        assertEquals(240, view.toScreenX(0), 0.01);
        assertEquals(133, view.toScreenY(0), 0.01);
    }

    @Test
    void screenAndMapAreEachOthersOpposite() {
        view.pan(-70, 33);
        view.zoomBy(3, 100, 90);
        settle();
        assertEquals(123, view.toMapX(view.toScreenX(123)), 0.01);
        assertEquals(-45, view.toMapY(view.toScreenY(-45)), 0.01);
    }

    @Test
    void aNotchIsTwelvePercentAndHasNoFixedSteps() {
        view.zoomBy(1, 240, 133);
        settle();
        assertEquals(1.12, view.zoom(), 1e-6);
        view.zoomBy(-0.25, 240, 133);
        settle();
        assertEquals(Math.pow(1.12, 0.75), view.zoom(), 1e-6);
    }

    @Test
    void notchesAddUpWhileItIsStillMoving() {
        for (int i = 0; i < 4; i++) {
            view.zoomBy(1, 300, 80);
            view.tick(0.01);
        }
        settle();
        assertEquals(Math.pow(1.12, 4), view.zoom(), 1e-6);
    }

    @Test
    void zoomKeepsThePointUnderTheMouseAllTheWay() {
        view.jumpTo(0, 0, WHOLE);
        double x = view.toMapX(330);
        double y = view.toMapY(80);
        view.zoomBy(12, 330, 80);
        double before = view.zoom();
        while (view.moving()) {
            view.tick(0.016);
            assertTrue(view.zoom() >= before, "it only grows");
            before = view.zoom();
            // As near as whole pixels allow.
            assertEquals(x, view.toMapX(330), 0.51 / view.zoom());
            assertEquals(y, view.toMapY(80), 0.51 / view.zoom());
        }
        assertEquals(WHOLE * Math.pow(1.12, 12), view.zoom(), 1e-6);
    }

    @Test
    void itStopsAtTheWholeMapAndAtTheClosest() {
        view.pan(-500, 200);
        view.zoomBy(-100, 20, 40);
        settle();
        assertEquals(WHOLE, view.zoom(), 1e-9);
        assertEquals(0, view.toMapX(240), 0.51 / WHOLE, "the whole map is in the middle");
        view.pan(50, 50);
        assertEquals(240, view.toScreenX(0), 0.51, "and has nowhere to go");
        view.zoomBy(100, 20, 40);
        settle();
        assertEquals(2, view.zoom(), 1e-9);
    }

    @Test
    void draggingMovesTheMapWithTheMouse() {
        double before = view.toScreenX(0);
        view.pan(25, -10);
        assertEquals(before + 25, view.toScreenX(0), 0.01);
        assertEquals(123, view.toScreenY(0), 0.01);
    }

    @Test
    void theMapIsNeverDraggedOutOfSight() {
        for (double zoom = WHOLE; zoom <= 2; zoom += 0.07) {
            view.jumpTo(0, 0, zoom);
            for (int[] way : new int[][] {{1, 0}, {-1, 1}, {0, -1}, {1, 1}}) {
                view.pan(way[0] * 90000, way[1] * 90000);
                assertTrue(Math.hypot(view.toMapX(240) / 800, view.toMapY(133) / 500) <= 1.01, "the middle of the window is on the map at " + zoom);
            }
        }
    }

    @Test
    void aFlightLandsWhereItShould() {
        view.flyTo(300, -200, 1.5);
        settle();
        assertEquals(1.5, view.zoom(), 1e-9);
        assertEquals(300, view.toMapX(240), 0.51);
    }

    /** What Micke saw: names jumped. At any zoom, wherever the map is, a name is at the same place under its platform. */
    @Test
    void namesStayUnderTheirPlatformsAtEveryZoomAndPlace() {
        var map = ResearchMapLayout.build(List.of(ResearchNode.values()));
        var random = new Random(4);
        for (double pixel : new double[] {1, 0.5, 1 / 3.0, 1 / 3.6}) {
            view.pixel(pixel);
            view.keepIn(map.bounds(), WHOLE, 2);
            for (int step = 0; step < 50; step++) {
                view.jumpTo(0, 0, WHOLE + (2 - WHOLE) * step / 49);
                double zoom = view.zoom();
                double[][] first = null;
                for (int i = 0; i < 20; i++) {
                    view.pan(random.nextDouble(-300, 300), random.nextDouble(-200, 200));
                    double[][] now = new double[ResearchNode.values().length][];
                    double lab = view.toScreenX(0);
                    for (var node : ResearchNode.values()) {
                        double x = view.dotX(map.at(node).x());
                        double y = view.dotY(map.at(node).y());
                        assertEquals(Math.rint(x / pixel), x / pixel, 1e-6, "Not on a whole pixel");
                        assertEquals(Math.rint(y / pixel), y / pixel, 1e-6, "Not on a whole pixel");
                        var name = MapMarks.name(x, y, zoom, pixel, 70);
                        assertEquals(x, name.left() + name.w() / 2, 1e-6, "The name is in the middle under its platform");
                        assertEquals(ResearchMapLayout.UNDER * zoom + 1, name.top() - y, pixel / 2 + 1e-6, "Always as far under it");
                        assertEquals(70 * MapMarks.SCALE + 2 * MapMarks.SIDE, name.w(), 1e-6, "Names keep their size");
                        now[node.ordinal()] = new double[] {x - lab, name.left() - x, name.top() - y};
                    }
                    first = first == null ? now : first;
                    for (int n = 0; n < now.length; n++) {
                        for (int k = 0; k < 3; k++) {
                            assertEquals(first[n][k], now[n][k], 1e-6, ResearchNode.values()[n] + " moved " + k + " at zoom " + zoom);
                        }
                    }
                }
            }
        }
    }

    @Test
    void namesNeverMeetFromTheZoomTheyShowAt() {
        var today = new ArrayList<>(List.of(ResearchNode.values()).stream().map(Project::of).toList());
        namesAreFree(today);
        for (var branch : ResearchNode.Branch.values()) {
            for (int age = 1; age <= 5; age += 2) {
                var more = new ArrayList<>(today);
                for (int i = 0; i < 10; i++) {
                    more.add(new Project("extra_" + i, branch, age, List.of()));
                }
                namesAreFree(more);
            }
        }
    }

    @Test
    void namesKeepTheirPlaceWithAllThatIsPlanned() {
        namesAreFree(ResearchMapLayoutTest.withPower());
        namesAreFree(ResearchMapLayoutTest.withAll());
    }

    private static void namesAreFree(List<Project> projects) {
        var map = ResearchMapLayout.place(projects);
        double names = map.namesFrom();
        assertTrue(names > 0.3 && names <= 1.05, "names from " + names);
        for (int step = 0; step < 12; step++) {
            double zoom = names + (2 - names) * step / 11;
            for (int i = 0; i < projects.size(); i++) {
                var a = map.at(projects.get(i).id());
                var name = MapMarks.name(a.x() * zoom, a.y() * zoom, zoom, 0.0001, 500);
                assertFalse(MapMarks.state(a.x() * zoom, a.y() * zoom, zoom).meets(name), "its own mark at " + zoom);
                for (int j = 0; j < projects.size(); j++) {
                    if (i != j) {
                        var b = map.at(projects.get(j).id());
                        String what = projects.get(i).id() + " and " + projects.get(j).id() + " at " + zoom;
                        assertFalse(name.meets(MapMarks.name(b.x() * zoom, b.y() * zoom, zoom, 0.0001, 500)), what);
                        assertFalse(name.meets(MapMarks.picture(b.x() * zoom, b.y() * zoom, zoom)), what + " picture");
                    }
                }
            }
        }
    }
}
