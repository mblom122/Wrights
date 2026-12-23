package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Line2D;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.client.ResearchMapLayout.Box;
import com.wrights.client.ResearchMapLayout.Project;
import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

class ResearchMapLayoutTest {
    private static final List<ResearchNode> NODES = List.of(ResearchNode.values());

    private static List<Project> projects() {
        return new ArrayList<>(NODES.stream().map(Project::of).toList());
    }

    /** Today's projects and the ones planned for digging. */
    private static List<Project> withDigging() {
        var more = projects();
        more.add(new Project("keep_blocks", Branch.DIGGING, 1, List.of("mining")));
        more.add(new Project("fortune_1", Branch.DIGGING, 2, List.of("keep_blocks", "modules")));
        more.add(new Project("silk_touch", Branch.DIGGING, 2, List.of("keep_blocks", "modules")));
        more.add(new Project("fortune_2", Branch.DIGGING, 3, List.of("fortune_1")));
        more.add(new Project("tool_slot", Branch.DIGGING, 4, List.of("fortune_2", "silk_touch")));
        more.add(new Project("fortune_3", Branch.DIGGING, 5, List.of("fortune_2")));
        return more;
    }

    private static void check(List<Project> projects) {
        ResearchMapLayout map = ResearchMapLayout.place(projects);
        for (Project project : projects) {
            var spot = map.at(project.id());
            String what = project.id() + " " + spot;
            assertTrue(map.ring(project.age()).has(spot.x(), spot.y()), what + " is outside its ring");
            for (int age = Ages.FIRST; age < project.age(); age++) {
                assertFalse(map.ring(age).has(spot.x(), spot.y()), what + " is inside ring " + age);
            }
            Box all = spot.picture().with(spot.name());
            boolean left = ResearchMapLayout.left(project.branch());
            boolean up = ResearchMapLayout.up(project.branch());
            assertTrue(left ? all.right() < 0 : all.left() > 0, what + " leaves its slice to the side");
            assertTrue(up ? all.bottom() < 0 : all.top() > 0, what + " leaves its slice up or down");
            assertFalse(ResearchMapLayout.LAB.meets(spot.picture()) || ResearchMapLayout.LAB.meets(spot.name()), what + " is on the lab");
            for (Project other : projects) {
                if (!other.id().equals(project.id())) {
                    var there = map.at(other.id());
                    assertFalse(spot.picture().meets(there.picture()) || spot.name().meets(there.name()) || spot.name().meets(there.picture()),
                            what + " is over " + other.id() + " " + there);
                }
            }
        }
    }

    private static int crossings(List<Project> projects) {
        int crossings = 0;
        ResearchMapLayout map = ResearchMapLayout.place(projects);
        var lines = map.lines();
        for (var one : lines) {
            var a = map.at(one.from());
            var b = map.at(one.to());
            for (var two : lines) {
                if (one == two || one.from().equals(two.from()) || one.to().equals(two.to()) || one.from().equals(two.to()) || one.to().equals(two.from())) {
                    continue;
                }
                var c = map.at(two.from());
                var d = map.at(two.to());
                crossings += Line2D.linesIntersect(a.x(), a.y(), b.x(), b.y(), c.x(), c.y(), d.x(), d.y()) ? 1 : 0;
            }
        }
        return crossings / 2;
    }

    @Test
    void everyProjectHasItsOwnPlaceInItsRingAndSlice() {
        check(projects());
        check(withDigging());
    }

    @Test
    void tenMoreFindRoomWhereverTheyCome() {
        for (Branch branch : Branch.values()) {
            for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
                var more = projects();
                for (int i = 0; i < 10; i++) {
                    more.add(new Project("extra_" + i, branch, age, i % 3 == 2 ? List.of("extra_" + (i - 1)) : List.of()));
                }
                check(more);
            }
            var more = projects();
            for (int i = 0; i < 10; i++) {
                more.add(new Project("extra_" + i, branch, 1 + i % 5, i < 5 ? List.of() : List.of("extra_" + (i - 5))));
            }
            check(more);
        }
    }

    @Test
    void linesNeverCross() {
        assertEquals(0, crossings(projects()));
        // Fortune I and Silk Touch both need the same two projects. Two and two always cross once.
        assertEquals(1, crossings(withDigging()));
    }

    @Test
    void noLineGoesFromOneSliceToAnother() {
        for (var line : ResearchMapLayout.build(NODES).lines()) {
            assertEquals(ResearchNode.byId(line.from()).branch(), ResearchNode.byId(line.to()).branch());
        }
        var more = projects();
        more.add(new Project("across", Branch.PORTS, 3, List.of("mining", "solar")));
        var map = ResearchMapLayout.place(more);
        assertEquals(List.of("solar"), map.lines().stream().filter(line -> line.to().equals("across")).map(ResearchMapLayout.Line::from).toList());
    }

    /** Rotors, cores, heads and Upgrade Kits each keep to one direction, a step further out for each age. */
    @Test
    void aChainRunsStraightOut() {
        var map = ResearchMapLayout.build(NODES);
        for (var group : List.of(ResearchNode.Group.ROTOR, ResearchNode.Group.CORE, ResearchNode.Group.FABRICATOR, ResearchNode.Group.CHASSIS)) {
            assertEquals(1, group.nodes().stream().map(node -> map.lane(node.id())).distinct().count(), group.name());
        }
        assertEquals(map.lane("assembler_fast_1"), map.lane("assembler_fast_2"));
    }

    @Test
    void theSameProjectsGiveTheSameMap() {
        var first = ResearchMapLayout.build(NODES);
        var second = ResearchMapLayout.build(NODES);
        for (var node : NODES) {
            assertEquals(first.at(node), second.at(node));
        }
        assertEquals(first.bounds(), second.bounds());
    }

    @Test
    void ringsAreWideEllipsesInsideEachOther() {
        var map = ResearchMapLayout.build(NODES);
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            var ring = map.ring(age);
            assertEquals(ResearchMapLayout.FLAT, ring.ry() / ring.rx(), 0.01);
            if (age > Ages.FIRST) {
                assertTrue(ring.rx() > map.ring(age - 1).rx() + 40);
            }
        }
        assertTrue(ResearchMapLayout.place(List.of()).ring(5).rx() > 0);
    }

    /** The whole map in the window: every hexagon can be told from the others and none is under a name plate. */
    @Test
    void theWholeMapFitsWithTheNamePlatesAroundIt() {
        var map = ResearchMapLayout.build(NODES);
        for (int[] size : new int[][] {{480, 270}, {960, 540}, {640, 360}, {427, 240}, {384, 216}, {320, 240}}) {
            var layout = ResearchLabLayout.of(size[0], size[1]);
            var area = layout.map();
            var view = new MapView();
            view.place(area.x(), area.y(), area.w(), area.h());
            double zoom = view.fit(map.bounds());
            view.jumpTo(0, 0, zoom);
            assertTrue(ResearchMap.ageHalf(zoom) >= (size[0] >= 480 ? 16 : 9), size[0] + ": no room for the names of the ages " + ResearchMap.ageHalf(zoom));
            for (var node : NODES) {
                double x = view.toScreenX(map.at(node).x());
                double y = view.toScreenY(map.at(node).y());
                String what = size[0] + "x" + size[1] + " " + node;
                assertTrue(area.has(x - 5, y - 5) && area.has(x + 5, y + 5), what + " is outside");
                assertTrue(ResearchMapLayout.up(node.branch()) || Math.abs(x - view.toScreenX(0)) >= ResearchMap.ageHalf(zoom) + 4, what + " is under the name of an age: " + Math.abs(x - view.toScreenX(0)));
                for (var plate : layout.plates()) {
                    assertFalse(new Box(x - 4, y - 4, 8, 8).meets(new Box(plate.x(), plate.y(), plate.w(), plate.h())), what + " is under a name plate");
                }
                for (var other : NODES) {
                    double away = Math.hypot(x - view.toScreenX(map.at(other).x()), y - view.toScreenY(map.at(other).y()));
                    assertTrue(node == other || away >= 8.5, what + " is on " + other + ": " + away);
                }
            }
        }
    }
}
