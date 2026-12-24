package com.wrights.drone.carry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.wrights.drone.carry.CarryTrail.Area;
import com.wrights.drone.carry.CarryTrail.Settled;
import com.wrights.drone.carry.CarryTrail.Spot;

/** What the carry list decides after a stop, when it and the chunks were written at different times. */
class CarryTrailTest {
    private static final Spot A = new Spot("overworld", 0, 64, 0);
    private static final Spot A2 = new Spot("overworld", 5, 64, 5);
    private static final Spot B = new Spot("overworld", 100, 64, 0);
    private static final Spot C = new Spot("nether", 0, 64, 0);

    @Test
    void liftThatNeverReachedTheDiskTakesTheOldBlockAway() {
        CarryTrail lifted = CarryTrail.START.lift(1, A);
        Settled after = lifted.settle(A.area(), Set.of());
        assertEquals(List.of(A), after.stale());
        assertTrue(after.trail().held());
        assertFalse(after.returned());

        assertEquals(List.of(), lifted.settle(A.area(), Set.of(1L)).stale(), "the chunk was written after the lift");
        assertEquals(Set.of(1L), lifted.settle(A.area(), Set.of(1L)).reached());
    }

    @Test
    void dropThatNeverReachedTheDiskGivesTheBlockBack() {
        CarryTrail dropped = CarryTrail.START.lift(1, A).without(Set.of(1L)).drop(2, B);
        Settled lost = dropped.settle(B.area(), Set.of());
        assertTrue(lost.returned());
        assertTrue(lost.trail().held());
        assertEquals(List.of(), lost.stale());

        Settled written = dropped.settle(B.area(), Set.of(2L));
        assertFalse(written.returned());
        assertTrue(written.trail().done());
    }

    @Test
    void olderDropGivesNoSecondCopyOnceTheBlockMovedOn() {
        CarryTrail chain = CarryTrail.START.lift(1, A).drop(2, B).lift(3, B);
        assertFalse(chain.settle(B.area(), Set.of()).returned(), "it is carried already");
        assertEquals(List.of(), chain.settle(B.area(), Set.of()).stale(), "it never stood at B on the disk");
        assertEquals(List.of(B), chain.settle(B.area(), Set.of(2L)).stale(), "written between the drop and the lift");
        assertEquals(List.of(), chain.settle(B.area(), Set.of(2L, 3L)).stale());

        CarryTrail placed = chain.drop(4, C);
        assertEquals(List.of(B), placed.settle(B.area(), Set.of(2L)).stale());
        assertTrue(placed.settle(C.area(), Set.of()).returned());
    }

    @Test
    void backAtTheSamePlaceUnwritten() {
        // The old copy on the disk may have older contents, so the carried one wins.
        Settled after = CarryTrail.START.lift(1, A).drop(2, A).settle(A.area(), Set.of());
        assertEquals(List.of(A), after.stale());
        assertTrue(after.returned());
    }

    @Test
    void numbersOfOthersMeanNothing() {
        Settled after = CarryTrail.START.lift(1, A).settle(A.area(), Set.of(77L, 78L));
        assertEquals(List.of(A), after.stale());
        assertEquals(Set.of(), after.reached());
    }

    /**
     * Random lifts, drops, chunk writes, list writes and stops. A chunk write stores what stands there with its
     * numbers; the list is written before each move. After every stop there must be exactly one block.
     */
    @Test
    void neverLostOrDoubledWhereverItStops() {
        Spot[] spots = {A, A2, B, C};
        for (int seed = 0; seed < 20_000; seed++) {
            Random random = new Random(seed);
            World live = new World();
            live.blocks.add(A);
            World disk = live.copy();
            CarryTrail trail = CarryTrail.START;
            CarryTrail list = trail;
            Set<Long> lingering = new HashSet<>();
            long number = 0;
            StringBuilder log = new StringBuilder("seed " + seed);
            for (int step = 0; step < 14; step++) {
                switch (random.nextInt(6)) {
                    case 0, 1 -> {
                        number++;
                        Spot at = trail.held() ? spots[random.nextInt(spots.length)] : live.blocks.iterator().next();
                        boolean lift = !trail.held();
                        trail = lift ? trail.lift(number, at) : trail.drop(number, at);
                        list = trail;
                        lingering.clear();
                        log.append(lift ? " lift" : " drop").append(at);
                        if (random.nextInt(8) == 0) {
                            log.append(" STOP before the world");
                            live = disk.copy();
                            trail = start(live, list, log.toString());
                            break;
                        }
                        if (lift) {
                            live.blocks.remove(at);
                        } else {
                            live.blocks.add(at);
                        }
                        live.stamps.computeIfAbsent(at.area(), a -> new HashSet<>()).add(number);
                    }
                    case 2, 3 -> {
                        Area area = spots[random.nextInt(spots.length)].area();
                        disk.take(live, area);
                        Set<Long> written = live.stamps.getOrDefault(area, Set.of());
                        log.append(" write").append(area);
                        if (random.nextBoolean()) {
                            lingering.addAll(written);
                            trail = trail.without(written);
                            log.append(" confirmed");
                        }
                    }
                    case 4 -> {
                        list = trail;
                        // Only now may the numbers go: a list on the disk no longer asks for them.
                        for (Set<Long> stamps : live.stamps.values()) {
                            stamps.removeAll(lingering);
                        }
                        lingering.clear();
                        log.append(" list");
                    }
                    default -> {
                        log.append(" STOP");
                        live = disk.copy();
                        trail = start(live, list, log.toString());
                        lingering.clear();
                    }
                }
                assertEquals(1, live.blocks.size() + (trail.held() ? 1 : 0), log.toString());
            }
        }
    }

    /** Every chunk is loaded once; what the trail says is carried out, and new writes can follow. */
    private static CarryTrail start(World live, CarryTrail trail, String log) {
        for (Area area : trail.areas()) {
            Settled settled = trail.settle(area, live.stamps.getOrDefault(area, Set.of()));
            for (Spot stale : settled.stale()) {
                assertTrue(live.blocks.remove(stale), log + ": nothing to remove at " + stale);
            }
            trail = settled.trail();
            Set<Long> stamps = live.stamps.computeIfAbsent(area, a -> new HashSet<>());
            stamps.addAll(trail.in(area));
        }
        return trail;
    }

    private static final class World {
        final Set<Spot> blocks = new HashSet<>();
        final Map<Area, Set<Long>> stamps = new HashMap<>();

        World copy() {
            World copy = new World();
            copy.blocks.addAll(blocks);
            stamps.forEach((area, numbers) -> copy.stamps.put(area, new HashSet<>(numbers)));
            return copy;
        }

        void take(World from, Area area) {
            blocks.removeIf(spot -> spot.area().equals(area));
            from.blocks.stream().filter(spot -> spot.area().equals(area)).forEach(blocks::add);
            stamps.put(area, new HashSet<>(from.stamps.getOrDefault(area, Set.of())));
        }
    }
}
