package com.wrights.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarqueeTest {
    @Test
    void textThatFitsStandsStill() {
        for (long millis = 0; millis < 60_000L; millis += 137L) {
            assertEquals(0, Marquee.offset(80, 80, millis));
            assertEquals(0, Marquee.offset(12, 80, millis));
            assertEquals(0, Marquee.offset(0, 0, millis));
        }
    }

    @Test
    void textThatDoesNotFitSlidesToItsEndAndStartsAgainWithARestAtBothEnds() {
        int text = 200;
        int box = 80;
        int over = text - box;
        long slide = over * 1000L / Marquee.SPEED;
        long round = Marquee.REST + slide + Marquee.REST;
        int last = 0;
        boolean moved = false;
        for (long millis = 0; millis < round; millis++) {
            int offset = Marquee.offset(text, box, millis);
            assertTrue(offset >= 0 && offset <= over, "Outside the text at " + millis + ": " + offset);
            assertTrue(offset >= last && offset - last <= 1, "It jumps at " + millis + ": " + last + " to " + offset);
            if (millis < Marquee.REST) {
                assertEquals(0, offset, "It does not rest at the start, at " + millis);
            }
            if (millis >= Marquee.REST + slide) {
                assertEquals(over, offset, "It does not rest at the end, at " + millis);
            }
            moved |= offset > 0 && offset < over;
            last = offset;
        }
        assertTrue(moved, "It never slides");
        // Then it starts again, and so on for as long as the clock runs, also past where an int ends and before zero.
        assertEquals(0, Marquee.offset(text, box, round));
        assertEquals(Marquee.offset(text, box, Marquee.REST + 777L), Marquee.offset(text, box, 5L * round + Marquee.REST + 777L));
        for (long millis : new long[] {Long.MAX_VALUE, Long.MAX_VALUE - 99_999L, -1L, -round - 5L, 4_000_000_000_000L}) {
            int offset = Marquee.offset(text, box, millis);
            assertTrue(offset >= 0 && offset <= over, "Outside the text at " + millis + ": " + offset);
        }
        // One pixel too much is enough to move, and it ends on that pixel.
        assertEquals(1, Marquee.offset(81, 80, Marquee.REST + 1000L / Marquee.SPEED));
    }
}
