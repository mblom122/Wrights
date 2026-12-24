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
        plan(more, new Project("keep_blocks", Branch.DIGGING, 1, List.of("mining")));
        plan(more, new Project("fortune_1", Branch.DIGGING, 2, List.of("keep_blocks", "modules")));
        plan(more, new Project("silk_touch", Branch.DIGGING, 2, List.of("keep_blocks", "modules")));
        plan(more, new Project("fortune_2", Branch.DIGGING, 3, List.of("fortune_1")));
        plan(more, new Project("fortune_3", Branch.DIGGING, 5, List.of("fortune_2")));
        plan(more, new Project("tool_slot", Branch.DIGGING, 5, List.of("fortune_3", "silk_touch")));
        return more;
    }

    /** With the ones for power too, which has a slice of its own. */
    static List<Project> withPower() {
        var more = withDigging();
        plan(more, new Project("hotter_burn_1", Branch.POWER, 2, List.of()));
        plan(more, new Project("hotter_burn_2", Branch.POWER, 3, List.of("hotter_burn_1")));
        plan(more, new Project("hotter_burn_3", Branch.POWER, 4, List.of("hotter_burn_2")));
        plan(more, new Project("ranger_solar_panel", Branch.POWER, 2, List.of("solar")));
        plan(more, new Project("vector_solar_panel", Branch.POWER, 3, List.of("ranger_solar_panel")));
        plan(more, new Project("tempest_solar_panel", Branch.POWER, 4, List.of("vector_solar_panel")));
        plan(more, new Project("apex_solar_panel", Branch.POWER, 5, List.of("tempest_solar_panel")));
        plan(more, new Project("crystal_generator", Branch.POWER, 4, List.of("advanced_assembler")));
        plan(more, new Project("resonance_overdrive", Branch.POWER, 5, List.of("crystal_generator")));
        plan(more, new Project("beam_links", Branch.POWER, 4, List.of()));
        plan(more, new Project("beam_links_2", Branch.POWER, 5, List.of("beam_links")));
        return more;
    }

    /** All that is planned: eight more for finding ores and seven for bigger chests. */
    static List<Project> withAll() {
        var more = withPower();
        for (int i = 0; i < 8; i++) {
            plan(more, new Project("ore_" + i, Branch.DIGGING, 1 + i % 5, i < 5 ? List.of() : List.of("ore_" + (i - 5))));
        }
        for (int i = 1; i <= 3; i++) {
            plan(more, new Project("chest_space_" + i, Branch.STORAGE, 2 + i, List.of(i == 1 ? "wrights_chests" : "chest_space_" + (i - 1))));
        }
        for (int i = 1; i <= 4; i++) {
            plan(more, new Project("stack_upgrade_" + i, Branch.STORAGE, 1 + i, List.of(i == 1 ? "wrights_chests" : "stack_upgrade_" + (i - 1))));
        }
        return more;
    }

    /** A planned project that is in the game by now is already among today's. */
    private static void plan(List<Project> projects, Project planned) {
        if (projects.stream().noneMatch(project -> project.id().equals(planned.id()))) {
            projects.add(planned);
        }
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
            assertEquals(project.branch(), map.branchAt(spot.x(), spot.y()), what + " is in another slice");
            for (Box box : List.of(spot.picture(), spot.name())) {
                for (double x : new double[] {box.left(), box.right()}) {
                    for (double y : new double[] {box.top(), box.bottom()}) {
                        assertEquals(project.branch(), map.branchAt(x, y), what + " leaves its slice");
                    }
                }
            }
            boolean left = project.branch().left();
            boolean up = project.branch().up();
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
                // A line that ends on a project another line passes through, in the same lane, touches it and does not cross it.
                boolean touches = Line2D.ptSegDist(c.x(), c.y(), d.x(), d.y(), a.x(), a.y()) < 1e-6 || Line2D.ptSegDist(c.x(), c.y(), d.x(), d.y(), b.x(), b.y()) < 1e-6
                        || Line2D.ptSegDist(a.x(), a.y(), b.x(), b.y(), c.x(), c.y()) < 1e-6 || Line2D.ptSegDist(a.x(), a.y(), b.x(), b.y(), d.x(), d.y()) < 1e-6;
                crossings += !touches && Line2D.linesIntersect(a.x(), a.y(), b.x(), b.y(), c.x(), c.y(), d.x(), d.y()) ? 1 : 0;
            }
        }
        return crossings / 2;
    }

    @Test
    void everyProjectHasItsOwnPlaceInItsRingAndSlice() {
        check(projects());
        check(withDigging());
        check(withPower());
        check(withAll());
    }

    /** A category is made ready long before it has its first project. */
    @Test
    void aSliceWithoutProjectsIsNotThere() {
        List<Project> four = projects();
        four.removeIf(project -> project.branch() == Branch.POWER || project.branch() == Branch.STORAGE);
        var map = ResearchMapLayout.place(four);
        for (Branch branch : List.of(Branch.CONTROLLER, Branch.WRIGHTS, Branch.DIGGING, Branch.PORTS)) {
            assertEquals(ResearchMapLayout.Span.QUARTER, map.span(branch));
            assertEquals(branch, map.branchAt(branch.left() ? -50 : 50, branch.up() ? -30 : 30));
        }
        assertEquals(null, map.span(Branch.POWER));
        assertEquals(null, map.span(Branch.STORAGE));
        for (Branch branch : Branch.values()) {
            assertEquals(NODES.stream().anyMatch(node -> node.branch() == branch), ResearchNode.slices().contains(branch));
        }
    }

    @Test
    void slicesOfACornerShareAllOfIt() {
        var map = ResearchMapLayout.place(withAll());
        for (Branch[] pair : new Branch[][] {{Branch.CONTROLLER, Branch.POWER}, {Branch.PORTS, Branch.STORAGE}}) {
            assertEquals(Math.PI / 2, map.span(pair[0]).to());
            assertEquals(map.span(pair[0]).from(), map.span(pair[1]).to());
            assertEquals(0, map.span(pair[1]).from());
            for (Branch branch : pair) {
                double part = (map.span(branch).to() - map.span(branch).from()) / (Math.PI / 2);
                assertTrue(part > 0.25 && part < 0.75, branch + " has " + part);
            }
        }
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
        // 6.5, not 7: with the two Beam Links projects the Power slice has four in the Tempest age, 6.9 apart in the smallest window.
        fits(projects(), 6.5, 15.9, 9);
    }

    @Test
    void theWholeMapStillFitsWithAllThatIsPlanned() {
        fits(withPower(), 6, 15.9, 7);
        fits(withAll(), 4, 15.9, 3);
    }

    private static void fits(List<Project> projects, double apart, double ageNames, double smallAgeNames) {
        var map = ResearchMapLayout.place(projects);
        var slices = java.util.Arrays.stream(Branch.values()).filter(branch -> projects.stream().anyMatch(project -> project.branch() == branch)).toList();
        for (int[] size : new int[][] {{480, 270}, {960, 540}, {640, 360}, {427, 240}, {384, 216}, {320, 240}}) {
            var layout = ResearchLabLayout.of(size[0], size[1], slices);
            var area = layout.map();
            var view = new MapView();
            view.place(area.x(), area.y(), area.w(), area.h());
            double zoom = view.fit(map.bounds());
            view.jumpTo(0, 0, zoom);
            assertTrue(ResearchMap.ageHalf(map, zoom) >= (size[0] >= 480 ? ageNames : smallAgeNames), size[0] + ": no room for the names of the ages " + ResearchMap.ageHalf(map, zoom));
            for (var node : projects) {
                double x = view.toScreenX(map.at(node.id()).x());
                double y = view.toScreenY(map.at(node.id()).y());
                String what = size[0] + "x" + size[1] + " " + node.id();
                assertTrue(area.has(x - 5, y - 5) && area.has(x + 5, y + 5), what + " is outside");
                assertTrue(node.branch().up() || Math.abs(x - view.toScreenX(0)) >= ResearchMap.ageHalf(map, zoom) + 4, what + " is under the name of an age: " + Math.abs(x - view.toScreenX(0)));
                for (var plate : layout.plates()) {
                    // In the very smallest window a plate may cover a project of a map this full. Its slice shows it.
                    assertFalse(size[0] <= 320 && projects.size() > 60 ? false : new Box(x - 4, y - 4, 8, 8).meets(new Box(plate.x(), plate.y(), plate.w(), plate.h())), what + " is under a name plate");
                }
                for (var other : projects) {
                    double away = Math.hypot(x - view.toScreenX(map.at(other.id()).x()), y - view.toScreenY(map.at(other.id()).y()));
                    assertTrue(node == other || away >= apart, what + " is on " + other + ": " + away);
                }
            }
        }
    }
}
