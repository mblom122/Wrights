package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.wrights.client.BenchCues.Cue;

class BenchCuesTest {
    /** Counts each kind through a whole job of that many ticks. */
    private static Map<Cue, Integer> heard(int old, int tier, int ticks) {
        Map<Cue, Integer> heard = new EnumMap<>(Cue.class);
        float before = BenchCues.START;
        for (int tick = 0; tick < ticks; tick++) {
            float now = (float) tick / ticks;
            for (Cue cue : BenchCues.between(new BenchJob(old, tier, now), before, now)) {
                heard.merge(cue, 1, Integer::sum);
            }
            before = now;
        }
        return heard;
    }

    @Test
    void aNewWrightHasSixPartsAndIsTurnedTwice() {
        for (int ticks : new int[] {400, 240, 160}) {
            assertEquals(Map.of(Cue.ARM, 12, Cue.ATTACH, 6, Cue.SOLDER, 6, Cue.TURN, 2), heard(0, 1, ticks), ticks + " ticks");
        }
    }

    @Test
    void anUpgradeAlsoTakesThreeThingsOff() {
        for (int ticks : new int[] {400, 240, 160}) {
            assertEquals(Map.of(Cue.ARM, 24, Cue.ATTACH, 9, Cue.SOLDER, 9, Cue.TURN, 2), heard(1, 2, ticks), ticks + " ticks");
        }
    }

    @Test
    void nothingIsHeardWhileTheWorkStandsStill() {
        assertEquals(Set.of(), BenchCues.between(new BenchJob(0, 1, 0.3F), 0.3F, 0.3F));
    }
}
