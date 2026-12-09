package com.wrights.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CreditMathTest {
    private static final long UNIT = CreditMath.UNIT;
    /** One day of server time. */
    private static final long DAY = 24L * 60L * 1_200L;

    @Test
    void aJobInsideItsFreeBlocksCostsNothing() {
        assertEquals(0L, CreditMath.cost(0, 256, 256, 1, 0));
        assertEquals(0L, CreditMath.cost(100, 200, 256, 10, 50));
    }

    @Test
    void eachBlockPastTheFreeOnesCostsOneCredit() {
        assertEquals(UNIT, CreditMath.cost(256, 257, 256, 1, 0));
        assertEquals(1_000L * UNIT, CreditMath.cost(256, 1_256, 256, 1, 0));
    }

    @Test
    void aChargeThatCrossesTheFreeLinePaysOnlyForThePartPastIt() {
        assertEquals(44L * UNIT, CreditMath.cost(200, 300, 256, 1, 0));
    }

    @Test
    void chargingInSmallStepsCostsTheSameAsChargingAtOnce() {
        long whole = CreditMath.cost(0, 5_000, 256, 4, 10);
        long steps = 0L;
        for (int placed = 0; placed < 5_000; placed += 7) {
            steps += CreditMath.cost(placed, Math.min(5_000, placed + 7), 256, 4, 10);
        }
        assertEquals(whole, steps);
    }

    @Test
    void everyExtraWrightAddsItsShare() {
        // 10% per extra wright: five wrights pay 1.4 credits a block.
        assertEquals(140L, CreditMath.cost(0, 1, 0, 5, 10));
        // The surcharge survives a charge of a single block.
        assertEquals(110L, CreditMath.cost(0, 1, 0, 2, 10));
        // One wright, or a job charged before its crew is counted, pays the plain price.
        assertEquals(UNIT, CreditMath.cost(0, 1, 0, 1, 10));
        assertEquals(UNIT, CreditMath.cost(0, 1, 0, 0, 10));
    }

    @Test
    void noFreeBlocksMeansEveryBlockCosts() {
        assertEquals(10L * UNIT, CreditMath.cost(0, 10, 0, 1, 0));
    }

    @Test
    void aJobThatWentBackwardsOwesNothing() {
        assertEquals(0L, CreditMath.cost(500, 400, 256, 1, 0));
    }

    @Test
    void theLargestJobAllowedCostsOneFullPool() {
        // The default pool is maxBlocks credits. Only the free blocks are left over.
        int max = 512 * 512 * 512;
        long pool = max * UNIT;
        assertEquals(pool - 256L * UNIT, CreditMath.cost(0, max, 256, 1, 0));
    }

    @Test
    void anEmptyPoolIsFullAfterOnePeriod() {
        long pool = 1_000L * UNIT;
        assertEquals(pool, CreditMath.refill(0L, 0L, DAY, pool, DAY).amount());
        assertEquals(pool, CreditMath.refill(0L, 0L, DAY * 3L, pool, DAY).amount());
        assertEquals(pool / 2L, CreditMath.refill(0L, 0L, DAY / 2L, pool, DAY).amount());
    }

    @Test
    void aFullPoolGainsNothing() {
        long pool = 1_000L * UNIT;
        CreditMath.Refilled refilled = CreditMath.refill(pool, 5L, 1_000L, pool, DAY);
        assertEquals(pool, refilled.amount());
        assertEquals(0L, refilled.carry());
    }

    @Test
    void aPoolTheServerMadeSmallerIsCutToTheNewSize() {
        assertEquals(500L, CreditMath.refill(9_000L, 0L, 1L, 500L, DAY).amount());
    }

    @Test
    void refillingEveryTickAddsUpToTheSameAsOneLongRefill() {
        // A small pool gains less than a hundredth a tick; the carry keeps that from being lost.
        long pool = 100L * UNIT;
        long amount = 0L;
        long carry = 0L;
        for (int tick = 0; tick < 100_000; tick++) {
            CreditMath.Refilled refilled = CreditMath.refill(amount, carry, 1L, pool, DAY);
            amount = refilled.amount();
            carry = refilled.carry();
        }
        assertEquals(CreditMath.refill(0L, 0L, 100_000L, pool, DAY).amount(), amount);
        assertTrue(amount > 0L);
    }

    @Test
    void noTimeMeansNoRefill() {
        CreditMath.Refilled refilled = CreditMath.refill(40L, 7L, 0L, 1_000L, DAY);
        assertEquals(40L, refilled.amount());
        assertEquals(7L, refilled.carry());
        assertEquals(40L, CreditMath.refill(40L, 7L, -50L, 1_000L, DAY).amount());
    }

    @Test
    void theLargestPoolAndLongestPeriodDoNotOverflow() {
        long pool = 1_000_000_000L * UNIT;
        long week = 10_080L * 1_200L;
        CreditMath.Refilled refilled = CreditMath.refill(0L, week - 1L, week - 1L, pool, week);
        assertTrue(refilled.amount() > 0L && refilled.amount() < pool, "refilled to " + refilled.amount());
        assertTrue(refilled.carry() >= 0L && refilled.carry() < week);
    }

    @Test
    void aPoolWithNoSizeHoldsNothing() {
        assertEquals(0L, CreditMath.refill(50L, 0L, 100L, 0L, DAY).amount());
    }

    @Test
    void spendingStopsAtEmpty() {
        assertEquals(60L, CreditMath.spend(100L, 40L));
        assertEquals(0L, CreditMath.spend(100L, 400L));
        assertEquals(100L, CreditMath.spend(100L, -5L));
        assertEquals(0L, CreditMath.spend(-10L, 5L));
    }

    @Test
    void aStalledJobStartsAgainAtOneHundredthOfThePool() {
        assertEquals(1_000L, CreditMath.resumeAt(100_000L));
        // A tiny pool still needs something in it.
        assertEquals(1L, CreditMath.resumeAt(50L));
        assertEquals(1L, CreditMath.resumeAt(0L));
    }

    @Test
    void percentReadsEmptyOnlyWhenEmpty() {
        assertEquals(0, CreditMath.percent(0L, 1_000L));
        assertEquals(1, CreditMath.percent(1L, 1_000_000L));
        assertEquals(50, CreditMath.percent(500L, 1_000L));
        assertEquals(99, CreditMath.percent(999L, 1_000L));
        assertEquals(100, CreditMath.percent(1_000L, 1_000L));
        assertEquals(100, CreditMath.percent(5_000L, 1_000L));
        assertEquals(0, CreditMath.percent(10L, 0L));
    }
}
