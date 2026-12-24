package com.wrights.power;

/**
 * The sums behind the Coal Generator. No game classes, so the rules can be tested on their own. Burning is counted in the
 * Forge Energy the lit fuel still holds, not in ticks: a fuel item is worth the same whatever happens to the speed while it burns.
 */
public final class CoalBurn {
    /** The research levels: none, and Hotter Burn I to III. */
    public static final int TOP_LEVEL = 3;
    /** Ticks one coal burns in a furnace. Other fuels are measured against it. */
    public static final int COAL_TICKS = 1600;

    private CoalBurn() {
    }

    public static int level(int level) {
        return Math.clamp(level, 0, TOP_LEVEL);
    }

    /** The level a row of finished projects gives: each one counts only when those before it are done. */
    public static int level(boolean first, boolean second, boolean third) {
        return !first ? 0 : !second ? 1 : !third ? 2 : 3;
    }

    /** Forge Energy one fuel item gives, from the ticks it burns in a furnace and what one coal gives. */
    public static int fuelEnergy(int burnTime, int perCoal) {
        if (burnTime <= 0 || perCoal <= 0) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, (long) burnTime * perCoal / COAL_TICKS);
    }

    /**
     * One tick. Nothing burns while there is no room, and no fuel is lit only to be wasted.
     *
     * @param left       Forge Energy the fuel that burns now still holds
     * @param fuel       fuel items waiting in the slot
     * @param fuelEnergy what one of them gives
     * @param perTick    the most it makes in a tick
     * @param room       free space in the buffer
     */
    public static Step tick(int left, int fuel, int fuelEnergy, int perTick, int room) {
        left = Math.max(0, left);
        if (perTick <= 0 || room <= 0) {
            return new Step(left, false, 0);
        }
        boolean lit = false;
        if (left <= 0) {
            if (fuel <= 0 || fuelEnergy <= 0) {
                return new Step(0, false, 0);
            }
            lit = true;
            left = fuelEnergy;
        }
        int made = Math.min(Math.min(perTick, room), left);
        return new Step(left - made, lit, made);
    }

    /**
     * What a generator that counts in ticks makes each tick at a research level, when it made {@code base} without research:
     * the Fuel Generator Module of a wrightport, which follows the Coal Generator's levels.
     */
    public static int scaledRate(int base, int perTick0, int perTickNow) {
        if (base <= 0 || perTick0 <= 0 || perTickNow <= 0) {
            return Math.max(0, base);
        }
        return (int) Math.min(Integer.MAX_VALUE, (long) base * perTickNow / perTick0);
    }

    /** The ticks a fuel item burns there at that level, so that with {@link #scaledRate} it gives what the level says. Never less than one. */
    public static int scaledBurnTime(int burnTime, int perTick0, int perTickNow, int perCoal0, int perCoalNow) {
        if (burnTime <= 0 || perTick0 <= 0 || perTickNow <= 0 || perCoal0 <= 0 || perCoalNow <= 0) {
            return Math.max(0, burnTime);
        }
        double ticks = (double) burnTime * perCoalNow / perCoal0 * perTick0 / perTickNow;
        return (int) Math.clamp(Math.round(ticks), 1L, Integer.MAX_VALUE);
    }

    /**
     * @param left Forge Energy the burning fuel holds afterwards
     * @param lit  whether a fuel item was taken from the slot and lit
     * @param made Forge Energy made
     */
    public record Step(int left, boolean lit, int made) {
    }
}
