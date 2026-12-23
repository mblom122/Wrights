package com.wrights.client;

import org.joml.Vector3f;

/** Joint angles for a two-link robot arm that turns on its base. Angles are degrees; pitch is 0 straight up, 90 straight out. */
final class ArmReach {
    private ArmReach() {
    }

    /**
     * The turn of the base and the pitch of each link that put the end of the arm at {@code target}, elbow up.
     * Out of reach, the arm points straight at it.
     *
     * @return {yaw, upper pitch, fore pitch}
     */
    static float[] solve(Vector3f base, Vector3f target, float upper, float fore) {
        double dx = target.x - base.x;
        double dz = target.z - base.z;
        double out = Math.hypot(dx, dz);
        double up = target.y - base.y;
        double distance = Math.clamp(Math.hypot(out, up), Math.abs(upper - fore) + 1.0E-3, upper + fore - 1.0E-4);
        double toTarget = Math.atan2(out, up);
        double shoulder = Math.acos(cosine(distance, upper, fore));
        double wrist = Math.acos(cosine(distance, fore, upper));
        return new float[] {out < 1.0E-5 ? 0F : (float) Math.toDegrees(Math.atan2(dx, dz)),
                (float) Math.toDegrees(toTarget - shoulder), (float) Math.toDegrees(toTarget + wrist)};
    }

    private static double cosine(double distance, double near, double far) {
        return Math.clamp((distance * distance + near * near - far * far) / (2 * distance * near), -1.0, 1.0);
    }

    /** Where the end of the arm is with those {@code angles}. */
    static Vector3f end(Vector3f base, float[] angles, float upper, float fore) {
        return along(along(new Vector3f(base), angles[0], angles[1], upper), angles[0], angles[2], fore);
    }

    /** {@code from} moved {@code length} in the direction of a link. */
    static Vector3f along(Vector3f from, float yaw, float pitch, float length) {
        double out = Math.sin(Math.toRadians(pitch)) * length;
        return from.add((float) (out * Math.sin(Math.toRadians(yaw))), (float) (Math.cos(Math.toRadians(pitch)) * length),
                (float) (out * Math.cos(Math.toRadians(yaw))));
    }
}
