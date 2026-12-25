package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StripPulseTest {
    @Test
    void onePulseTakesTwentyFourTicksAndHalfThatInOverdrive() {
        assertEquals(0.0F, StripPulse.phase(0.0, false), 1.0E-6F);
        assertEquals(0.5F, StripPulse.phase(12.0, false), 1.0E-6F);
        assertEquals(0.0F, StripPulse.phase(24.0 * 1000, false), 1.0E-6F);
        assertEquals(0.5F, StripPulse.phase(6.0, true), 1.0E-6F);
        assertEquals(0.0F, StripPulse.phase(12.0 * 1000, true), 1.0E-6F);
        // Far into a long game it is still exact.
        assertEquals(0.25F, StripPulse.phase(24.0 * 50_000_000L + 6.0, false), 1.0E-4F);
    }

    @Test
    void itTravelsUpwardAtAnEvenSpeed() {
        float before = StripPulse.head(0.0F);
        float step = StripPulse.head(0.01F) - before;
        assertTrue(step > 0.0F);
        for (int i = 1; i <= 100; i++) {
            float head = StripPulse.head(i / 100.0F);
            assertEquals(step, head - before, 1.0E-3F, "at " + i);
            before = head;
        }
    }

    @Test
    void nothingShowsWhereOnePulseEndsAndTheNextBegins() {
        for (float height = StripPulse.BOTTOM; height <= StripPulse.TOP; height += 0.1F) {
            assertEquals(0.0F, StripPulse.brightness(height, StripPulse.head(0.0F)), 1.0E-4F, "start, at " + height);
            assertEquals(0.0F, StripPulse.brightness(height, StripPulse.head(1.0F)), 1.0E-4F, "end, at " + height);
        }
    }

    @Test
    void itHasALongBrightHeadAndFadesBehindIt() {
        float head = 20.0F;
        assertEquals(1.0F, StripPulse.brightness(head, head), 1.0E-6F);
        assertEquals(1.0F, StripPulse.brightness(head - StripPulse.HEAD / 2.0F, head), 1.0E-6F);
        assertEquals(1.0F, StripPulse.brightness(head - StripPulse.HEAD, head), 1.0E-6F);
        assertEquals(0.0F, StripPulse.brightness(head + StripPulse.FRONT, head), 1.0E-6F);
        assertEquals(0.0F, StripPulse.brightness(head + 3.0F, head), 1.0E-6F);
        assertEquals(0.0F, StripPulse.brightness(head - StripPulse.HEAD - StripPulse.TAIL, head), 1.0E-6F);
        float last = 1.0F;
        for (float below = 0.25F; below < StripPulse.TAIL; below += 0.25F) {
            float now = StripPulse.brightness(head - StripPulse.HEAD - below, head);
            assertTrue(now < last && now > 0.0F, "the tail at " + below);
            last = now;
        }
    }

    @Test
    void theHeadIsAboutAQuarterOfTheStrips() {
        float strips = StripPulse.POST_TOP - StripPulse.BOTTOM + StripPulse.TOP - StripPulse.CLAW_BOTTOM;
        assertEquals(0.25F, StripPulse.HEAD / strips, 0.03F);
    }

    @Test
    void aBurningGeneratorsStripsAreDimmerBetweenPulses() {
        assertEquals(1.0F, StripPulse.strips(0.0F), 1.0E-6F);
        assertEquals(StripPulse.DIM, StripPulse.strips(1.0F), 1.0E-6F);
        assertEquals(0.6F, StripPulse.DIM, 0.05F);
        assertTrue(StripPulse.strips(0.5F) < 1.0F && StripPulse.strips(0.5F) > StripPulse.DIM);
        assertEquals(StripPulse.DIM, StripPulse.strips(3.0F), 1.0E-6F);
    }

    @Test
    void theTipFlashesAsThePulseArrivesAndNotBefore() {
        float arrives = StripPulse.arrives();
        assertEquals(StripPulse.TOP, StripPulse.head(arrives), 1.0E-3F);
        assertEquals(1.0F, StripPulse.flash(arrives), 1.0E-6F);
        assertEquals(0.0F, StripPulse.flash(0.0F), 1.0E-6F);
        assertEquals(0.0F, StripPulse.flash(arrives - 0.1F), 1.0E-6F);
        assertEquals(0.0F, StripPulse.flash(1.0F), 1.0E-6F);
        float last = 1.0F;
        for (float after = 0.02F; after < 0.24F; after += 0.02F) {
            float now = StripPulse.flash(arrives + after);
            assertTrue(now < last && now > 0.0F, "the flash at " + after);
            last = now;
        }
    }

    @Test
    void everyHeightOfBothStripsIsLitOnceInAPulse() {
        for (float height = StripPulse.BOTTOM; height <= StripPulse.TOP; height += 0.2F) {
            float most = 0.0F;
            for (int i = 0; i <= 480; i++) {
                most = Math.max(most, StripPulse.brightness(height, StripPulse.head(i / 480.0F)));
            }
            assertTrue(most > 0.9F, "never bright at " + height);
        }
    }

    @Test
    void overdriveIsALittleBrighter() {
        assertTrue(StripPulse.strength(true) > StripPulse.strength(false));
        assertTrue(StripPulse.strength(true) <= 1.0F);
    }

    @Test
    void theSpotOfLightShowsOnlyOnAStrip() {
        assertEquals(0.0F, StripPulse.onStrip(StripPulse.BOTTOM - 1.0F));
        assertEquals(1.0F, StripPulse.onStrip((StripPulse.BOTTOM + StripPulse.POST_TOP) / 2.0F));
        assertEquals(0.0F, StripPulse.onStrip((StripPulse.POST_TOP + StripPulse.CLAW_BOTTOM) / 2.0F));
        assertEquals(1.0F, StripPulse.onStrip((StripPulse.CLAW_BOTTOM + StripPulse.TOP) / 2.0F));
        assertEquals(0.0F, StripPulse.onStrip(StripPulse.TOP + 0.5F));
        // It comes and goes softly at the ends of a strip.
        float near = StripPulse.onStrip(StripPulse.TOP - 0.2F);
        assertTrue(near > 0.0F && near < 1.0F);
    }
}
