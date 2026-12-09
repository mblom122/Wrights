package com.wrights.blueprint;

/**
 * Box maths for Mining mode. Plain ints only, so the client preview, the server check and the
 * tests all read the same numbers. A box is {@code {minX, minY, minZ, maxX, maxY, maxZ}}, both ends included.
 */
public final class MineBoxes {
    private MineBoxes() {
    }

    /**
     * Quarry: a width × height face centred on the aimed block, dug {@code depth} blocks into it.
     * {@code into}, {@code wide} and {@code tall} are unit steps along three different axes.
     * An even width or height puts the extra block on the positive side of its step.
     */
    public static int[] quarry(
            int x, int y, int z,
            int intoX, int intoY, int intoZ,
            int wideX, int wideY, int wideZ,
            int tallX, int tallY, int tallZ,
            int width, int height, int depth) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        int d = Math.max(1, depth);
        int wideFrom = -(w - 1) / 2;
        int wideTo = wideFrom + w - 1;
        int tallFrom = -(h - 1) / 2;
        int tallTo = tallFrom + h - 1;
        int ax = x + wideX * wideFrom + tallX * tallFrom;
        int ay = y + wideY * wideFrom + tallY * tallFrom;
        int az = z + wideZ * wideFrom + tallZ * tallFrom;
        int bx = x + wideX * wideTo + tallX * tallTo + intoX * (d - 1);
        int by = y + wideY * wideTo + tallY * tallTo + intoY * (d - 1);
        int bz = z + wideZ * wideTo + tallZ * tallTo + intoZ * (d - 1);
        return span(ax, ay, az, bx, by, bz);
    }

    /**
     * Dig with me: a tunnel that starts one block in front of the feet and runs {@code ahead} blocks forward.
     * Its floor is the feet level and it is centred sideways on the player. Forward is a horizontal unit step.
     */
    public static int[] dig(int feetX, int feetY, int feetZ, int forwardX, int forwardZ, int width, int height, int ahead) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        int a = Math.max(1, ahead);
        // Clockwise from forward, seen from above: the player's right.
        int sideX = -forwardZ;
        int sideZ = forwardX;
        int sideFrom = -(w - 1) / 2;
        int sideTo = sideFrom + w - 1;
        int ax = feetX + forwardX + sideX * sideFrom;
        int az = feetZ + forwardZ + sideZ * sideFrom;
        int bx = feetX + forwardX * a + sideX * sideTo;
        int bz = feetZ + forwardZ * a + sideZ * sideTo;
        return span(ax, feetY, az, bx, feetY + h - 1, bz);
    }

    /** Lowest Stairs headroom: with less, walking down a step bumps your head on the next one. */
    public static final int STAIRS_MIN_HEIGHT = 3;

    /**
     * Stairs: one box per step column, centred sideways on the player like the tunnel. Step {@code k}
     * (1 to {@code steps}) is {@code k} blocks in front of the feet, and its feet level is {@code k} lower
     * going down or {@code k} higher going up. Each column is cleared {@code height} blocks up from its
     * feet level, and the floor under it is left as the step. Going up, the column you stand in is also
     * cleared, so the first jump has headroom. Forward is a horizontal unit step.
     */
    public static java.util.List<int[]> stairs(
            int feetX, int feetY, int feetZ, int forwardX, int forwardZ, int width, int height, int steps, boolean up) {
        int w = Math.max(1, width);
        int h = Math.max(STAIRS_MIN_HEIGHT, height);
        int n = Math.max(1, steps);
        int sideX = -forwardZ;
        int sideZ = forwardX;
        int sideFrom = -(w - 1) / 2;
        int sideTo = sideFrom + w - 1;
        java.util.List<int[]> columns = new java.util.ArrayList<>(n + 1);
        for (int k = up ? 0 : 1; k <= n; k++) {
            int feet = feetY + (up ? k : -k);
            int ax = feetX + forwardX * k + sideX * sideFrom;
            int az = feetZ + forwardZ * k + sideZ * sideFrom;
            int bx = feetX + forwardX * k + sideX * sideTo;
            int bz = feetZ + forwardZ * k + sideZ * sideTo;
            columns.add(span(ax, feet, az, bx, feet + h - 1, bz));
        }
        return columns;
    }

    /** The smallest box that holds every box in the list, or null for an empty list. */
    public static int[] bounds(java.util.List<int[]> boxes) {
        int[] out = null;
        for (int[] box : boxes) {
            if (out == null) {
                out = box.clone();
                continue;
            }
            for (int i = 0; i < 3; i++) {
                out[i] = Math.min(out[i], box[i]);
                out[i + 3] = Math.max(out[i + 3], box[i + 3]);
            }
        }
        return out;
    }

    public static int[] span(int ax, int ay, int az, int bx, int by, int bz) {
        return new int[] {
                Math.min(ax, bx), Math.min(ay, by), Math.min(az, bz),
                Math.max(ax, bx), Math.max(ay, by), Math.max(az, bz)
        };
    }

    public static int sizeX(int[] box) {
        return box[3] - box[0] + 1;
    }

    public static int sizeY(int[] box) {
        return box[4] - box[1] + 1;
    }

    public static int sizeZ(int[] box) {
        return box[5] - box[2] + 1;
    }

    public static long volume(int[] box) {
        return (long) sizeX(box) * sizeY(box) * sizeZ(box);
    }

    /** True when no side is longer than {@code maxAxis} and the whole box holds at most {@code maxBlocks}. */
    public static boolean fits(int[] box, int maxAxis, int maxBlocks) {
        return sizeX(box) <= maxAxis && sizeY(box) <= maxAxis && sizeZ(box) <= maxAxis && volume(box) <= maxBlocks;
    }

    /** Squared distance from a point to the nearest block centre inside the box. 0 when the point is inside. */
    public static double distanceSqr(int[] box, double x, double y, double z) {
        double dx = gap(x, box[0] + 0.5D, box[3] + 0.5D);
        double dy = gap(y, box[1] + 0.5D, box[4] + 0.5D);
        double dz = gap(z, box[2] + 0.5D, box[5] + 0.5D);
        return dx * dx + dy * dy + dz * dz;
    }

    private static double gap(double value, double low, double high) {
        if (value < low) {
            return low - value;
        }
        return value > high ? value - high : 0.0D;
    }
}
