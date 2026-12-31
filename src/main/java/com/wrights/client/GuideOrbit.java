package com.wrights.client;

import com.wrights.client.QuickEditLayout.Area;

/** Orthographic orbit, also used to pick the nearest visible station after a turn. */
final class GuideOrbit {
    static final Area VIEW = new Area(25, 39, 299, 115);
    static final float CX = 174, CY = 97;
    float yaw, pitch, zoom;
    private double startX, startY;
    private float startYaw, startPitch;
    private boolean pressed, moved;

    GuideOrbit() { reset(); }

    void reset() {
        yaw = -15;
        pitch = 19;
        zoom = 1;
        pressed = false;
    }

    void drag(double x, double y, boolean start) {
        if (start) {
            startX = x;
            startY = y;
            startYaw = yaw;
            startPitch = pitch;
            pressed = true;
            moved = false;
        } else if (pressed && (moved || Math.hypot(x - startX, y - startY) > 2)) {
            moved = true;
            yaw = (startYaw + (float) (x - startX) * 1.4F) % 360;
            pitch = Math.clamp(startPitch + (float) (y - startY), 5F, 82F);
        }
    }

    boolean scroll(double x, double y, double delta) {
        if (!VIEW.has(x, y)) return false;
        zoom = Math.clamp(zoom * (float) Math.pow(1.12, delta), 0.65F, 2.4F);
        return true;
    }

    float scale() {
        double a = Math.toRadians(yaw);
        double b = Math.toRadians(pitch);
        double depth = 4.5 * Math.abs(Math.sin(a)) + 1.5 * Math.abs(Math.cos(a));
        return (float) Math.min(30, 59 / (1.5 * Math.cos(b) + depth * Math.sin(b))) * zoom;
    }

    int release(double x, double y) {
        if (!pressed) return -1;
        pressed = false;
        if (moved || !VIEW.has(x, y) || Math.hypot(x - startX, y - startY) > 2) return -1;
        return pick(x, y);
    }

    int pick(double x, double y) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        double best = 1;
        int hit = -1;
        for (int i = 0; i < 3; i++) {
            double dx = (i - 1) * 3;
            double dz = -dx * Math.sin(a);
            double u = (x - CX) / scale() - dx * Math.cos(a);
            double v = (y - CY) / scale() - 0.45 * Math.cos(b) - dz * Math.sin(b);
            double distance = u * u + v * v * 0.7;
            if (distance < best) {
                hit = i;
                best = distance;
            }
        }
        return hit;
    }
}

