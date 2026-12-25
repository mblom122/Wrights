package com.wrights.research;

import java.util.function.ToIntFunction;

/**
 * What one lab does with its samples. It takes a sample out when it has claimed a place for it in a project, and works it
 * in. When that project is stopped or done some other way, the sample goes on into the next project it is good enough
 * for, or back where it came from. It pays for each tick it works; without power it stands still, keeps its sample and lets go
 * of its claim, so the labs with power can go on. No sample is ever lost. No game classes, so it can be tested on its own.
 */
public final class LabWork {
    /** The lab's samples that are not started. */
    public interface Samples {
        int count(int age);

        void take(int age);

        /** False when there is no room for it now. */
        boolean giveBack(int age);
    }

    /** The power the lab has. */
    public interface Power {
        /** Uses what one tick on a project of that age takes, or only looks whether it could. False, and nothing used, when there is less. */
        boolean pay(int age, boolean simulate);
    }

    /** Close enough to the end of a sample, as the time is added up in parts. */
    private static final double HAIR = 1e-6;

    /** Ticks without power before it counts as standing still. A weak supply that pays now and then still works. */
    private static final int DRY = 40;

    /** The age of the sample it is working on, 0 without one. */
    private int started;
    /** Ticks put into a sample of each age. What was put into one that went back counts for the next. */
    private final double[] spent = new double[Ages.LAST + 1];
    /** The project it lacks only the power for. */
    private ResearchNode wants;
    /** Ticks it has waited for power. */
    private int dry = DRY;

    public int started() {
        return started;
    }

    public double[] spent() {
        return spent.clone();
    }

    /** The project it would work on now if it had power, or null. */
    public ResearchNode wants() {
        return wants;
    }

    /** Whether it stands still because it has no power. */
    public boolean dark() {
        return wants != null && dry >= DRY;
    }

    /** For loading. */
    public void restore(int started, double[] spent) {
        this.started = started >= Ages.FIRST && started <= Ages.LAST ? started : 0;
        for (int age = 0; age < this.spent.length; age++) {
            this.spent[age] = age < spent.length && Double.isFinite(spent[age]) ? Math.max(0, spent[age]) : 0;
        }
    }

    /** The lab is gone or has a new owner. The age of the sample it was working on, for whoever takes that, or 0. */
    public int stop() {
        int age = started;
        started = 0;
        wants = null;
        return age;
    }

    /**
     * One tick.
     *
     * @param key     this lab, among the player's
     * @param power   what it pays with, for each tick it really works
     * @param highest the last age it can do projects of
     * @param cost    samples a project takes
     * @param ticks   how long one lab alone takes over a sample
     * @return the project a sample was finished for, which may be done with it, or null
     */
    public ResearchNode tick(ResearchProgress player, Object key, Samples samples, Power power, int highest, ToIntFunction<ResearchNode> cost, int ticks, int now) {
        LabTeam labs = player.labs();
        labs.here(key, highest, now);
        ResearchNode node = begin(player, key, samples, power, highest, cost);
        if (node == null) {
            dry = wants == null ? DRY : Math.min(DRY, dry + 1);
            tell(labs, key, ticks);
            return null;
        }
        dry = 0;
        power.pay(node.age(), false);
        tell(labs, key, ticks);
        spent[started] += labs.pace();
        labs.part(key, Math.min(1, spent[started] / ticks));
        if (spent[started] < ticks - HAIR) {
            return null;
        }
        spent[started] = Math.clamp(spent[started] - ticks, 0, 1);
        started = 0;
        labs.claim(key, null);
        player.add(node, cost.applyAsInt(node));
        // The next sample at once, so the lab and the speed of the others do not blink in between.
        begin(player, key, samples, power, highest, cost);
        tell(labs, key, ticks);
        return node;
    }

    private void tell(LabTeam labs, Object key, int ticks) {
        labs.wants(key, wants, dark(), started == 0 ? 0 : Math.min(1, spent[started] / ticks));
    }

    /** Has a sample started and claimed a place for, if there is one to work on and power for a tick. The project it is for, or null. */
    private ResearchNode begin(ResearchProgress player, Object key, Samples samples, Power power, int highest, ToIntFunction<ResearchNode> cost) {
        wants = null;
        LabTeam labs = player.labs();
        ResearchNode node = project(player, labs.claim(key), highest, cost);
        if (started > 0 && (node == null || !node.takes(started))) {
            labs.claim(key, null);
            if (!samples.giveBack(started)) {
                return null;
            }
            started = 0;
        }
        if (node == null) {
            return null;
        }
        int age = started > 0 ? started : best(samples, node);
        if (age == 0) {
            labs.claim(key, null);
            return null;
        }
        if (!power.pay(node.age(), true)) {
            labs.claim(key, null);
            wants = node;
            return null;
        }
        if (started == 0) {
            started = age;
            samples.take(age);
        }
        labs.claim(key, node);
        return node;
    }

    /** The project's own age first, then the nearest later one. 0 when none will do. */
    private static int best(Samples samples, ResearchNode node) {
        for (int age = node.age(); age <= Ages.LAST; age++) {
            if (samples.count(age) > 0) {
                return age;
            }
        }
        return 0;
    }

    /**
     * The project this lab should work on: the player's current one as long as it needs a sample more than are
     * claimed, whether the lab can do it or not. After that the first in the queue that the lab can do.
     */
    private static ResearchNode project(ResearchProgress player, ResearchNode mine, int highest, ToIntFunction<ResearchNode> cost) {
        ResearchNode target = player.line().target();
        if (target == null) {
            return null;
        }
        if (free(player, target, mine, cost)) {
            return target.available(player.mask(), Math.min(player.age(), highest)) ? target : null;
        }
        for (ResearchNode node : player.line().waiting()) {
            if (node.available(player.mask(), Math.min(player.age(), highest)) && free(player, node, mine, cost)) {
                return node;
            }
        }
        return null;
    }

    /** Whether a project needs one more sample than are in it and claimed by other labs. */
    private static boolean free(ResearchProgress player, ResearchNode node, ResearchNode mine, ToIntFunction<ResearchNode> cost) {
        int most = Math.max(1, cost.applyAsInt(node));
        return player.points(node, most) + player.labs().claimed(node) - (node == mine ? 1 : 0) < most;
    }
}
