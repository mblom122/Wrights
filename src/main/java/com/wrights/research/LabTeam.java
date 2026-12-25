package com.wrights.research;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The labs of one player that are running now, and which project each has claimed a sample's place in. A lab
 * claims before it starts a sample, so the labs never start more samples than a project needs. Not saved: the
 * labs tell it themselves, each tick. One that stops telling is out of reach, and its claim is free again.
 */
public final class LabTeam {
    /** Ticks without a word before a lab counts as gone. */
    static final int SILENT = 20;
    /** What each lab adds, of what the one before it added. */
    private static final double NEXT = 0.8;
    /** What they come near to together, however many they are. */
    private static final double MOST = 5;

    /** What the labs stand still for. */
    public enum Wait {
        NOTHING, SAMPLES, AGE, LAB, POWER
    }

    private static final class Lab {
        private int highest;
        private int seen;
        private ResearchNode claim;
        /** What it would work on if it had power. It has no claim then, so labs with power can take the place. */
        private ResearchNode wants;
        /** Whether it has been without power so long that it stands still. */
        private boolean dark;
        /** How far its sample is, 0 to 1. */
        private double part;
    }

    private final Map<Object, Lab> labs = new HashMap<>();
    private final int[] claimed = new int[ResearchNode.count()];
    private int working;
    private int now = Integer.MIN_VALUE;

    /** How fast that many labs are together, as a number of single labs. Never more than five. */
    public static double total(int labs) {
        return MOST * (1 - Math.pow(NEXT, Math.max(0, labs)));
    }

    /** A lab says it is there. */
    void here(Object key, int highest, int tick) {
        if (tick != now) {
            now = tick;
            for (Iterator<Lab> all = labs.values().iterator(); all.hasNext();) {
                Lab lab = all.next();
                if (tick - lab.seen > SILENT || tick < lab.seen) {
                    free(lab);
                    all.remove();
                }
            }
        }
        Lab lab = labs.computeIfAbsent(key, any -> new Lab());
        lab.highest = highest;
        lab.seen = tick;
    }

    /** The lab is broken, unloaded or somebody else's now. */
    public void leave(Object key) {
        Lab lab = labs.remove(key);
        if (lab != null) {
            free(lab);
        }
    }

    private void free(Lab lab) {
        if (lab.claim != null) {
            claimed[lab.claim.ordinal()]--;
            working--;
            lab.claim = null;
            lab.part = 0;
        }
    }

    /** What this lab lacks only the power for, or null, and whether it stands still for it. */
    void wants(Object key, ResearchNode node, boolean dark, double part) {
        Lab lab = labs.get(key);
        if (lab != null) {
            lab.wants = node;
            lab.dark = dark;
            lab.part = node == null ? lab.part : part;
        }
    }

    /**
     * What the labs do about a project none of them has a claim in: POWER when one has all but power for it, NOTHING when that
     * one just waits a moment for a weak supply, and null when none is ready for it.
     */
    Wait power(ResearchNode node) {
        Wait wait = null;
        for (Lab lab : labs.values()) {
            if (lab.wants == node) {
                if (!lab.dark) {
                    return Wait.NOTHING;
                }
                wait = Wait.POWER;
            }
        }
        return wait;
    }

    /** What this lab has a claim in, or null. */
    public ResearchNode claim(Object key) {
        Lab lab = labs.get(key);
        return lab == null ? null : lab.claim;
    }

    /** Gives this lab a claim in that project and none in any other; null for none at all. */
    void claim(Object key, ResearchNode node) {
        Lab lab = labs.get(key);
        if (lab == null || lab.claim == node) {
            return;
        }
        free(lab);
        if (node != null) {
            lab.claim = node;
            claimed[node.ordinal()]++;
            working++;
        }
    }

    void part(Object key, double part) {
        Lab lab = labs.get(key);
        if (lab != null) {
            lab.part = part;
        }
    }

    /** Samples being worked into that project now. */
    public int claimed(ResearchNode node) {
        return node == null ? 0 : claimed[node.ordinal()];
    }

    /** How much of a sample all labs together have done of the ones they are on, for that project. One without power keeps what it did. */
    public double started(ResearchNode node) {
        double sum = 0;
        for (Lab lab : labs.values()) {
            sum += node != null && (lab.claim == node || lab.wants == node) ? lab.part : 0;
        }
        return sum;
    }

    /** Seconds until one of the labs is done with a sample for that project; 0 when none has one. */
    public int secondsLeft(ResearchNode node, int ticks) {
        double most = -1;
        for (Lab lab : labs.values()) {
            most = node != null && lab.claim == node ? Math.max(most, lab.part) : most;
        }
        return most < 0 ? 0 : (int) Math.ceil((1 - most) * ticks / pace() / 20);
    }

    /** Labs that are getting through a sample now. */
    public int working() {
        return working;
    }

    /** Labs a player is told are working: also one with a weak supply, that works only now and then. */
    public int shown() {
        int shown = working;
        for (Lab lab : labs.values()) {
            shown += lab.wants != null && !lab.dark ? 1 : 0;
        }
        return shown;
    }

    /** How fast each of them is, 1 for a lab on its own. */
    double pace() {
        return working == 0 ? 1 : total(working) / working;
    }

    /** Whether one of the labs can do projects of that age. */
    boolean reaches(int age) {
        for (Lab lab : labs.values()) {
            if (lab.highest >= age) {
                return true;
            }
        }
        return false;
    }
}
