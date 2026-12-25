package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RingTurnTest {
    /** A ring as a game keeps it. */
    private static final class Ring {
        float angle;
        float speed;

        Ring(float angle) {
            this.angle = angle;
        }

        void tick(boolean lit, boolean over, long time) {
            speed = RingTurn.speed(angle, speed, lit, over, time);
            angle = (angle + speed) % 360.0F;
        }
    }

    @Test
    void oneTurnTakesSevenAndAHalfSecondsAndHalfThatInOverdrive() {
        assertEquals(360.0F, RingTurn.full(false) * 150, 0.001F);
        assertEquals(360.0F, RingTurn.full(true) * 75, 0.001F);
        assertEquals(0.0F, RingTurn.clock(150 * 7, false), 0.001F);
        assertEquals(180.0F, RingTurn.clock(75, false), 0.001F);
    }

    @Test
    void twoGamesThatStartedApartSoonShowTheSameRing() {
        for (boolean over : new boolean[] {false, true}) {
            Ring one = new Ring(0.0F);
            Ring other = new Ring(200.0F);
            other.speed = RingTurn.full(over);
            for (long time = 1000; time < 1000 + 400; time++) {
                one.tick(true, over, time);
                other.tick(true, over, time);
            }
            assertEquals(0.0F, RingTurn.wrap(one.angle - other.angle), 1.5F, "overdrive " + over);
            assertEquals(0.0F, RingTurn.wrap(one.angle - RingTurn.clock(1000 + 399, over) - RingTurn.full(over)), 1.5F);
            assertEquals(RingTurn.full(over), one.speed, 0.05F);
        }
    }

    @Test
    void itNeverJumpsOrTurnsBack() {
        Ring ring = new Ring(123.0F);
        float before = 0.0F;
        for (long time = 0; time < 1200; time++) {
            boolean lit = time < 300 || time >= 500;
            boolean over = time >= 800;
            ring.tick(lit, over, time);
            assertTrue(ring.speed >= 0.0F, "back at " + time);
            assertTrue(Math.abs(ring.speed - before) < 0.3F, "a jump at " + time);
            assertTrue(ring.speed < RingTurn.full(true) * 1.4F, "too fast at " + time);
            before = ring.speed;
        }
    }

    @Test
    void itComesToRestWhereItIsWhenTheFireGoesOut() {
        Ring ring = new Ring(40.0F);
        for (long time = 0; time < 300; time++) {
            ring.tick(true, false, time);
        }
        for (long time = 300; time < 600; time++) {
            ring.tick(false, false, time);
        }
        assertEquals(0.0F, ring.speed);
        float rest = ring.angle;
        ring.tick(false, false, 600);
        assertEquals(rest, ring.angle);
    }
}
