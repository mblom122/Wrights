package com.wrights.dig;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.wrights.drone.WrightTier;

class DigSpeedTest {
    private static int[] all(float hardness) {
        return IntStream.rangeClosed(WrightTier.SCOUT, WrightTier.APEX).map(tier -> DigSpeed.ticks(hardness, tier)).toArray();
    }

    /** What a player with a stone, iron, diamond and netherite tool takes. Apex takes no time. */
    @Test
    void aBlockTakesAsLongAsWithTheToolOfThatLevel() {
        assertArrayEquals(new int[] {12, 8, 6, 5, 0}, all(1.5F), "stone");
        assertArrayEquals(new int[] {4, 3, 2, 2, 0}, all(0.5F), "dirt");
        assertArrayEquals(new int[] {23, 15, 12, 10, 0}, all(3F), "ore");
        assertArrayEquals(new int[] {23, 15, 12, 10, 0}, all(3F), "deepslate");
    }

    /** However hard, a block takes a Vector no more than 3 seconds and a Tempest no more than 2. */
    @Test
    void thereIsAMostABlockCanTake() {
        for (float hardness : new float[] {30F, 50F, 1000F}) {
            assertEquals(60, DigSpeed.ticks(hardness, WrightTier.VECTOR));
            assertEquals(40, DigSpeed.ticks(hardness, WrightTier.TEMPEST));
            assertEquals(0, DigSpeed.ticks(hardness, WrightTier.APEX));
        }
        assertArrayEquals(new int[] {38, 25, 19, 17, 0}, all(5F), "ordinary blocks as before");
    }

    @Test
    void whatBreaksAtATouchTakesNoTime() {
        assertArrayEquals(new int[5], all(0F));
    }

    @Test
    void aBetterWrightIsNeverSlower() {
        for (float hardness = 0; hardness < 60; hardness += 0.1F) {
            int[] ticks = all(hardness);
            for (int i = 1; i < 5; i++) {
                assertTrue(ticks[i] <= ticks[i - 1], hardness + " at " + i);
            }
        }
    }

    /** Tiers outside the five count as the nearest. */
    @Test
    void anUnknownTierIsTheNearest() {
        assertEquals(DigSpeed.ticks(1.5F, WrightTier.SCOUT), DigSpeed.ticks(1.5F, 0));
        assertEquals(0, DigSpeed.ticks(1.5F, 9));
    }

    /** So many blocks at a time, each its own ticks: what the Dig page says a job takes. */
    @Test
    void theTimeForAWholeJob() {
        // 640 stone with one Scout: one at a time, 12 ticks each. A Ranger takes 4 at a time, 8 ticks each round.
        assertEquals(640 / 2 * 12, DigSpeed.jobTicks(640, 1.5F, new int[] {WrightTier.SCOUT}, WrightTier::actionsPerTick));
        assertEquals(640 / 4 * 8, DigSpeed.jobTicks(640, 1.5F, new int[] {WrightTier.RANGER}, WrightTier::actionsPerTick));
        assertTrue(DigSpeed.jobTicks(640, 1.5F, new int[] {WrightTier.SCOUT, WrightTier.TEMPEST}, WrightTier::actionsPerTick) < DigSpeed.jobTicks(640, 1.5F, new int[] {WrightTier.TEMPEST}, WrightTier::actionsPerTick));
        assertEquals(0, DigSpeed.jobTicks(0, 1.5F, new int[] {WrightTier.SCOUT}, WrightTier::actionsPerTick));
        assertEquals(-1, DigSpeed.jobTicks(10, 1.5F, new int[0], WrightTier::actionsPerTick), "Nobody digs");
    }
}
