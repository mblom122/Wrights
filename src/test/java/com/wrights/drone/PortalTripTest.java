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
                assertTrue(hidden >= PortalTrip.MOVE, "It is seen at once after it was moved");
                trip.emerge();
            } else if (step == Step.DONE) {
                return seen;
            }
            hidden++;
        }
        return fail("It never ends: " + seen);
    }

    /** Ticks until it can work. */
    private static int until(PortalTrip trip) {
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
        return ticks;
    }

    @Test
    void outTakesTheSameHoweverFarItIs() {
        for (double way : new double[] {0, 60, 5000}) {
            var trip = new PortalTrip();
            trip.leave(PORT, FAR.add(way, 0, 0), 0, true);
            int[] ticks = {0};
            assertEquals(List.of(Stage.WAIT, Stage.RISE, Stage.AWAY, Stage.ARRIVE), go(trip, ticks));
            assertEquals(PortalTrip.WAIT + PortalTrip.RISE + PortalTrip.AWAY + PortalTrip.ARRIVE, ticks[0]);
            assertFalse(trip.on());
        }
    }

    /** From the port a player wears it goes out behind that player, and comes home the same way. */
    @Test
    void theSameFromAPortThatIsWorn() {
        var trip = new PortalTrip();
        trip.leavePack(PORT, FAR, 1);
        assertTrue(trip.atPack() && trip.leaving() && trip.canStay());
        int[] ticks = {0};
        assertEquals(List.of(Stage.WAIT, Stage.PACK_OUT, Stage.AWAY, Stage.ARRIVE), go(trip, ticks));
        assertEquals(PortalTrip.WAIT + 1 + PortalTrip.PACK_OUT + PortalTrip.AWAY + PortalTrip.ARRIVE, ticks[0]);
        assertFalse(trip.atPack());
        trip.goHome(null, FAR);
        assertFalse(trip.atPack());
        ticks[0] = 0;
        assertEquals(List.of(Stage.ENTER, Stage.AWAY, Stage.PACK_IN), go(trip, ticks));
        assertEquals(PortalTrip.ENTER + PortalTrip.AWAY + PortalTrip.PACK_IN, ticks[0]);
        trip.land(PORT, true, 2);
        assertEquals(List.of(Stage.AWAY, Stage.PACK_IN), go(trip, new int[1]));
        // Without a port that is worn it is no trip to one.
        trip.leave(PORT, FAR, 0, true);
        assertFalse(trip.atPack() || trip.canStay());
        trip.goHome(PORT, FAR);
        assertEquals(Stage.DOWN, go(trip, new int[1]).getLast());
    }

    /** In every tick of the way out and home: saved, called home, to the other kind of port too, and sent out again. */
    @Test
    void aWornPortInEveryTick() {
        for (boolean home : new boolean[] {false, true}) {
            for (int after = 0; after < 30; after++) {
                var trip = new PortalTrip();
                if (home) {
                    trip.goHome(null, FAR);
                } else {
                    trip.leavePack(PORT, FAR, 0);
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
                for (int what = 0; what < 4; what++) {
                    var loaded = new PortalTrip();
                    loaded.load(saved);
                    assertEquals(trip.stage(), loaded.stage());
                    assertEquals(trip.atPack(), loaded.atPack());
                    String when = "home " + home + " after " + after + ", " + what;
                    int[] ticks = {0};
                    switch (what) {
                        case 0 -> assertEquals(home ? Stage.PACK_IN : Stage.ARRIVE, go(loaded, ticks).getLast(), when);
                        case 1 -> {
                            loaded.goHome(null, FAR);
                            assertEquals(Stage.PACK_IN, go(loaded, ticks).getLast(), when);
                        }
                        case 2 -> {
                            loaded.goHome(PORT, FAR);
                            assertEquals(Stage.DOWN, go(loaded, ticks).getLast(), when);
                        }
                        default -> {
                            loaded.again();
                            assertFalse(loaded.home(), when);
                            if (loaded.on()) {
                                assertEquals(Stage.ARRIVE, go(loaded, ticks).getLast(), when);
                            }
                        }
                    }
                    assertTrue(ticks[0] <= 32, when + ": " + ticks[0]);
                    assertFalse(loaded.on() || loaded.atPack());
                }
            }
        }
    }

    /** It is drawn by these numbers: inside at one end, clear of the ring before the portal takes it, and never back and forth. */
    @Test
    void theRingAndThePortalBehindAPlayerFollowOnEachOther() {
        for (Stage stage : new Stage[] {Stage.PACK_OUT, Stage.PACK_IN}) {
            assertEquals(stage.in() ? 1.0F : 0.0F, stage.inside(0));
            assertEquals(stage.in() ? 0.0F : 1.0F, stage.inside(stage.ticks()));
            for (int tick = 1; tick <= stage.ticks(); tick++) {
                assertTrue(stage.in() ? stage.inside(tick) <= stage.inside(tick - 1) : stage.inside(tick) >= stage.inside(tick - 1));
            }
            int rests = stage.in() ? stage.before() + 1 : stage.through() - 1;
            assertEquals(0.0F, stage.inside(rests), 1.0E-6F);
            assertTrue(stage.pack() && stage.portal() && !stage.hidden() && !stage.atPort() && !stage.slips() && !stage.there());
        }
        for (Stage stage : Stage.values()) {
            assertTrue(stage.pack() || stage.before() == 0 && stage.ring() == 0 && stage.through() == stage.ticks() && stage.inside(3) == 0.0F);
        }
    }

    /** From one port to another, placed or worn: the same short time however far it is, and it can fly on when it is out of the portal. */
    @Test
    void fromOnePortToAnother() {
        for (boolean from : new boolean[] {false, true}) {
            for (boolean to : new boolean[] {false, true}) {
                for (double way : new double[] {40, 5000}) {
                    var trip = new PortalTrip();
                    trip.cross(PORT, FAR.add(way, 0, 0), from, to);
                    assertTrue(trip.leaving() && trip.crosses() && !trip.slips());
                    assertEquals(from, trip.atPack());
                    assertEquals(to, trip.toPack());
                    Vec3 far = trip.far();
                    trip.aim(FAR);
                    assertEquals(far, trip.far(), "It comes out of the port, and not at its work");
                    assertEquals(List.of(from ? Stage.PACK_ENTER : Stage.ENTER, Stage.AWAY, to ? Stage.PACK_ARRIVE : Stage.ARRIVE), go(trip, new int[1]));
                    trip.cross(PORT, FAR, from, to);
                    int ticks = until(trip);
                    assertTrue(ticks <= PortalTrip.CROSSES && ticks >= PortalTrip.CROSSES - 3, "It took " + ticks);
                    assertFalse(trip.on() || trip.atPack() || trip.toPack());
                }
            }
        }
    }

    /** In each tick between two ports: saved, called home to either kind of port, and out again where it went in. */
    @Test
    void betweenTwoPortsInEveryTick() {
        for (int ports = 0; ports < 4; ports++) {
            boolean from = ports % 2 == 1;
            boolean to = ports > 1;
            for (int after = 0; after < PortalTrip.CROSSES; after++) {
                var trip = new PortalTrip();
                trip.cross(PORT, FAR, from, to);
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
                String when = "ports " + ports + " after " + after;
                for (int what = 0; what < 3; what++) {
                    var loaded = new PortalTrip();
                    loaded.load(saved);
                    assertEquals(trip.stage(), loaded.stage());
                    assertEquals(trip.atPack(), loaded.atPack());
                    assertEquals(trip.toPack(), loaded.toPack());
                    assertTrue(loaded.crosses() && loaded.leaving());
                    if (what > 0) {
                        loaded.goHome(what == 1 ? null : PORT, FAR);
                        assertTrue(loaded.home());
                        assertNotEquals(loaded.stage(), Stage.WAIT);
                    }
                    Stage end = what == 1 ? Stage.PACK_IN : what == 2 ? Stage.DOWN : to ? Stage.PACK_ARRIVE : Stage.ARRIVE;
                    assertEquals(end, go(loaded, new int[1]).getLast(), when);
                    assertFalse(loaded.on() || loaded.atPack());
                }
            }
            // The other port is gone when it is to come out there.
            var trip = new PortalTrip();
            trip.cross(PORT, FAR, from, to);
            while (trip.tick() != Step.MOVE) {
                assertTrue(trip.on());
            }
            trip.back();
            assertEquals(from, trip.atPack());
            assertEquals(from ? Stage.PACK_ARRIVE : Stage.ARRIVE, go(trip, new int[1]).getLast());
        }
    }

    /** Out from its own port through another, and home by that one, in every tick: saved, called home and turned. It is always moved to where it comes out. */
    @Test
    void outAndHomeByAnotherPort() {
        for (int ports = 0; ports < 4; ports++) {
            boolean own = ports % 2 == 1;
            boolean other = ports > 1;
            BlockPos home = own ? null : PORT;
            var trip = new PortalTrip();
            trip.leaveFor(PORT, FAR, own, other, 1);
            assertTrue(trip.leaving() && trip.crosses() && trip.at(home));
            assertEquals(!own, trip.inside());
            assertEquals(List.of(Stage.WAIT, own ? Stage.PACK_OUT : Stage.RISE, Stage.AWAY, other ? Stage.PACK_ARRIVE : Stage.ARRIVE), go(trip, new int[1]));
            trip.homeBy(home, FAR, other);
            assertTrue(trip.home() && trip.crosses() && !trip.inside());
            assertEquals(other, trip.atPack());
            assertEquals(List.of(other ? Stage.PACK_ENTER : Stage.ENTER, Stage.AWAY, own ? Stage.PACK_IN : Stage.DOWN), go(trip, new int[1]));
            for (boolean back : new boolean[] {false, true}) {
                for (int after = 0; after < 32; after++) {
                    var one = new PortalTrip();
                    if (back) {
                        one.homeBy(home, FAR, other);
                    } else {
                        one.leaveFor(PORT, FAR, own, other, 0);
                    }
                    for (int i = 0; i < after; i++) {
                        switch (one.tick()) {
                            case MOVE -> one.moved();
                            case EMERGE -> one.emerge();
                            default -> {
                            }
                        }
                    }
                    var saved = one.save();
                    if (saved == null) {
                        continue;
                    }
                    String when = "ports " + ports + (back ? " home" : " out") + " after " + after;
                    var loaded = new PortalTrip();
                    loaded.load(saved);
                    assertEquals(one.stage(), loaded.stage(), when);
                    assertEquals(one.atPack(), loaded.atPack(), when);
                    assertEquals(one.home(), loaded.home(), when);
                    assertTrue(loaded.crosses(), when);
                    var called = new PortalTrip();
                    called.load(saved);
                    assertEquals(back ? own ? Stage.PACK_IN : Stage.DOWN : other ? Stage.PACK_ARRIVE : Stage.ARRIVE, go(loaded, new int[1]).getLast(), when);
                    for (BlockPos to : new BlockPos[] {home, PORT.offset(60, 0, 0)}) {
                        var turned = new PortalTrip();
                        turned.load(saved);
                        boolean there = turned.at(to);
                        turned.goHome(to, FAR);
                        assertTrue(turned.home(), when);
                        boolean moved = false;
                        while (turned.on()) {
                            switch (turned.tick()) {
                                case MOVE -> {
                                    moved = true;
                                    turned.moved();
                                }
                                case EMERGE -> {
                                    assertTrue(moved || there, when + " it lands in a port where it is not");
                                    turned.emerge();
                                    assertEquals(to == null ? Stage.PACK_IN : Stage.DOWN, turned.stage(), when);
                                }
                                default -> {
                                }
                            }
                        }
                        assertTrue(moved || there, when);
                    }
                }
            }
        }
    }

    /** An older version opened a portal where a wright worked, to get to its next place. One saved in it goes on without, and comes there. */
    @Test
    void anOlderHopGoesOnWithoutAPortal() {
        for (String stage : new String[] {"ENTER", "AWAY"}) {
            var old = new PortalTrip();
            old.leave(PORT, FAR, 0, true);
            var saved = old.save();
            saved.putString("Stage", stage);
            saved.putInt("Left", 5);
            saved.putInt("Away", 60);
            saved.putBoolean("Hops", true);
            var trip = new PortalTrip();
            trip.load(saved);
            assertTrue(trip.leaving() && trip.canStay() && trip.stage() == Stage.AWAY);
            int[] ticks = {0};
            go(trip, ticks);
            assertTrue(ticks[0] <= 70 && !trip.on());
            assertEquals(FAR, trip.far());
        }
        // It was at the other end already.
        var old = new PortalTrip();
        old.leave(PORT, FAR, 0, true);
        var saved = old.save();
        saved.putString("Stage", "ARRIVE");
        saved.putBoolean("AtPort", false);
        var trip = new PortalTrip();
        trip.load(saved);
        assertEquals(List.of(Stage.ARRIVE), go(trip, new int[1]).stream().filter(Stage::portal).toList());
    }

    /** By way of two ports only when that saves clearly, for each tier. */
    @Test
    void onlyAClearlyQuickerWayGoesByPorts() {
        for (int tier = 1; tier <= 5; tier++) {
            assertFalse(PortHops.saves(10, 0, 0, tier), "Tier " + tier);
            assertTrue(PortHops.saves(300, 5, 5, tier), "Tier " + tier);
            assertFalse(PortHops.saves(300, 150, 150, tier), "Tier " + tier);
            for (int way = 10; way < 400; way += 7) {
                if (PortHops.saves(way, 6, 6, tier)) {
                    assertTrue(PortalTrip.flown(6, tier) * 2 + PortalTrip.CROSSES + PortHops.SAVES <= PortalTrip.flown(way, tier));
                }
            }
        }
        assertTrue(PortHops.saves(40, 5, 5, 1));
    }

    /** Without a portal it takes ten ticks at the port, and then the flight. */
    @Test
    void theShortestWayIsQuickerThanAFlight() {
        for (int turn = 0; turn <= 2; turn++) {
            var trip = new PortalTrip();
            trip.leave(PORT, FAR, turn, true);
            assertEquals(9 + turn, until(trip));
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
    void homeTakesTheSameHoweverFarItIs() {
        for (double way : new double[] {0, 60, 5000}) {
            var trip = new PortalTrip();
            trip.goHome(PORT, FAR.add(way, 0, 0));
            int[] ticks = {0};
            assertEquals(List.of(Stage.ENTER, Stage.AWAY, Stage.DOWN), go(trip, ticks));
            assertEquals(PortalTrip.ENTER + PortalTrip.AWAY + PortalTrip.DOWN, ticks[0]);
        }
    }

    @Test
    void aBlockedPortIsLeftWithoutAPortal() {
        var trip = new PortalTrip();
        trip.leave(PORT, FAR, 0, false);
        assertEquals(List.of(Stage.AWAY, Stage.ARRIVE), go(trip, new int[1]));
    }

    @Test
    void calledBackBeforeItLeftItIsHomeSoon() {
        for (int after : new int[] {0, 1, 5, 11, 13}) {
            var trip = new PortalTrip();
            trip.leave(PORT, FAR, 0, true);
            for (int i = 0; i < after; i++) {
                trip.tick();
            }
            trip.goHome(PORT, FAR);
            int[] ticks = {0};
            assertEquals(Stage.DOWN, go(trip, ticks).getLast());
            assertTrue(ticks[0] <= PortalTrip.DOWN + PortalTrip.AWAY, "after " + after + ": " + ticks[0]);
        }
    }

    @Test
    void newWorkOnTheWayHomeTakesItBackOut() {
        for (int after = 0; after < 40; after++) {
            var trip = new PortalTrip();
            trip.goHome(PORT, FAR);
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
            int until = until(trip);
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
                called.goHome(PORT.offset(100, 0, 0), FAR);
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
