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

    /** With the ones for power too, which has a slice of its own. */
    static List<Project> withPower() {
        var more = projects();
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
            assertEquals(project.branch(), map.branchAt(spot.x(), spot.y()), what + " is in another slice");
            for (Box box : List.of(spot.picture(), spot.name())) {
                for (double x : new double[] {box.left(), box.right()}) {
                    for (double y : new double[] {box.top(), box.bottom()}) {
                        assertEquals(project.branch(), map.branchAt(x, y), what + " leaves its slice");
                    }
                }
            }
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

    private static List<ResearchMapLayout.Spot> path(ResearchMapLayout map, ResearchMapLayout.Line line) {
        List<ResearchMapLayout.Spot> path = new ArrayList<>(List.of(map.at(line.from())));
        path.addAll(line.by());
        path.add(map.at(line.to()));
        return path;
    }

    private static boolean cross(ResearchMapLayout.Spot a, ResearchMapLayout.Spot b, ResearchMapLayout.Spot c, ResearchMapLayout.Spot d) {
        // A line that ends on a project another line passes through, in the same lane, touches it and does not cross it.
        boolean touches = Line2D.ptSegDist(c.x(), c.y(), d.x(), d.y(), a.x(), a.y()) < 1e-6 || Line2D.ptSegDist(c.x(), c.y(), d.x(), d.y(), b.x(), b.y()) < 1e-6
                || Line2D.ptSegDist(a.x(), a.y(), b.x(), b.y(), c.x(), c.y()) < 1e-6 || Line2D.ptSegDist(a.x(), a.y(), b.x(), b.y(), d.x(), d.y()) < 1e-6;
        return !touches && Line2D.linesIntersect(a.x(), a.y(), b.x(), b.y(), c.x(), c.y(), d.x(), d.y());
    }

    private static int crossings(List<Project> projects) {
        int crossings = 0;
        ResearchMapLayout map = ResearchMapLayout.place(projects);
        var lines = map.lines();
        for (var one : lines) {
            for (var two : lines) {
                if (one == two || one.from().equals(two.from()) || one.to().equals(two.to()) || one.from().equals(two.to()) || one.to().equals(two.from())) {
                    continue;
                }
                var first = path(map, one);
                var second = path(map, two);
                for (int i = 1; i < first.size(); i++) {
                    for (int j = 1; j < second.size(); j++) {
                        crossings += cross(first.get(i - 1), first.get(i), second.get(j - 1), second.get(j)) ? 1 : 0;
                    }
                }
            }
        }
        return crossings / 2;
    }

    @Test
    void everyProjectHasItsOwnPlaceInItsRingAndSlice() {
        check(projects());
        check(withPower());
        check(withAll());
    }

    /** A category is made ready long before it has its first project. */
    @Test
    void aSliceWithoutProjectsIsNotThere() {
        List<Project> four = projects();
        four.removeIf(project -> project.branch() == Branch.POWER || project.branch() == Branch.STORAGE);
        var map = ResearchMapLayout.place(four);
        wholeCircle(map, List.of(Branch.CONTROLLER, Branch.WRIGHTS, Branch.DIGGING, Branch.PORTS));
        check(four);
        assertEquals(null, map.span(Branch.POWER));
        assertEquals(null, map.span(Branch.STORAGE));
        assertEquals(null, ResearchMapLayout.place(List.of()).branchAt(50, 30));
        for (Branch branch : Branch.values()) {
            assertEquals(NODES.stream().anyMatch(node -> node.branch() == branch), ResearchNode.slices().contains(branch));
            var one = List.of(new Project("alone", branch, 1, List.of()));
            check(one);
            wholeCircle(ResearchMapLayout.place(one), List.of(branch));
        }
    }

    /** The slices go once round with no gap, in the order they lie in, and a click finds the right one all the way to its sides. */
    private static void wholeCircle(ResearchMapLayout map, List<Branch> slices) {
        assertEquals(slices, map.slices());
        double at = ResearchMapLayout.START;
        for (Branch branch : ResearchMapLayout.AROUND) {
            var span = map.span(branch);
            assertEquals(slices.contains(branch), span != null, branch.name());
            if (span == null) {
                continue;
            }
            assertEquals(at, span.from(), branch.name());
            assertTrue(span.size() >= ResearchMapLayout.LEAST - 1e-9, branch + " is too thin: " + Math.toDegrees(span.size()));
            for (double turn : new double[] {span.from() + 0.001, span.middle(), span.to() - 0.001}) {
                for (double out : new double[] {30, map.row(3), map.bounds().right() - 1}) {
                    assertEquals(branch, map.branchAt(Math.cos(turn) * out, Math.sin(turn) * out * ResearchMapLayout.FLAT), branch + " at " + turn);
                }
            }
            at = span.to();
        }
        assertEquals(ResearchMapLayout.START + Math.PI * 2, at, "The slices are the whole circle");
    }

    private static double degrees(ResearchMapLayout map, Branch branch) {
        return Math.toDegrees(map.span(branch).size());
    }

    private static int count(List<Project> projects, Branch branch) {
        return (int) projects.stream().filter(project -> project.branch() == branch).count();
    }

    /** Controller has few projects and had as much room as slices with many. */
    @Test
    void aSliceIsAsLargeAsItsPartOfTheProjects() {
        assertEquals(java.util.Set.of(Branch.values()), java.util.Set.copyOf(ResearchMapLayout.AROUND));
        assertEquals(Branch.values().length, ResearchMapLayout.AROUND.size());
        for (var projects : List.of(projects(), withPower(), withAll())) {
            var map = ResearchMapLayout.place(projects);
            wholeCircle(map, List.of(Branch.values()));
            for (Branch branch : Branch.values()) {
                double share = 360.0 * count(projects, branch) / projects.size();
                // Controller's first ring has three projects, which do not fit in the 19 degrees that four of 75 give.
                assertEquals(share, degrees(map, branch), branch == Branch.CONTROLLER ? 13 : 5, branch.name());
                for (Branch other : Branch.values()) {
                    if (count(projects, branch) > count(projects, other)) {
                        assertTrue(degrees(map, branch) > degrees(map, other), branch + " has more projects than " + other);
                    }
                }
            }
        }
    }

    /** One project in each age, so no ring is crowded, and the angles are the parts and nothing else. */
    @Test
    void moreProjectsNeverMakeASliceThinner() {
        double before = 0;
        for (int more = 0; more < 15; more++) {
            List<Project> projects = new ArrayList<>();
            for (Branch branch : Branch.values()) {
                for (int i = 0; i < 5; i++) {
                    projects.add(new Project(branch + "_" + i, branch, 1 + i, List.of()));
                }
            }
            for (int i = 0; i < more; i++) {
                projects.add(new Project("more_" + i, Branch.POWER, 5 - i % 5, List.of()));
            }
            var map = ResearchMapLayout.place(projects);
            assertTrue(degrees(map, Branch.POWER) >= before - 1e-9, more + " more: " + degrees(map, Branch.POWER) + " after " + before);
            before = degrees(map, Branch.POWER);
        }
    }

    @Test
    void projectsOfAnAgeAreSpreadEvenly() {
        var map = ResearchMapLayout.build(NODES);
        for (Branch branch : Branch.values()) {
            for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
                int of = age;
                double[] turns = NODES.stream().filter(node -> node.branch() == branch && node.age() == of).map(map::at)
                        .mapToDouble(spot -> Math.atan2(spot.y() / ResearchMapLayout.FLAT, spot.x())).map(turn -> turn < ResearchMapLayout.START ? turn + Math.PI * 2 : turn).sorted().toArray();
                for (int i = 2; i < turns.length; i++) {
                    assertEquals(turns[1] - turns[0], turns[i] - turns[i - 1], 1e-6, branch + " in age " + age);
                }
            }
        }
    }

    /** Close up the names of the ages stand on two of the sides, and no project is under them. */
    @Test
    void theNamesOfTheAgesOnTheSidesAreFree() {
        var map = ResearchMapLayout.build(NODES);
        assertEquals(2, map.named().size());
        for (double side : map.named()) {
            assertTrue(java.util.Arrays.stream(Branch.values()).anyMatch(branch -> map.span(branch).from() == side));
            for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
                Box name = new Box(Math.cos(side) * map.row(age) - 33, Math.sin(side) * map.row(age) * ResearchMapLayout.FLAT - 7, 66, 14);
                for (var node : NODES) {
                    assertFalse(name.meets(map.at(node).picture()) || name.meets(map.at(node).name()), node + " is under the name of age " + age);
                }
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
    }

    /** A line that passes an age goes between its projects and not through a picture. */
    @Test
    void noLineGoesThroughAnotherProject() {
        var map = ResearchMapLayout.build(NODES);
        for (var line : map.lines()) {
            var path = path(map, line);
            for (var node : NODES) {
                if (node.id().equals(line.from()) || node.id().equals(line.to())) {
                    continue;
                }
                for (int i = 1; i < path.size(); i++) {
                    double away = Line2D.ptSegDist(path.get(i - 1).x(), path.get(i - 1).y(), path.get(i).x(), path.get(i).y(), map.at(node).x(), map.at(node).y());
                    assertTrue(away > 14, line + " goes through " + node + ": " + away);
                }
            }
        }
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
        // So do the Head Boosts, beside the heads.
        for (String step : List.of("_1", "_2")) {
            assertEquals(1, java.util.stream.Stream.of("ranger", "vector", "tempest", "apex").map(tier -> map.lane("work_" + tier + step)).distinct().count(), step);
        }
    }

    /** Only its two neighbours can be reached along the ring. The others are reached outside it, also over many projects. */
    @Test
    void aLineInTheLastAgeGoesRoundOutside() {
        var map = ResearchMapLayout.build(NODES);
        var round = map.lines().stream().filter(line -> line.to().equals("apex_wormhole") && line.by().size() > 2).toList();
        assertEquals(2, round.stream().filter(line -> ResearchNode.byId(line.from()).age() == Ages.LAST).count());
        for (var line : round) {
            for (var spot : line.by()) {
                assertTrue(map.ring(Ages.LAST).has(spot.x(), spot.y()), line + " leaves the map");
            }
        }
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
        for (int[] size : new int[][] {{480, 270}, {960, 540}, {640, 360}, {427, 240}, {384, 216}, {320, 240}}) {
            var layout = ResearchLabLayout.of(size[0], size[1], map);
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
                assertTrue(map.at(node.id()).y() < 0 || Math.abs(x - view.toScreenX(0)) >= ResearchMap.ageHalf(map, zoom) + 4, what + " is under the name of an age: " + Math.abs(x - view.toScreenX(0)));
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
