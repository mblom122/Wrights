package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.UpgradePlan;

/**
 * What the Basic Assembler is doing at one moment, for its renderer: building a wright of the {@code tier} up from its
 * chassis, or taking a finished one up to it from {@code old} (0 when it builds).
 */
record BenchJob(int old, int tier, float progress) {
    boolean upgrades() {
        return old > 0;
    }

    /** New parts it fits, numbered as in {@link UpgradePlan}. */
    int parts() {
        return upgrades() ? UpgradePlan.PARTS : BenchArm.PARTS;
    }

    /** Where a part goes; null until resources load. */
    @Nullable
    static BenchLayout.Place place(int part, int tier) {
        return part < BenchArm.PARTS ? BenchLayout.place(part, tier) : BenchUpgrade.place(part, tier);
    }

    /** The part being fitted, or -1. */
    int now() {
        if (upgrades()) {
            return progress < 1.0F ? UpgradePlan.step(progress).part() : -1;
        }
        var fitting = AssemblyPlan.fitting(progress, false);
        return fitting.isEmpty() ? -1 : BenchLayout.index(fitting.getFirst());
    }

    /** How far {@link #now} has come, 0 to 1. */
    float step() {
        if (upgrades()) {
            return UpgradePlan.step(progress).done(progress);
        }
        var fitting = AssemblyPlan.fitting(progress, false);
        return fitting.isEmpty() ? 0.0F : fitting.getFirst().step();
    }

    boolean inPlace(int part) {
        return upgrades() ? UpgradePlan.inPlace(part, progress) : AssemblyPlan.inPlace(part, progress);
    }

    AssemblyPlan.Turn turn() {
        return upgrades() ? UpgradePlan.turn(progress) : AssemblyPlan.turn(progress);
    }

    float[] tip() {
        return upgrades() ? BenchUpgrade.tipAt(progress, old, tier) : BenchLayout.tipAt(progress, tier);
    }

    float roll() {
        return upgrades() ? BenchUpgrade.roll(progress) : BenchLayout.roll(progress);
    }

    /** Whether the arm has anything to do right now. */
    boolean busy() {
        return upgrades() || now() >= 0 || AssemblyPlan.turnStep(progress) >= 0.0F;
    }

    /** The share of the job at which a part has come to {@code step}. */
    float at(int part, float step) {
        return upgrades() ? UpgradePlan.at(part, step) : AssemblyPlan.at(part, step);
    }

    /** The shares of the job between which a part is soldered on. */
    float solderBegins(int part) {
        return at(part, part < BenchArm.CORE ? AssemblyPlan.CARRIED : BenchArm.SOLDERING);
    }

    float solderEnds(int part) {
        return at(part, AssemblyPlan.SOLDERED);
    }

    boolean soldering() {
        int part = now();
        return part >= 0 && progress >= solderBegins(part) && progress < solderEnds(part);
    }
}
