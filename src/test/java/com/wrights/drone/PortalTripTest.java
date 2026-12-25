package com.wrights.drone;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.drone.PortalTrip.Stage;
import com.wrights.drone.PortalTrip.Step;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import static org.junit.jupiter.api.Assertions.*;

class PortalTripTest {
    private static final BlockPos PORT = new BlockPos(3, 70, -5);
    private static final Vec3 FAR = new Vec3(20, 80, 4);

    /** Does what the wright does, to the end, and tells the stages it saw. */
    private static List<Stage> go(PortalTrip trip, int[] ticks) {
        List<Stage> seen = new ArrayList<>();
        int hidden = PortalTrip.MOVE;
        for (int i = 0; i < 1000; i++) {
            if (seen.isEmpty() || seen.getLast() != trip.stage()) {
                seen.add(trip.stage());
            }
            Step step = trip.tick();
            ticks[0]++;
            if (step == Step.MOVE) {
                trip.moved();
                hidden = 0;
            } else if (step == Step.EMERGE) {
                assertTrue(hidden >= PortalTrip.MOVE - 1, "It is seen at once after it was moved");
                trip.emerge();
            } else if (step == Step.DONE) {
                return seen;
            }
            hidden++;
        }
        return fail("It never ends: " + seen);
    }

    @Test
    void outTakesAsLongAsItDid() {
        for (int usual : new int[] {40, 60, 150}) {
            var trip = new PortalTrip();
            trip.leave(PORT, FAR, 0, true);
            trip.takes(usual);
            int[] ticks = {0};
            assertEquals(List.of(Stage.WAIT, Stage.RISE, Stage.AWAY, Stage.ARRIVE), go(trip, ticks));
            assertEquals(usual + PortalTrip.ARRIVE, ticks[0], 1);
            assertFalse(trip.on());
        }
    }

    @Test
    void homeTakesAsLongAsTheFlight() {
        var trip = new PortalTrip();
        trip.goHome(PORT, FAR, 90);
        int[] ticks = {0};
        assertEquals(List.of(Stage.ENTER, Stage.AWAY, Stage.DOWN), go(trip, ticks));
        assertEquals(90, ticks[0], 1);
    }

    @Test
    void aBlockedPortIsLeftWithoutAPortal() {
        var trip = new PortalTrip();
        trip.leave(PORT, FAR, 0, false);
            trip.takes(40);
        assertEquals(List.of(Stage.AWAY, Stage.ARRIVE), go(trip, new int[1]));
    }

    @Test
    void calledBackBeforeItLeftItIsHomeSoon() {
        for (int after : new int[] {0, 1, 5, 11, 13}) {
            var trip = new PortalTrip();
            trip.leave(PORT, FAR, 0, true);
            trip.takes(60);
            for (int i = 0; i < after; i++) {
                trip.tick();
            }
            trip.goHome(PORT, FAR, 60);
            int[] ticks = {0};
            assertEquals(Stage.DOWN, go(trip, ticks).getLast());
            assertTrue(ticks[0] <= PortalTrip.DOWN + PortalTrip.AWAY, "after " + after + ": " + ticks[0]);
        }
    }

    @Test
    void newWorkOnTheWayHomeTakesItBackOut() {
        for (int after = 0; after < 40; after++) {
            var trip = new PortalTrip();
            trip.goHome(PORT, FAR, 30);
            for (int i = 0; i < after && trip.on(); i++) {
                switch (trip.tick()) {
                    case MOVE -> trip.moved();
                    case EMERGE -> trip.emerge();
                    default -> {
                    }
                }
            }
            trip.again();
            assertFalse(trip.home());
            if (trip.on()) {
                assertEquals(Stage.ARRIVE, go(trip, new int[1]).getLast(), "after " + after);
            }
        }
    }

    @Test
    void aSavedTripGoesOn() {
        for (int after = 0; after < 60; after++) {
            var trip = new PortalTrip();
            trip.leave(PORT, FAR, 0, true);
            trip.takes(60);
            for (int i = 0; i < after; i++) {
                switch (trip.tick()) {
                    case MOVE -> trip.moved();
                    case EMERGE -> trip.emerge();
                    default -> {
                    }
                }
            }
            var saved = trip.save();
            var loaded = new PortalTrip();
            if (saved == null) {
                assertFalse(trip.on());
                continue;
            }
            loaded.load(saved);
            assertEquals(trip.stage(), loaded.stage());
            assertEquals(FAR, loaded.far());
            int[] first = {0};
            int[] second = {0};
            assertEquals(go(trip, first), go(loaded, second));
            assertEquals(first[0], second[0]);
        }
    }

    @Test
    void manyLeaveOneAfterAnother() {
        var port = GlobalPos.of(Level.OVERWORLD, PORT);
        assertEquals(0, PortalTrip.turn(port, 1000));
        assertEquals(1, PortalTrip.turn(port, 1000));
        assertEquals(2, PortalTrip.turn(port, 1000));
        for (int i = 0; i < 20; i++) {
            assertTrue(PortalTrip.turn(port, 1000) <= 3);
        }
        // Another world, whose clock is behind.
        assertEquals(0, PortalTrip.turn(port, 5));
        assertEquals(0, PortalTrip.turn(port, 9000));
    }
}
