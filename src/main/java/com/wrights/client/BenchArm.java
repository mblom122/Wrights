package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.UpgradePlan;

/**
 * How the Basic Assembler's arm moves, in the bench model's pixels with its front to the south. The arm fetches the
 * parts one by one from where they lie on the bench, holds each at its grip point all the way, and solders it on.
 * A tip is {x, y, z, pitch of the hand}.
 */
final class BenchArm {
    /** Parts in the order they are fitted: four rotors, the Power Core and the Fabricator Head. */
    static final int PARTS = 6;
    static final int CORE = 4;
    static final int FABRICATOR = 5;

    /** Top of the mat the parts lie on. */
    static final float MAT = 9.68F;
    private static final float[][] SPOTS = {{14.4F, 12.6F}, {12.2F, 12.6F}, {14.4F, 10.3F}, {12.3F, 10.3F}, {14.2F, 7.9F}, {12.3F, 7.9F}};

    /** The shoulder, the lengths of the arm's links and hand, and the angles the model is built with. */
    static final Vector3f SHOULDER = new Vector3f(13.5F, 11.75F, 3.25F);
    private static final float LINK = 4.75F;
    private static final float HAND = 1.395F;
    private static final float REST_YAW = -37.8283F;
    private static final float REST_UPPER = 16.4525F;
    private static final float REST_FORE = 105.3826F;
    private static final float REST_HAND = 48.1649F;

    /** Hand straight down. */
    private static final float DOWN = 180F;
    /** Hand straight out, as it holds the wright to turn it. */
    private static final float LEVEL = 90F;
    /** How far behind its grip, and over it, the hand comes in to turn the wright. */
    private static final float TURN_CLEAR = 1.3F;
    private static final float TURN_ABOVE = 1.6F;
    /** Where the arm waits, beside the bench's own back corner and clear of a wright that is being turned over. */
    private static final float[] HOME = {14.3F, 14.6F, 6.3F, 170F};
    /** How high a rotor and the other parts are carried over their place, and how far a rotor is lifted off the bench. */
    private static final float ROTOR_CLEAR = 1.4F;
    private static final float PART_CLEAR = 1.9F;
    /** The parts from this one on lie close to the wright and go straight up over it first; the others are too far out for that. */
    private static final int NEAR = 2;
    private static final float ROTOR_LIFT = 1.7F;
    /** When the hand has moved from the grip point to where it solders, for a part soldered beside that. */
    static final float SOLDERING = 0.75F;
    /** How far the hand moves about while it solders. */
    private static final float SOLDER_SWAY = 0.12F;

    private BenchArm() {
    }

    /** Where a part lies on the bench before it is fetched. */
    static Vector3f spot(int part) {
        return new Vector3f(SPOTS[part][0], MAT, SPOTS[part][1]);
    }

    static float[] home() {
        return HOME.clone();
    }

    static Vector3f point(float[] tip) {
        return new Vector3f(tip[0], tip[1], tip[2]);
    }

    /**
     * The tip of the arm during a part's step.
     *
     * @param lying the part's grip point where it lies on the bench
     * @param grip the part's grip point in its place on the wright
     * @param solder where it is soldered on; the hand lets go and moves there when that is not the grip point
     * @param from where the arm was after the part before ({@link #leaves}), or null for {@link #home}
     */
    static float[] tip(int part, float step, Vector3f lying, Vector3f grip, Vector3f solder, @Nullable float[] from) {
        List<float[]> keys = new ArrayList<>();
        float over = grip.y + (part < CORE ? ROTOR_CLEAR : PART_CLEAR);
        float lift = part < NEAR ? lying.y + ROTOR_LIFT : over;
        key(keys, 0F, from == null ? HOME : from);
        key(keys, 0.15F, lying.x, lift, lying.z, DOWN);
        key(keys, AssemblyPlan.FETCHED, lying.x, lying.y, lying.z, DOWN);
        key(keys, 0.32F, lying.x, lift, lying.z, DOWN);
        key(keys, 0.5F, grip.x, over, grip.z, DOWN);
        key(keys, AssemblyPlan.CARRIED, grip.x, grip.y, grip.z, DOWN);
        boolean moves = solder.distance(grip) > 0.01F;
        if (moves) {
            key(keys, 0.66F, grip.x, grip.y + 0.4F, grip.z, DOWN);
            key(keys, 0.7F, solder.x, grip.y + 0.4F, solder.z, DOWN);
            key(keys, SOLDERING, solder.x, solder.y, solder.z, DOWN);
        }
        key(keys, AssemblyPlan.SOLDERED, solder.x, solder.y, solder.z, DOWN);
        key(keys, 1F, leaves(part, grip, solder));

        float[] tip = between(keys, step);
        float begun = moves ? SOLDERING : AssemblyPlan.CARRIED;
        if (step > begun && step < AssemblyPlan.SOLDERED) {
            float t = (step - begun) / (AssemblyPlan.SOLDERED - begun);
            float sway = SOLDER_SWAY * (float) Math.sin(Math.PI * t);
            tip[0] += sway * (float) Math.sin(t * 18F);
            tip[2] += sway * (float) Math.cos(t * 13F);
        }
        return tip;
    }

    /**
     * The tip of the arm while it turns the wright: down behind it, level in between its rear rotors, and out the same way.
     *
     * @param grip where it holds the wright now
     * @param from where the arm was after the part before; it ends at {@link #home}
     */
    static float[] turnTip(float step, Vector3f grip, float[] from) {
        if (step >= AssemblyPlan.GRIPPED && step <= AssemblyPlan.RELEASED) {
            return new float[] {grip.x, grip.y, grip.z, LEVEL};
        }
        float in = step < AssemblyPlan.GRIPPED ? step / AssemblyPlan.GRIPPED : (1F - step) / (1F - AssemblyPlan.RELEASED);
        Vector3f back = new Vector3f(SHOULDER.x - grip.x, 0F, SHOULDER.z - grip.z).normalize(TURN_CLEAR).add(grip);
        List<float[]> keys = new ArrayList<>();
        key(keys, 0F, step < AssemblyPlan.GRIPPED ? from : HOME);
        key(keys, 0.45F, back.x, back.y + TURN_ABOVE, back.z, LEVEL);
        key(keys, 0.7F, back.x, back.y, back.z, LEVEL);
        key(keys, 1F, grip.x, grip.y, grip.z, LEVEL);
        return between(keys, in);
    }

    /** The tip of the arm on its way back to {@link #home}. */
    static float[] homeTip(float step, float[] from) {
        List<float[]> keys = new ArrayList<>();
        key(keys, 0F, from);
        key(keys, 1F, HOME);
        return between(keys, step);
    }

    /** How high an old part is carried off the wright, and over the place where it is put away. */
    private static final float OFF_HIGH = 16.4F;
    private static final float OFF_ACROSS = 14.6F;

    /**
     * The tip of the arm while it takes an old part off: straight up from the wright, across, and down into the bench.
     *
     * @param grip where the hand takes hold of it on the wright
     * @param drop where it ends
     * @param from where the arm was after the step before
     */
    static float[] offTip(float step, Vector3f grip, Vector3f drop, float[] from) {
        List<float[]> keys = new ArrayList<>();
        key(keys, 0F, from);
        key(keys, 0.2F, grip.x, grip.y + PART_CLEAR, grip.z, DOWN);
        key(keys, UpgradePlan.TAKEN, grip.x, grip.y, grip.z, DOWN);
        key(keys, 0.52F, grip.x, OFF_HIGH, grip.z, DOWN);
        key(keys, UpgradePlan.ACROSS, drop.x, OFF_ACROSS, drop.z, DOWN);
        key(keys, UpgradePlan.GONE, drop.x, drop.y, drop.z, DOWN);
        key(keys, 1F, offLeaves(drop));
        return between(keys, step);
    }

    /** Where the arm is when an old part has been put away. */
    static float[] offLeaves(Vector3f drop) {
        return new float[] {drop.x, drop.y + ROTOR_LIFT, drop.z, DOWN};
    }

    /** Which way a point is from the shoulder, in radians round the vertical. */
    static float bearing(Vector3f point) {
        return (float) Math.atan2(point.x - SHOULDER.x, point.z - SHOULDER.z);
    }

    /** Where the arm is when a part is soldered on: over the place where it did that. */
    static float[] leaves(int part, Vector3f grip, Vector3f solder) {
        return new float[] {solder.x, grip.y + (part < CORE ? ROTOR_CLEAR : PART_CLEAR), solder.z, DOWN};
    }

    private static void key(List<float[]> keys, float time, float[] tip) {
        key(keys, time, tip[0], tip[1], tip[2], tip[3]);
    }

    /** Kept as the turn about the shoulder and the distance from it, so the arm swings round instead of through itself. */
    private static void key(List<float[]> keys, float time, float x, float y, float z, float pitch) {
        float dx = x - SHOULDER.x;
        float dz = z - SHOULDER.z;
        keys.add(new float[] {time, (float) Math.atan2(dx, dz), (float) Math.hypot(dx, dz), y, pitch});
    }

    private static float[] between(List<float[]> keys, float time) {
        int i = 0;
        while (i < keys.size() - 2 && time >= keys.get(i + 1)[0]) {
            i++;
        }
        float[] a = keys.get(i);
        float[] b = keys.get(i + 1);
        float t = Math.clamp((time - a[0]) / (b[0] - a[0]), 0F, 1F);
        // On its way across the bench it goes up first and down last.
        float height = Math.abs(b[1] - a[1]) + Math.abs(b[2] - a[2]) < 0.01F ? t : b[3] > a[3] ? t * 3F : t * 3F - 2F;
        float[] at = new float[5];
        for (int c = 1; c < 5; c++) {
            at[c] = a[c] + (b[c] - a[c]) * ease(c == 3 ? height : t);
        }
        return new float[] {SHOULDER.x + at[2] * (float) Math.sin(at[1]), at[3], SHOULDER.z + at[2] * (float) Math.cos(at[1]), at[4]};
    }

    private static float ease(float t) {
        float at = Math.clamp(t, 0F, 1F);
        return at * at * (3F - 2F * at);
    }

    /** Joint angles that put the arm at {@code tip}: {yaw, upper, fore, hand}. The hand tilts outwards when it is too far to point down. */
    static float[] angles(float[] tip) {
        Vector3f target = point(tip);
        float yaw = ArmReach.solve(SHOULDER, target, LINK, LINK)[0];
        float pitch = tip[3];
        Vector3f wrist = ArmReach.along(new Vector3f(target), yaw, pitch, -HAND);
        while (wrist.distance(SHOULDER) > 2F * LINK * 0.99F && pitch > 60F) {
            pitch -= 0.5F;
            wrist = ArmReach.along(new Vector3f(target), yaw, pitch, -HAND);
        }
        float[] arm = ArmReach.solve(SHOULDER, wrist, LINK, LINK);
        return new float[] {yaw, arm[1], arm[2], pitch};
    }

    /** The shoulder, the elbow, the wrist and the tip at those joint angles. */
    static Vector3f[] joints(float[] angles) {
        Vector3f elbow = ArmReach.along(new Vector3f(SHOULDER), angles[0], angles[1], LINK);
        Vector3f wrist = ArmReach.along(new Vector3f(elbow), angles[0], angles[2], LINK);
        return new Vector3f[] {new Vector3f(SHOULDER), elbow, wrist, reached(angles)};
    }

    /** Where those joint angles really put the tip. */
    static Vector3f reached(float[] angles) {
        return ArmReach.along(ArmReach.end(SHOULDER, angles, LINK, LINK), angles[0], angles[3], HAND);
    }

    /** What to add to the hand's resting bone when it also is rolled {@code roll} degrees round its own length: {x, y, z}. */
    static float[] rolled(float turn, float roll) {
        Vector3f euler = new Matrix3f().rotateX((float) Math.toRadians(REST_HAND + turn)).rotateY((float) Math.toRadians(roll))
                .getEulerAnglesZYX(new Vector3f());
        return new float[] {(float) Math.toDegrees(euler.x) - REST_HAND, (float) Math.toDegrees(euler.y), (float) Math.toDegrees(euler.z)};
    }

    /** What to add to the model's resting bones, {@code weight} of the way to {@code angles}: {yaw, upper, fore, hand}. */
    static float[] turns(float[] angles, float weight) {
        return new float[] {(angles[0] - REST_YAW) * weight, (angles[1] - REST_UPPER) * weight,
                (angles[2] - angles[1] - REST_FORE) * weight, (angles[3] - angles[2] - REST_HAND) * weight};
    }
}
