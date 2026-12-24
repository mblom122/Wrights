package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.client.RingLayout.Box;
import com.wrights.client.RingLayout.Place;

import static org.junit.jupiter.api.Assertions.*;

class RingLayoutTest {
    /** Screen sizes in GUI pixels, from the smallest Minecraft allows. */
    private static final int[][] SIZES = {{320, 240}, {427, 240}, {480, 270}, {640, 360}};

    private interface Check {
        void run(RingLayout ring, int count, boolean free, String at);
    }

    private static void all(Check check) {
        for (int[] size : SIZES) {
            for (int count = 0; count <= 10; count++) {
                for (boolean free : new boolean[] {false, true}) {
                    if (count < 10 || !free) {
                        check.run(RingLayout.of(count, free, size[0], size[1]), count, free, count + (free ? " and a free place" : "") + " at " + size[0] + "x" + size[1]);
                    }
                }
            }
        }
    }

    @Test
    void everyWrightAndTheFreePlaceHaveAPlatform() {
        all((ring, count, free, at) -> {
            assertEquals(count, ring.wrights().size(), at);
            assertEquals(free, ring.free() != null, at);
        });
    }

    @Test
    void nothingOverlapsOrLeavesTheScreen() {
        all((ring, count, free, at) -> {
            List<Box> boxes = new ArrayList<>(List.of(ring.info(), ring.player(), ring.energy(), ring.research()));
            List<Place> places = new ArrayList<>(ring.wrights());
            if (free) {
                places.add(ring.free());
            }
            places.forEach(place -> boxes.add(place.box()));
            for (int i = 0; i < boxes.size(); i++) {
                Box a = boxes.get(i);
                assertTrue(a.x() >= 0 && a.y() >= 0 && a.right() <= ring.width() && a.bottom() <= ring.height(), a + " is off the screen with " + at);
                for (int j = i + 1; j < boxes.size(); j++) {
                    assertFalse(a.overlaps(boxes.get(j)), a + " and " + boxes.get(j) + " with " + at);
                }
            }
        });
    }

    @Test
    void anEvenNumberIsAMirrorImage() {
        all((ring, count, free, at) -> {
            if (count % 2 == 0) {
                for (Place place : ring.wrights()) {
                    assertTrue(ring.wrights().stream().anyMatch(other -> other.x() == ring.width() - place.x() && other.y() == place.y() && other.size() == place.size()),
                            place + " has no twin with " + at);
                }
            }
        });
    }

    @Test
    void theFrontPlaceIsTheOddWrightOrTheFreeOne() {
        all((ring, count, free, at) -> {
            long middle = ring.wrights().stream().filter(place -> place.x() == ring.width() / 2).count();
            assertEquals(count % 2, middle, at);
            if (free && count % 2 == 0) {
                assertEquals(ring.width() / 2, ring.free().x(), at);
            } else if (free) {
                assertTrue(ring.free().x() > ring.width() / 2, at);
                assertTrue(ring.wrights().stream().allMatch(place -> place.y() >= ring.free().y()), "The free place stands at the back with " + at);
            }
        });
    }

    @Test
    void nearerPlatformsAreLowerAndLarger() {
        all((ring, count, free, at) -> {
            for (Place a : ring.wrights()) {
                for (Place b : ring.wrights()) {
                    assertFalse(a.y() > b.y() && a.size() < b.size(), at);
                }
            }
        });
    }

    @Test
    void platformsCanBeHitAndRead() {
        all((ring, count, free, at) -> ring.wrights().forEach(place -> assertTrue(place.box().w() >= 30 && place.box().h() >= 20, place + " is too small with " + at)));
    }

    @Test
    void theSameNumberGivesTheSamePlaces() {
        // The state of a wright is no part of the question, so it cannot move one.
        assertEquals(RingLayout.of(7, true, 480, 270), RingLayout.of(7, true, 480, 270));
    }

    @Test
    void aClickFindsItsPlatform() {
        RingLayout ring = RingLayout.of(4, true, 480, 270);
        for (int i = 0; i < 4; i++) {
            assertEquals(i, ring.at(ring.wrights().get(i).x(), ring.wrights().get(i).y()));
        }
        assertEquals(RingLayout.FREE, ring.at(ring.free().x(), ring.free().y()));
        assertEquals(RingLayout.NONE, ring.at(ring.player().x() + 2, ring.player().y() + 2));
    }
}
