package com.wrights.block;

import com.wrights.research.ResearchNode;

/** The hologram over a lab, fading in, out and from one project over to the next. Times are game ticks. */
public final class LabHologram {
    /** How long a fade takes. */
    public static final float TICKS = 10.0F;
    private static final double LONG_AGO = -1000.0D;

    private ResearchNode project;
    private ResearchNode leaving;
    private float from = 1.0F;
    private float leavingFrom;
    private double changed = LONG_AGO;

    /** The project the hologram shows or is fading to; null when the lab is not working. */
    public ResearchNode project() {
        return project;
    }

    /** The project it is fading away from, or null. */
    public ResearchNode leaving() {
        return leaving;
    }

    /** Shows it at once, for a lab that comes into view. */
    public void start(ResearchNode project) {
        this.project = project;
        leaving = null;
        from = 1.0F;
        leavingFrom = 0.0F;
        changed = LONG_AGO;
    }

    /** Fades over to {@code next}, or out when it is null. */
    public void show(ResearchNode next, double now) {
        if (next == project) {
            return;
        }
        // One that comes back while it still fades goes on from where it is.
        float back = next != null && next == leaving ? leavingStrength(now) : 0.0F;
        leavingFrom = strength(now);
        leaving = project;
        project = next;
        from = back;
        changed = now;
    }

    /** How clearly the project shows, 0 to 1. */
    public float strength(double now) {
        return project == null ? 0.0F : from + (1.0F - from) * eased(now);
    }

    /** How clearly the one it is fading away from still shows. */
    public float leavingStrength(double now) {
        return leaving == null ? 0.0F : leavingFrom * (1.0F - eased(now));
    }

    /** How bright the projector's own light is: it stays on from one project to the next. */
    public float light(double now) {
        return Math.min(1.0F, strength(now) + leavingStrength(now));
    }

    private float eased(double now) {
        float t = (float) Math.clamp((now - changed) / TICKS, 0.0D, 1.0D);
        return t * t * (3.0F - 2.0F * t);
    }
}
