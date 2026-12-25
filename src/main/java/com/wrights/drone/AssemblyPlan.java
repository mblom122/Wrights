package com.wrights.drone;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import org.jetbrains.annotations.Nullable;

import com.wrights.WrightsConfig;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * The rules of the assembler benches: which tier a wright is built up to, which parts that takes and hands back, and
 * how far each part has come while the bench works. Arrays of counts are indexed by {@link PartSlot#ordinal()}.
 */
public final class AssemblyPlan {
    /** Highest tier the Basic Assembler builds. */
    public static final int BASIC_TOP = WrightTier.VECTOR;

    /** The chassis lies alone on the bench until this part of the work is done. */
    private static final float FRAME_ALONE = 0.06F;
    /** The four rotors, the Power Core and last the Fabricator Head. */
    private static final int STEPS = Loadout.ROTORS + 2;
    /** When each of them is begun, one at a time. The wright is turned over before the head, and back on its feet after it. */
    private static final float[] BEGINS = {0.06F, 0.16F, 0.26F, 0.36F, 0.46F, 0.73F};
    private static final float[] ENDS = {0.16F, 0.26F, 0.36F, 0.46F, 0.57F, 0.84F};
    /** With an arm for each part there are two steps: the rotors, then the other two. */
    private static final float TOGETHER_STEP = (1F - FRAME_ALONE) / 2F;

    /** Within a part's step: it is picked up, it is in its place, and it is soldered on. */
    public static final float FETCHED = 0.22F;
    public static final float CARRIED = 0.62F;
    public static final float SOLDERED = 0.9F;

    /** Within a turn: the arm has taken hold of the wright, and it lets go of it. */
    public static final float GRIPPED = 0.24F;
    public static final float RELEASED = 0.8F;

    private static final int NONE = 0;

    /**
     * A part on its way onto the wright.
     *
     * @param rotor which rotor, 0 to 3, or -1 for the other parts
     * @param step how far it has come, 0 to 1 (see {@link #FETCHED}, {@link #CARRIED} and {@link #SOLDERED})
     */
    public record Fitting(PartSlot slot, int rotor, float step) {
    }

    /**
     * How the wright on the bench is held while the Basic Assembler works.
     *
     * @param over 0 on its feet, 1 on its back with the underside up
     * @param lift 0 on the clamps, 1 as high as it is lifted to be turned
     */
    public record Turn(float over, float lift) {
    }

    private AssemblyPlan() {
    }

    /** On its feet for the rotors and the core, and on its back for the Fabricator Head, so that is soldered on from above. */
    public static Turn turn(float progress) {
        int head = Loadout.ROTORS + 1;
        if (progress < BEGINS[head]) {
            return turning((progress - ENDS[head - 1]) / (BEGINS[head] - ENDS[head - 1]));
        }
        Turn back = turning((progress - ENDS[head]) / (1F - ENDS[head]));
        return new Turn(1F - back.over(), back.lift());
    }

    /** How far the arm has come with turning the wright over or back, 0 to 1, or -1 while it does something else. */
    public static float turnStep(float progress) {
        int head = Loadout.ROTORS + 1;
        if (progress >= ENDS[head - 1] && progress < BEGINS[head]) {
            return (progress - ENDS[head - 1]) / (BEGINS[head] - ENDS[head - 1]);
        }
        return progress >= ENDS[head] && progress < 1F ? (progress - ENDS[head]) / (1F - ENDS[head]) : -1F;
    }

    /** Lifted clear first, then turned, then set down: all of it while the arm holds the wright. */
    public static Turn turning(float t) {
        return new Turn(ease((t - 0.38F) / 0.28F), Math.min(ease((t - GRIPPED) / 0.16F), ease((RELEASED - t) / 0.16F)));
    }

    private static float ease(float t) {
        float at = Math.clamp(t, 0F, 1F);
        return at * at * (3F - 2F * at);
    }

    /** True when nothing is missing and every part is of the chassis' tier. */
    public static boolean whole(Loadout parts) {
        return parts.complete() && parts.rotor() == parts.chassis() && parts.fabricator() == parts.chassis()
                && parts.core() == parts.chassis();
    }

    /**
     * The tier the bench builds: a new wright is of its chassis' tier ({@code asked}, 0 without one), a mixed or
     * unfinished one is made whole, and a whole one goes up a tier. 0 when there is nothing to do.
     */
    public static int target(@Nullable Loadout current, int asked) {
        if (current == null) {
            return asked < WrightTier.SCOUT ? NONE : Math.min(asked, WrightTier.APEX);
        }
        if (!whole(current)) {
            return current.chassis();
        }
        return current.chassis() >= WrightTier.APEX ? NONE : current.chassis() + 1;
    }

    /** The tiers it is built up to, one after the other, on the way to {@code goal}. A new one ({@code null}) begins as a Scout. */
    public static List<Integer> steps(@Nullable Loadout current, int goal) {
        int first = target(current, WrightTier.SCOUT);
        return first == NONE ? List.of() : IntStream.rangeClosed(first, goal).boxed().toList();
    }

    /** Whether the Basic Assembler can do the next job on it: make it whole, or take it up a tier. */
    public static boolean basicCan(Loadout parts) {
        int target = target(parts, NONE);
        return target != NONE && target <= BASIC_TOP;
    }

    /**
     * The tier of the finished wright that is missing, or 0. Only a Scout is built from parts alone; every tier above it
     * takes a wright of the tier below, so a kit ({@code asked}) can neither stand alone nor skip a tier.
     */
    public static int missingWright(@Nullable Loadout current, int asked) {
        if (current == null) {
            return asked > WrightTier.SCOUT ? asked - 1 : NONE;
        }
        return asked > current.chassis() + (whole(current) ? 1 : 0) ? asked - 1 : NONE;
    }

    /** Whether the job takes a finished wright up a tier, rather than building or completing one. */
    public static boolean upgrades(@Nullable Loadout current, int target) {
        return current != null && target > current.chassis();
    }

    /** Part items of the {@code target} tier it takes. */
    public static int[] needs(@Nullable Loadout current, int target) {
        int[] out = new int[PartSlot.values().length];
        for (PartSlot slot : PartSlot.values()) {
            boolean keeps = current != null && current.tier(slot) == target;
            out[slot.ordinal()] = slot.perWright() - (keeps ? current.count(slot) : 0);
        }
        return out;
    }

    /** The project this player still has to do for the parts of a build, or null. */
    @Nullable
    public static ResearchNode missingResearch(int target, int[] needs, Predicate<ResearchNode> done) {
        for (PartSlot slot : PartSlot.UPGRADE_ORDER) {
            ResearchNode node = Research.partNode(slot, target);
            if (needs[slot.ordinal()] > 0 && node != null && !done.test(node)) {
                return node;
            }
        }
        return null;
    }

    /** Part items of the wright's old tiers it hands back. */
    public static int[] returns(@Nullable Loadout current, int target) {
        int[] out = new int[PartSlot.values().length];
        if (current != null) {
            for (PartSlot slot : PartSlot.values()) {
                out[slot.ordinal()] = current.tier(slot) == target ? 0 : current.count(slot);
            }
        }
        return out;
    }

    /** How many wrights the parts are enough for, when each takes {@code needs}. */
    public static int enough(int[] have, int[] needs) {
        int count = Integer.MAX_VALUE;
        for (int i = 0; i < needs.length; i++) {
            if (needs[i] > 0) {
                count = Math.min(count, have[i] / needs[i]);
            }
        }
        return count == Integer.MAX_VALUE ? 0 : count;
    }

    public static Loadout result(int target) {
        return new Loadout(target, target, target, target);
    }

    /** The wright on the bench at {@code progress}: the bare chassis first, then with each part that is in its place. */
    public static Loadout shown(int target, float progress, boolean together) {
        if (progress >= 1F) {
            return result(target);
        }
        int rotors = 0;
        for (int i = 0; i < Loadout.ROTORS; i++) {
            if (progress >= inPlace(i, together)) {
                rotors++;
            }
        }
        int core = progress >= inPlace(Loadout.ROTORS, together) ? target : Loadout.EMPTY;
        int fabricator = progress >= inPlace(Loadout.ROTORS + 1, together) ? target : Loadout.EMPTY;
        return new Loadout(rotors > 0 ? target : Loadout.EMPTY, fabricator, core, target, rotors);
    }

    /** The progress at which part {@code index} (rotors, core, head) sits in its place. */
    private static float inPlace(int index, boolean together) {
        return together
                ? FRAME_ALONE + ((index < Loadout.ROTORS ? 0 : 1) + CARRIED) * TOGETHER_STEP
                : at(index, CARRIED);
    }

    /** The progress at which part {@code index}, fitted alone, has come to {@code step}. */
    public static float at(int index, float step) {
        return BEGINS[index] + step * (ENDS[index] - BEGINS[index]);
    }

    /** Whether part {@code index} (rotors, core, head) sits in its place when they are fitted one at a time. */
    public static boolean inPlace(int index, float progress) {
        return progress >= inPlace(index, false);
    }

    /** The parts being fitted at {@code progress}: one at a time, or the rotors and then the rest {@code together}. */
    public static List<Fitting> fitting(float progress, boolean together) {
        if (progress < FRAME_ALONE || progress >= 1F) {
            return List.of();
        }
        if (!together) {
            for (int i = 0; i < STEPS; i++) {
                if (progress >= BEGINS[i] && progress < ENDS[i]) {
                    return List.of(part(i, (progress - BEGINS[i]) / (ENDS[i] - BEGINS[i])));
                }
            }
            return List.of();
        }
        float at = (progress - FRAME_ALONE) / TOGETHER_STEP;
        int index = Math.min((int) at, 1);
        float step = Math.min(1F, at - index);
        return index == 0
                ? List.of(part(0, step), part(1, step), part(2, step), part(3, step))
                : List.of(part(4, step), part(5, step));
    }

    private static Fitting part(int index, float step) {
        if (index < Loadout.ROTORS) {
            return new Fitting(PartSlot.ROTOR, index, step);
        }
        return new Fitting(index == Loadout.ROTORS ? PartSlot.CORE : PartSlot.FABRICATOR, -1, step);
    }

    /** Ticks the Advanced Assembler takes, with or without Hyper Assembly. */
    public static int advancedTicks(boolean hyper) {
        return hyper ? WrightsConfig.assemblerHyperTicks() : WrightsConfig.assemblerAdvancedTicks();
    }

    /** Ticks the Basic Assembler takes for a player with that research. */
    public static int ticks(Predicate<ResearchNode> done) {
        if (done.test(ResearchNode.ASSEMBLER_FAST_2)) {
            return WrightsConfig.assemblerFast2Ticks();
        }
        return done.test(ResearchNode.ASSEMBLER_FAST_1) ? WrightsConfig.assemblerFast1Ticks() : WrightsConfig.assemblerTicks();
    }

    /** The same for a batch of a material. */
    public static int materialTicks(Predicate<ResearchNode> done) {
        if (done.test(ResearchNode.ASSEMBLER_FAST_2)) {
            return WrightsConfig.assemblerMaterialFast2Ticks();
        }
        return done.test(ResearchNode.ASSEMBLER_FAST_1) ? WrightsConfig.assemblerMaterialFast1Ticks() : WrightsConfig.assemblerMaterialTicks();
    }
}
