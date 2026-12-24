package com.wrights.client;

import java.util.EnumSet;
import java.util.Set;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.wrights.drone.AssemblyPlan;

/**
 * What the Basic Assembler's arm does while it makes a part or material of {@code count} ingredients: it lays them on the clamps
 * one by one and welds each into the work, which grows until it is done. In the bench model's pixels with its front to the south.
 */
record BenchMake(int count, float progress) {
    /** Size of an ingredient, and how high its top is over what it lies on. */
    static final float SIZE = 2.1F;
    static final float THICK = 0.35F;
    /** Size of the finished work. */
    static final float WORK = 4.4F;
    /** Places for ingredients on the mat. More than that lie in two layers. */
    private static final int SPOTS = 6;
    /** The arm goes home when the last ingredient is on, in this share of the time for one. */
    private static final float LAST = 0.7F;
    private static final Vector3f MIDDLE = new Vector3f(8.0F, BenchLayout.CLAMPS, 8.5F);
    /** The hand solders just beside the ingredient, on the arm's side. */
    private static final Vector3f GRIP = new Vector3f(MIDDLE).add(0.0F, THICK, 0.0F);
    private static final Vector3f SOLDER = new Vector3f(0.0F, 0.0F, 1.4F).rotateY(BenchLayout.YAW).add(GRIP);
    /** Its movement is that of a part the arm fetches from the far spots, or from the near ones. */
    private static final int NEAR = 2;

    /** The share of the job at which an ingredient has come to {@code step}. */
    float at(int ingredient, float step) {
        return (ingredient + step) / (count + LAST);
    }

    /** The ingredient it is on, or {@link #count} when all are in. */
    int now() {
        return Math.min(count, (int) (progress * (count + LAST)));
    }

    float step() {
        float step = progress * (count + LAST) - now();
        return now() < count ? step : Math.min(1.0F, step / LAST);
    }

    private int spot(int ingredient) {
        return ingredient < over() ? ingredient : ingredient - over();
    }

    /** How many lie on top of another. They are fetched first. */
    private int over() {
        return Math.max(0, count - SPOTS);
    }

    /** Where the top of an ingredient is before it is fetched. */
    Vector3f lying(int ingredient) {
        return BenchArm.spot(spot(ingredient)).add(0.0F, ingredient < over() ? 2.0F * THICK : THICK, 0.0F);
    }

    /** Where the top of an ingredient is now, or null when it is part of the work. */
    @Nullable
    Vector3f ingredient(int ingredient) {
        int now = now();
        if (ingredient < now || ingredient == now && step() >= AssemblyPlan.SOLDERED) {
            return null;
        }
        if (ingredient > now || step() < AssemblyPlan.FETCHED) {
            return lying(ingredient);
        }
        return step() < AssemblyPlan.CARRIED ? BenchArm.point(tip()) : new Vector3f(GRIP);
    }

    /** How big an ingredient is now: it shrinks into the work while it is welded. */
    float size(int ingredient) {
        return ingredient == now() ? SIZE * (1.0F - welded()) : SIZE;
    }

    /** How far the ingredient it is on is welded in, 0 to 1. */
    private float welded() {
        return now() >= count ? 0.0F : Math.clamp((step() - BenchArm.SOLDERING) / (AssemblyPlan.SOLDERED - BenchArm.SOLDERING), 0.0F, 1.0F);
    }

    /** How big the work is now, 0 before anything is welded. */
    float work() {
        return WORK * (now() + welded()) / count;
    }

    static Vector3f middle() {
        return new Vector3f(MIDDLE);
    }

    float[] tip() {
        int now = now();
        float[] from = now == 0 ? null : BenchArm.leaves(0, GRIP, SOLDER);
        return now < count ? BenchArm.tip(Math.min(spot(now), NEAR), step(), lying(now), GRIP, SOLDER, from) : BenchArm.homeTip(step(), from);
    }

    float solderBegins(int ingredient) {
        return at(ingredient, BenchArm.SOLDERING);
    }

    float solderEnds(int ingredient) {
        return at(ingredient, AssemblyPlan.SOLDERED);
    }

    static Vector3f solder() {
        return new Vector3f(SOLDER);
    }

    boolean soldering() {
        return now() < count && progress >= solderBegins(now()) && progress < solderEnds(now());
    }

    /** What is heard between two points of the work, each kind at most once. */
    Set<BenchCues.Cue> cues(float before) {
        Set<BenchCues.Cue> cues = EnumSet.noneOf(BenchCues.Cue.class);
        for (int i = 0; i < count; i++) {
            BenchCues.add(cues, BenchCues.Cue.ARM, at(i, 0.0F), before, progress);
            BenchCues.add(cues, BenchCues.Cue.ARM, at(i, AssemblyPlan.FETCHED), before, progress);
            BenchCues.add(cues, BenchCues.Cue.ATTACH, at(i, AssemblyPlan.CARRIED), before, progress);
            BenchCues.add(cues, BenchCues.Cue.SOLDER, solderBegins(i), before, progress);
        }
        return cues;
    }
}
