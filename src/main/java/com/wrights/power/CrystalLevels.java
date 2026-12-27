package com.wrights.power;

import org.jetbrains.annotations.Nullable;

import com.wrights.WrightsConfig;
import com.wrights.power.CrystalFuel.Kind;

/**
 * The table of the Crystal Generator: what it makes in a tick from each fuel at each level of Resonance Overdrive, how long a fuel
 * item burns, and what the generator holds. Every number comes from the server's settings; nothing else in the game holds one.
 * <p>
 * With the default settings, Forge Energy per tick from amethyst and from a Resonance Crystal: 2,000 and 10,000 without research,
 * 5,000 and 25,000 with Resonance Overdrive I, 20,000 and 100,000 with II, 100,000 and 500,000 with III. A shard burns 30
 * seconds, an Amethyst Block four times as long and a Resonance Crystal two minutes, at every level. The generator holds what it
 * makes from Resonance Crystals in ten seconds at its level.
 * <p>
 * What a fuel item gives in all is counted in a long: a Resonance Crystal at level III is 1,200,000,000 FE, and settings can make
 * it more than an int holds.
 */
public final class CrystalLevels {
    /** The levels: none, and Resonance Overdrive I to III. */
    public static final int TOP = 3;

    private CrystalLevels() {
    }

    public static int level(int level) {
        return Math.clamp(level, 0, TOP);
    }

    /**
     * The level of a generator, from its owner's research and the part fitted to it. The second project counts without the first:
     * it was the only one once, and those who had it keep what it gave. The third counts only with the second and with an
     * Overdrive Core in the generator.
     */
    public static int level(boolean first, boolean second, boolean third, boolean core) {
        return second ? (third && core ? 3 : 2) : first ? 1 : 0;
    }

    /** Forge Energy per tick from that fuel at that level, whether or not energy is switched on. */
    public static int rate(Kind kind, int level) {
        return Math.max(0, WrightsConfig.crystalGeneratorRate(kind == Kind.CRYSTAL, level(level)));
    }

    /** The same, and 0 when energy is switched off on the server. */
    public static int perTick(Kind kind, int level) {
        return WrightsConfig.energyOn() ? rate(kind, level) : 0;
    }

    /** Ticks one of that fuel burns at full speed, the same at every level. 0 for a fuel that is switched off. */
    public static int ticks(Kind kind) {
        return switch (kind) {
            case SHARD -> 20 * Math.max(0, WrightsConfig.crystalGeneratorShardSeconds());
            case BLOCK -> 20 * Math.max(0, WrightsConfig.crystalGeneratorShardSeconds()) * Math.max(0, WrightsConfig.crystalGeneratorBlockShards());
            case CRYSTAL -> 20 * Math.max(0, WrightsConfig.crystalGeneratorCrystalSeconds());
        };
    }

    /** Forge Energy one of that fuel gives when it is lit at that level. */
    public static long energy(Kind kind, int level) {
        return energy(rate(kind, level), ticks(kind));
    }

    public static long energy(int perTick, int ticks) {
        return (long) Math.max(0, perTick) * Math.max(0, ticks);
    }

    /** What a generator of that level holds: so many seconds of what it makes from Resonance Crystals. As large with energy switched off. */
    public static int capacity(int level) {
        return SolarMath.capacity(rate(Kind.CRYSTAL, level), WrightsConfig.crystalGeneratorBufferSeconds());
    }

    /** Whole seconds the lit fuel still burns at full speed, rounded up. 0 when nothing burns. */
    public static int secondsLeft(long left, int perTick) {
        if (left <= 0 || perTick <= 0) {
            return 0;
        }
        long ticks = (left + perTick - 1) / perTick;
        return (int) Math.min(Integer.MAX_VALUE, (ticks + 19) / 20);
    }

    /** What is left of a piece when its rate changes and the time it has left does not. A rate of 0 changes nothing. */
    public static long atRate(long left, int before, int after) {
        if (left <= 0 || before <= 0 || after <= 0 || before == after) {
            return left;
        }
        // In two parts, so that no step grows past what a long holds.
        return left / before * after + left % before * after / before;
    }

    /**
     * One tick, as {@link CoalBurn#tick} with a long: nothing burns while there is no room, no fuel is lit only to be wasted, and
     * the item that burns is burnt out before the next is lit.
     *
     * @param left    Forge Energy the fuel that burns now still holds
     * @param burning the fuel that burns now; null when none does
     * @param next    the fuel that waits in the slot; null when the slot is empty
     * @param level   the generator's level
     * @param room    free space in its buffer
     */
    public static Step tick(long left, @Nullable Kind burning, @Nullable Kind next, int level, int room) {
        left = Math.max(0L, left);
        if (left <= 0) {
            burning = null;
        }
        if (room <= 0 || !WrightsConfig.energyOn()) {
            return new Step(left, burning, false, 0);
        }
        boolean lit = false;
        if (burning == null) {
            long worth = next == null ? 0 : energy(next, level);
            if (worth <= 0) {
                return new Step(0, null, false, 0);
            }
            lit = true;
            burning = next;
            left = worth;
        }
        int made = (int) Math.min(Math.min(rate(burning, level), room), left);
        if (made <= 0) {
            // Its rate is set to 0: what is lit waits.
            return new Step(left, burning, lit, 0);
        }
        left -= made;
        return new Step(left, left > 0 ? burning : null, lit, made);
    }

    /**
     * @param left    Forge Energy the burning fuel holds afterwards
     * @param burning the fuel that burns afterwards; null when it burnt out in this tick or nothing burns
     * @param lit     whether a fuel item was taken from the slot and lit
     * @param made    Forge Energy made
     */
    public record Step(long left, @Nullable Kind burning, boolean lit, int made) {
    }
}
