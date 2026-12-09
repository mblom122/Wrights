package com.wrights.job;

/**
 * The sums behind job credits. Amounts are kept in hundredths of a credit, so a crew surcharge
 * of a few percent is not lost when blocks are charged one at a time. No game classes here, so
 * the rules can be tested on their own.
 */
public final class CreditMath {
    /** Hundredths in one credit. */
    public static final long UNIT = 100L;

    private CreditMath() {
    }

    /** What a pool holds after a refill, and the part of a hundredth that is carried to the next one. */
    public record Refilled(long amount, long carry) {
    }

    /**
     * What a job owes for the blocks it placed since it was last charged, in hundredths.
     * The first {@code free} blocks of a job cost nothing. Each block after that costs one credit,
     * plus {@code crewPercent} percent for every wright on the job after the first.
     *
     * @param before blocks the job had placed when it was last charged
     * @param now    blocks it has placed now
     */
    public static long cost(int before, int now, int free, int crew, int crewPercent) {
        long billable = Math.max(0L, (long) now - free) - Math.max(0L, (long) before - free);
        if (billable <= 0L) {
            return 0L;
        }
        long rate = UNIT + (long) Math.max(0, crewPercent) * Math.max(0, crew - 1);
        return billable * rate;
    }

    /**
     * Refills a pool for the time that has passed. An empty pool is full again after
     * {@code periodTicks}, and a full one gains nothing.
     *
     * @param amount hundredths in the pool before
     * @param carry  what the last refill left over; always less than {@code periodTicks}
     * @param pool   hundredths in a full pool
     */
    public static Refilled refill(long amount, long carry, long elapsedTicks, long pool, long periodTicks) {
        if (pool <= 0L) {
            return new Refilled(0L, 0L);
        }
        long have = Math.max(0L, amount);
        if (have >= pool) {
            return new Refilled(pool, 0L);
        }
        if (elapsedTicks <= 0L) {
            return new Refilled(have, Math.max(0L, carry));
        }
        if (periodTicks <= 0L || elapsedTicks >= periodTicks) {
            return new Refilled(pool, 0L);
        }
        long total = Math.max(0L, carry) + pool * elapsedTicks;
        long next = have + total / periodTicks;
        if (next >= pool) {
            return new Refilled(pool, 0L);
        }
        return new Refilled(next, total % periodTicks);
    }

    /** A pool never goes below empty: the last blocks of a tick may cost more than is left. */
    public static long spend(long amount, long cost) {
        return Math.max(0L, Math.max(0L, amount) - Math.max(0L, cost));
    }

    /**
     * How full a pool has to be before a stalled job starts again: one hundredth of a full pool.
     * Starting at the first credit would send the crew out for a single block and straight home again.
     */
    public static long resumeAt(long pool) {
        return Math.max(1L, pool / 100L);
    }

    /** How full the pool is, 0 to 100. A pool that is not empty never reads as 0. */
    public static int percent(long amount, long pool) {
        if (pool <= 0L || amount <= 0L) {
            return 0;
        }
        if (amount >= pool) {
            return 100;
        }
        return (int) Math.max(1L, amount * 100L / pool);
    }
}
