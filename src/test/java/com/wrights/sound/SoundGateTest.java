package com.wrights.sound;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SoundGateTest {
    @Test
    void aCrewIsHeardOncePerPort() {
        SoundGate gate = new SoundGate(4, false);
        assertTrue(gate.open("a", 100));
        assertFalse(gate.open("a", 100));
        assertTrue(gate.open("b", 100));
        assertFalse(gate.open("a", 103));
        assertTrue(gate.open("a", 104));
    }

    @Test
    void aSteadyStreamIsHeardOnlyOnce() {
        SoundGate gate = new SoundGate(20, true);
        assertTrue(gate.open("a", 0));
        for (int now = 10; now <= 200; now += 10) {
            assertFalse(gate.open("a", now));
        }
        assertTrue(gate.open("a", 220));
    }

    @Test
    void anEarlierClockStartsOver() {
        SoundGate gate = new SoundGate(4, false);
        assertTrue(gate.open("a", 5000));
        assertTrue(gate.open("a", 10));
    }
}
