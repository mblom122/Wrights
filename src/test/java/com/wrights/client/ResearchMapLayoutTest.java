package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.client.ResearchMapLayout.Project;
import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

class ResearchMapLayoutTest {
    private static final List<ResearchNode> NODES = List.of(ResearchNode.values());

    private static List<Project> projects() {
        return new ArrayList<>(NODES.stream().map(Project::of).toList());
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
            boolean left = project.branch() == Branch.CONTROLLER || project.branch() == Branch.PORTS;
            boolean up = project.branch() == Branch.CONTROLLER || project.branch() == Branch.WRIGHTS;
            assertTrue(left ? spot.x() < 0 : spot.x() > 0, what + " is on the wrong side");
            assertTrue(up ? spot.y() < 0 : spot.y() > 0, what + " is too high or low");
            assertTrue(Math.hypot(spot.x(), spot.y()) >= 84, what + " is on the lab");
            assertTrue(map.bounds().has(spot.x(), spot.y()), what + " is off the map");
            for (Project other : projects) {
                if (!other.id().equals(project.id())) {
                    var there = map.at(other.id());
                    double apart = Math.hypot(spot.x() - there.x(), spot.y() - there.y());
                    assertTrue(apart >= 84, project.id() + " and " + other.id() + " are " + apart + " apart");
                }
            }
        }
    }

    @Test
    void everyProjectHasItsOwnPlaceInItsRingAndQuarter() {
        check(projects());
    }

    @Test
    void twelveMoreInOneQuarterFindRoomByThemselves() {
        for (Branch branch : Branch.values()) {
            for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
                var more = projects();
                for (int i = 0; i < 12; i++) {
                    more.add(new Project("extra_" + i, branch, age, i % 3 == 2 ? List.of("extra_" + (i - 1)) : List.of()));
                }
                check(more);
            }
        }
        // Spread over all the ages, as new modules would be.
        var more = projects();
        for (int i = 0; i < 12; i++) {
            more.add(new Project("extra_" + i, Branch.PORTS, 1 + i % 5, List.of()));
        }
        check(more);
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
            assertEquals(0.62, ring.ry() / ring.rx(), 0.01);
            if (age > Ages.FIRST) {
                assertTrue(ring.rx() > map.ring(age - 1).rx() + 40);
            }
        }
        // An age nobody has made projects for still gets its ring.
        assertTrue(ResearchMapLayout.place(List.of()).ring(5).rx() > 0);
    }

    @Test
    void aProjectSitsNearWhatItNeeds() {
        var map = ResearchMapLayout.build(NODES);
        for (var node : NODES) {
            for (var need : node.needs()) {
                double apart = Math.hypot(map.at(node).x() - map.at(need).x(), map.at(node).y() - map.at(need).y());
                assertTrue(apart < 260, node + " is " + apart + " from " + need);
            }
        }
    }
}
