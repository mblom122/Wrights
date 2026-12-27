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
    void betweenTwoPlacesOfWorkItGoesInWhereItIsAndComesOutAtTheOther() {
        var trip = new PortalTrip();
        trip.hop(new BlockPos(500, 70, 0), FAR, 90);
        assertTrue(trip.leaving());
        int[] ticks = {0};
        assertEquals(List.of(Stage.ENTER, Stage.AWAY, Stage.ARRIVE), go(trip, ticks));
        assertEquals(90 + PortalTrip.ARRIVE, ticks[0], 1);
        assertFalse(trip.on());
        // Called home on its way: it goes the whole way back to its port, also after a save.
        for (int gone : new int[] {0, 3, PortalTrip.ENTER + 5}) {
            var called = new PortalTrip();
            called.hop(new BlockPos(500, 70, 0), FAR, 90);
            for (int i = 0; i < gone; i++) {
                called.tick();
            }
            var loaded = new PortalTrip();
            loaded.load(called.save());
            loaded.goHome(PORT, FAR, 0);
            List<Stage> home = go(loaded, new int[1]);
            assertEquals(List.of(Stage.AWAY, Stage.DOWN), home.subList(home.size() - 2, home.size()), "After " + gone);
        }
    }

    /** The old way took ten ticks at the port and the flight after that. Nobody may wait longer than that for its first block. */
    @Test
    void theShortestWayIsNoSlowerThanTheOldOne() {
        for (int turn = 0; turn <= 2; turn++) {
            var trip = new PortalTrip();
            trip.leave(PORT, FAR, turn, true);
            trip.takes(10);
            int ticks = 0;
            while (trip.leaving()) {
                switch (trip.tick()) {
                    case MOVE -> trip.moved();
                    case EMERGE -> trip.emerge();
                    default -> {
                    }
                }
                ticks++;
            }
            assertEquals(10 + turn, ticks);
        }
        assertEquals(0, PortalTrip.flight(-1.0D, 1));
        assertEquals(16, PortalTrip.flight(8.0D, 1));
        assertEquals(200, PortalTrip.flight(100_000.0D, 1));
    }

    @Test
    void itComesOutWhereItsWorkIsNow() {
        Vec3 next = FAR.add(3, 0, 0);
        var trip = new PortalTrip();
        trip.leave(PORT, FAR, 0, true);
        trip.aim(next);
        assertEquals(next, trip.far());
        while (trip.leaving()) {
            switch (trip.tick()) {
                case MOVE -> {
                    trip.moved();
                    // It is there by now.
                    trip.aim(FAR);
                }
                case EMERGE -> trip.emerge();
                default -> {
                }
            }
        }
        assertEquals(next, trip.far());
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
    void anApexIsThereAlmostAtOnceHoweverFarItIs() {
        for (double way : new double[] {33, 500}) {
            var trip = new PortalTrip();
            trip.slip(PORT, FAR.add(way, 0, 0));
            assertTrue(trip.leaving() && trip.slips() && trip.canStay());
            int until = 0;
            while (trip.leaving()) {
                switch (trip.tick()) {
                    case MOVE -> trip.moved();
                    case EMERGE -> trip.emerge();
                    default -> {
                    }
                }
                until++;
            }
            assertTrue(until <= PortalTrip.SLIP_IN + 3, "It can work after " + until);
            assertEquals(Stage.SLIP_OUT, trip.stage());
        }
        // The players' computers get at least one tick in which it is out of sight and has been moved.
        var trip = new PortalTrip();
        trip.slip(PORT, FAR);
        boolean moved = false;
        for (Step step = trip.tick(); step != Step.EMERGE; step = trip.tick()) {
            if (step == Step.MOVE) {
                assertTrue(trip.stage().hidden());
                moved = true;
                trip.moved();
            }
        }
        assertTrue(moved);
    }

    @Test
    void landThatSleepsIsPassedWithoutAPortal() {
        var trip = new PortalTrip();
        trip.skip(PORT, FAR, 70);
        trip.aim(FAR.add(5, 0, 0));
        assertEquals(FAR, trip.far(), "It goes on flying from there, and not from its work");
        int ticks = 0;
        while (trip.on()) {
            assertTrue(trip.stage().hidden());
            switch (trip.tick()) {
                case MOVE -> trip.moved();
                case EMERGE -> trip.emerge();
                default -> {
                }
            }
            ticks++;
        }
        assertEquals(70, ticks, 1);
        assertFalse(trip.slips());
    }

    @Test
    void aWormholeAndASkipAreSavedAndCanBeCalledHome() {
        for (boolean slip : new boolean[] {true, false}) {
            for (int after = 0; after < 14; after++) {
                var trip = new PortalTrip();
                if (slip) {
                    trip.slip(PORT, FAR);
                } else {
                    trip.skip(PORT, FAR, 10);
                }
                for (int i = 0; i < after; i++) {
                    switch (trip.tick()) {
                        case MOVE -> trip.moved();
                        case EMERGE -> trip.emerge();
                        default -> {
                        }
                    }
                }
                var saved = trip.save();
                if (saved == null) {
                    assertFalse(trip.on());
                    continue;
                }
                var loaded = new PortalTrip();
                loaded.load(saved);
                assertEquals(trip.stage(), loaded.stage());
                assertEquals(trip.slips(), loaded.slips());
                assertTrue(loaded.canStay());
                var called = new PortalTrip();
                called.load(saved);
                called.goHome(PORT.offset(100, 0, 0), FAR, 0);
                assertFalse(called.slips() || called.canStay());
                assertEquals(Stage.DOWN, go(called, new int[1]).getLast(), "After " + after);
                for (int i = 0; i < 100 && loaded.on(); i++) {
                    Step step = trip.tick();
                    assertEquals(step, loaded.tick());
                    if (step == Step.MOVE) {
                        trip.moved();
                        loaded.moved();
                    } else if (step == Step.EMERGE) {
                        trip.emerge();
                        loaded.emerge();
                    }
                }
                assertFalse(loaded.on() || trip.on());
            }
        }
    }

    /** One that was saved by an older version, on its way through the portals of a port. */
    @Test
    void anOlderTripIsOneOfAPort() {
        var trip = new PortalTrip();
        trip.leave(PORT, FAR, 0, true);
        var saved = trip.save();
        assertFalse(saved.contains("Kind"));
        var loaded = new PortalTrip();
        loaded.load(saved);
        assertFalse(loaded.canStay() || loaded.slips());
        assertEquals(Stage.ARRIVE, go(loaded, new int[1]).getLast());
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
