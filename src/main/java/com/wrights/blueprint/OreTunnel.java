package com.wrights.blueprint;

import java.util.ArrayList;
import java.util.List;

/**
 * A tunnel a player can walk: one block wide, two high, never steeper than a staircase.
 * Plain integer maths with no game classes, so it can be tested on its own.
 */
public final class OreTunnel {
    private OreTunnel() {
    }

    /**
     * Where the player's feet go, from the start to the target, both included. Each step moves one
     * block along X or Z and at most one block up or down. A target that is steeper than a staircase
     * gets a 2 x 2 spiral stair at the start to make up the height.
     * Returns at most {@code maxSteps} steps, so a far target gives a tunnel that stops short.
     */
    public static List<int[]> steps(int fromX, int fromY, int fromZ, int toX, int toY, int toZ, int maxSteps) {
        List<int[]> steps = new ArrayList<>();
        if (maxSteps <= 0) {
            return steps;
        }
        int x = fromX;
        int y = fromY;
        int z = fromZ;
        steps.add(new int[] { x, y, z });
        int rise = Integer.signum(toY - fromY);
        int height = Math.abs(toY - fromY);
        int turnX = toX >= fromX ? 1 : -1;
        int turnZ = toZ >= fromZ ? 1 : -1;
        // Corners of the spiral stair, walked in order. It leans toward the target.
        int[][] corners = { { 0, 0 }, { turnX, 0 }, { turnX, turnZ }, { 0, turnZ } };
        // Spiral only as far as needed: stop as soon as the rest can be done as a plain staircase.
        int spiral = 0;
        while (spiral < height) {
            int[] corner = corners[spiral % 4];
            int flat = Math.abs(toX - (fromX + corner[0])) + Math.abs(toZ - (fromZ + corner[1]));
            if (height - spiral <= flat) {
                break;
            }
            spiral++;
        }
        for (int i = 1; i <= spiral && steps.size() < maxSteps; i++) {
            int[] corner = corners[i % 4];
            x = fromX + corner[0];
            z = fromZ + corner[1];
            y += rise;
            steps.add(new int[] { x, y, z });
        }
        int flat = Math.abs(toX - x) + Math.abs(toZ - z);
        int climb = Math.abs(toY - y);
        int baseY = y;
        for (int i = 1; i <= flat && steps.size() < maxSteps; i++) {
            int leftX = Math.abs(toX - x);
            int leftZ = Math.abs(toZ - z);
            if (leftX >= leftZ) {
                x += Integer.signum(toX - x);
            } else {
                z += Integer.signum(toZ - z);
            }
            // Spread the climb over the whole walk, so the floor slopes instead of dropping at one end.
            y = baseY + rise * (climb * i / flat);
            steps.add(new int[] { x, y, z });
        }
        return steps;
    }

    /**
     * The blocks to clear for those steps: feet and head on every step, plus the headroom a
     * player needs where the floor goes up or down. Cells may repeat where the tunnel turns back on itself.
     */
    public static List<int[]> cells(List<int[]> steps) {
        List<int[]> cells = new ArrayList<>();
        if (steps == null) {
            return cells;
        }
        for (int i = 0; i < steps.size(); i++) {
            int[] at = steps.get(i);
            int top = at[1];
            if (i > 0) {
                top = Math.max(top, steps.get(i - 1)[1]);
            }
            if (i + 1 < steps.size()) {
                top = Math.max(top, steps.get(i + 1)[1]);
            }
            for (int y = at[1]; y <= top + 1; y++) {
                cells.add(new int[] { at[0], y, at[2] });
            }
        }
        return cells;
    }
}
