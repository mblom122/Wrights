package com.wrights.drone;

import org.jetbrains.annotations.Nullable;

/**
 * How a bench takes a finished wright up a tier. The old body comes off its inner frame in one piece, the core is swapped,
 * the new body goes on in three pieces and the rotors after it, and the wright is turned over to swap the Fabricator Head.
 */
public final class UpgradePlan {
    /** Parts are numbered as they are when a wright is built: four rotors, the core and the head; then the pieces of the body. */
    public static final int CORE = 4;
    public static final int HEAD = 5;
    public static final int LEFT = 6;
    public static final int RIGHT = 7;
    public static final int HOOD = 8;
    public static final int PARTS = 9;

    /** One after the other, with the share of the job at which each ends and the new part it fits, or -1. */
    public enum Step {
        BODY_OFF(0.14F, -1),
        CORE_OFF(0.2F, -1),
        CORE_ON(0.27F, CORE),
        LEFT_ON(0.35F, LEFT),
        RIGHT_ON(0.43F, RIGHT),
        HOOD_ON(0.51F, HOOD),
        ROTOR_1(0.5675F, 0),
        ROTOR_2(0.625F, 1),
        ROTOR_3(0.6825F, 2),
        ROTOR_4(0.74F, 3),
        TURN(0.81F, -1),
        HEAD_OFF(0.87F, -1),
        HEAD_ON(0.945F, HEAD),
        TURN_BACK(1F, -1);

        private static final Step[] ALL = values();
        private final float ends;
        private final int part;

        Step(float ends, int part) {
            this.ends = ends;
            this.part = part;
        }

        public float begins() {
            return ordinal() == 0 ? 0F : ALL[ordinal() - 1].ends;
        }

        public float ends() {
            return ends;
        }

        public int part() {
            return part;
        }

        public boolean takesOff() {
            return this == BODY_OFF || this == CORE_OFF || this == HEAD_OFF;
        }

        public boolean turns() {
            return this == TURN || this == TURN_BACK;
        }

        /** How far this step has come, 0 to 1. */
        public float done(float progress) {
            return Math.clamp((progress - begins()) / (ends - begins()), 0F, 1F);
        }
    }

    /** Within a step that takes something off: the arm has hold of it, it is over the place it goes to, and it is gone. */
    public static final float TAKEN = 0.34F;
    public static final float ACROSS = 0.74F;
    public static final float GONE = 0.92F;

    private UpgradePlan() {
    }

    public static Step step(float progress) {
        for (Step step : Step.ALL) {
            if (progress < step.ends) {
                return step;
            }
        }
        return Step.TURN_BACK;
    }

    /** Whether the old part that this step takes off has left the wright. */
    public static boolean taken(Step step, float progress) {
        return progress >= step.begins() + TAKEN * (step.ends - step.begins());
    }

    @Nullable
    private static Step fits(int part) {
        for (Step step : Step.ALL) {
            if (step.part == part) {
                return step;
            }
        }
        return null;
    }

    /** The progress at which new part {@code part} has come to {@code at} of its step. */
    public static float at(int part, float at) {
        Step step = fits(part);
        return step == null ? 1F : step.begins() + at * (step.ends - step.begins());
    }

    public static boolean inPlace(int part, float progress) {
        return progress >= at(part, AssemblyPlan.CARRIED);
    }

    /** On its feet until the head is due, and on its back while that is swapped. */
    public static AssemblyPlan.Turn turn(float progress) {
        AssemblyPlan.Turn back = AssemblyPlan.turning(Step.TURN_BACK.done(progress));
        return progress < Step.TURN_BACK.begins() ? AssemblyPlan.turning(Step.TURN.done(progress))
                : new AssemblyPlan.Turn(1F - back.over(), back.lift());
    }
}
