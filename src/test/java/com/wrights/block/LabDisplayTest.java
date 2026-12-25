package com.wrights.block;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.wrights.research.ResearchNode;

class LabDisplayTest {
    @Test
    void everythingComesBackFromTheNumberItIsSentAs() {
        for (var node : ResearchNode.values()) {
            for (int samples = 0; samples <= 2; samples++) {
                for (int tier = 1; tier <= 5; tier++) {
                    var display = new LabDisplay(node, samples, tier, (samples * 5 + tier) % 11);
                    assertEquals(display, LabDisplay.unpack(display.pack()));
                }
            }
        }
        var off = new LabDisplay(null, 0, 0, 0);
        assertEquals(0, off.pack());
        assertEquals(off, LabDisplay.unpack(0));
    }

    @Test
    void onlyTwoSamplesAreShown() {
        assertEquals(new LabDisplay(null, 2, 1, 0).pack(), new LabDisplay(null, 64, 1, 0).pack());
    }

    @Test
    void aProjectThisVersionDoesNotKnowIsNoProject() {
        assertNull(LabDisplay.unpack(new LabDisplay(ResearchNode.CORE_APEX, 1, 1, 0).pack() | 0xFF).project());
    }

    @Test
    void progressIsCountedInWholeTenths() {
        assertEquals(0, LabDisplay.tenths(0, 0, 300, 10));
        assertEquals(0, LabDisplay.tenths(0, 299, 300, 10));
        assertEquals(1, LabDisplay.tenths(1, 0, 300, 10));
        assertEquals(5, LabDisplay.tenths(2, 0, 300, 4));
        assertEquals(6, LabDisplay.tenths(2, 150, 300, 4));
        assertEquals(9, LabDisplay.tenths(23, 299, 300, 24));
        assertEquals(10, LabDisplay.tenths(24, 0, 300, 24));
        assertEquals(10, LabDisplay.tenths(99_999, 0, 72_000, 100_000 - 1));
        assertEquals(0, new LabDisplay(null, 1, 1, 7).tenths(), "No project, no progress");
    }

    @Test
    void aProjectFadesInAndOut() {
        var fade = new LabHologram();
        fade.show(ResearchNode.SHAPE, 100);
        assertEquals(0F, fade.strength(100), 1e-4F);
        assertTrue(fade.strength(105) > 0.3F && fade.strength(105) < 0.7F);
        assertEquals(1F, fade.strength(110), 1e-4F);
        fade.show(null, 200);
        assertEquals(ResearchNode.SHAPE, fade.leaving());
        assertEquals(1F, fade.leavingStrength(200), 1e-4F);
        assertEquals(0F, fade.leavingStrength(210), 1e-4F);
        assertEquals(0F, fade.light(210), 1e-4F);
    }

    @Test
    void theNextProjectTakesOverWhileTheLightStaysOn() {
        var fade = new LabHologram();
        fade.show(ResearchNode.SHAPE, 0);
        fade.show(ResearchNode.MINING, 100);
        assertEquals(ResearchNode.MINING, fade.project());
        assertEquals(ResearchNode.SHAPE, fade.leaving());
        assertEquals(1F, fade.light(105), 1e-3F);
        assertEquals(1F, fade.strength(110), 1e-4F);
        assertEquals(0F, fade.leavingStrength(110), 1e-4F);
    }

    @Test
    void aShortBreakDoesNotMakeItJump() {
        var fade = new LabHologram();
        fade.show(ResearchNode.SHAPE, 0);
        fade.show(null, 100);
        float left = fade.leavingStrength(104);
        fade.show(ResearchNode.SHAPE, 104);
        assertEquals(left, fade.strength(104), 1e-3F);
        assertEquals(1F, fade.strength(114), 1e-4F);
    }

    @Test
    void aLabThatComesIntoViewIsNotFadedIn() {
        var fade = new LabHologram();
        fade.start(ResearchNode.SHAPE);
        assertEquals(1F, fade.strength(0), 1e-4F);
        assertNull(fade.leaving());
    }

    @Test
    void aLabWithoutPowerIsSentToo() {
        for (var node : ResearchNode.values()) {
            var dark = new LabDisplay(null, 2, 5, 0, node, true);
            assertEquals(dark, LabDisplay.unpack(dark.pack()));
            assertTrue(LabDisplay.unpack(dark.pack()).dark());
        }
        assertEquals(new LabDisplay(ResearchNode.CORE_APEX, 2, 5, 10), new LabDisplay(ResearchNode.CORE_APEX, 2, 5, 10, null, true), "One that works has power");
        assertEquals(0, new LabDisplay(null, 0, 0, 0, null, true).pack());
    }
}
