package com.wrights.client;

import java.util.List;

import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * One of the Advanced Assembler's four arms, in the model's pixels with its front to the south. A tip is
 * {x, y, z, pitch of the hand, twist}: the hand's pitch is 180 straight down and 90 level, and the twist is how far to the
 * side of the arm it points. Angles are degrees.
 */
record CellArm(String bone, Vector3f shoulder, float hand, float restYaw, float restUpper, float restFore, float restHand) {
    static final float LINK = 5.2F;
    static final float DOWN = 180.0F;
    static final float LEVEL = 90.0F;

    /** Numbered from 0. The first and the third have grippers, the other two soldering tips. Angles as the model is built. */
    static final List<CellArm> ARMS = List.of(
            new CellArm("arm_1", new Vector3f(2.8F, 8.0F, 13.1F), 1.05F, 133.4926F, -27.8951F, 107.8812F, 90.0139F),
            new CellArm("arm_2", new Vector3f(12.9F, 8.0F, 9.5F), 1.5F, -82.5686F, -33.1761F, 129.8281F, 73.348F),
            new CellArm("arm_3", new Vector3f(13.3F, 8.0F, 3.0F), 1.05F, -39.1737F, -18.5259F, 99.4589F, 89.067F),
            new CellArm("arm_4", new Vector3f(2.5F, 8.0F, 4.2F), 1.5F, 46.8476F, -6.825F, 112.594F, 64.231F));

    /** Where an arm with nothing to do holds its tip: over its own foot, a little towards the middle of the block. */
    private static final float WAIT = 0.95F;
    private static final float WAIT_Y = 14.0F;

    float[] waiting() {
        return new float[] {8.0F + (shoulder.x - 8.0F) * WAIT, WAIT_Y, 8.0F + (shoulder.z - 8.0F) * WAIT, DOWN, 0.0F};
    }

    /** Which way a point is from the shoulder. */
    float bearing(float x, float z) {
        return (float) Math.toDegrees(Math.atan2(x - shoulder.x, z - shoulder.z));
    }

    static Vector3f point(float[] tip) {
        return new Vector3f(tip[0], tip[1], tip[2]);
    }

    /** {yaw, upper, fore, yaw of the hand, pitch of the hand}. The hand tilts outwards when it is too far to reach otherwise. */
    float[] angles(float[] tip) {
        float yaw = bearing(tip[0], tip[2]) + tip[4];
        float pitch = tip[3];
        Vector3f wrist = ArmReach.along(point(tip), yaw, pitch, -hand);
        while (wrist.distance(shoulder) > 2.0F * LINK * 0.99F && pitch > 60.0F) {
            pitch -= 0.5F;
            wrist = ArmReach.along(point(tip), yaw, pitch, -hand);
        }
        float[] arm = ArmReach.solve(shoulder, wrist, LINK, LINK);
        return new float[] {arm[0], arm[1], arm[2], yaw, pitch};
    }

    /** The shoulder, the elbow, the wrist and the tip at those joint angles. */
    Vector3f[] joints(float[] angles) {
        Vector3f elbow = ArmReach.along(new Vector3f(shoulder), angles[0], angles[1], LINK);
        Vector3f wrist = ArmReach.along(new Vector3f(elbow), angles[0], angles[2], LINK);
        return new Vector3f[] {new Vector3f(shoulder), elbow, wrist, ArmReach.along(new Vector3f(wrist), angles[3], angles[4], hand)};
    }

    /** How the hand is held in the block, with its length along y. */
    static Matrix3f held(float[] angles, float roll) {
        return new Matrix3f().rotateY(rad(angles[3])).rotateX(rad(angles[4])).rotateY(rad(roll));
    }

    /**
     * What to add to the model's resting bones, {@code weight} of the way to those angles, with the hand rolled round its own
     * length: {yaw, upper, fore, hand x, hand y, hand z}.
     */
    float[] turns(float[] angles, float roll, float weight) {
        Vector3f wrist = new Matrix3f().rotateX(-rad(angles[2])).rotateY(-rad(angles[0])).mul(held(angles, roll)).getEulerAnglesZYX(new Vector3f());
        return new float[] {near(angles[0] - restYaw) * weight, (angles[1] - restUpper) * weight, (angles[2] - angles[1] - restFore) * weight,
                near((float) Math.toDegrees(wrist.x) - restHand) * weight, (float) Math.toDegrees(wrist.y) * weight, (float) Math.toDegrees(wrist.z) * weight};
    }

    /** The same way round, by the shortest turn. */
    static float near(float degrees) {
        return degrees - 360.0F * Math.round(degrees / 360.0F);
    }

    private static float rad(float degrees) {
        return (float) Math.toRadians(degrees);
    }
}
