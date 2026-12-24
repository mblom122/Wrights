package com.wrights.client;

import java.util.EnumSet;
import java.util.Set;

import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.UpgradePlan;

/** When the Basic Assembler is heard: which moments of a job lie between two points of its progress. */
final class BenchCues {
    enum Cue {
        /** The arm sets off for something, or carries it across. */
        ARM,
        /** A part is put in its place. */
        ATTACH,
        SOLDER,
        /** The arm turns the wright over, or back. */
        TURN
    }

    /** Before the first moment of a job. */
    static final float START = -1.0F;

    private BenchCues() {
    }

    /** Each kind at most once, however far the work came. */
    static Set<Cue> between(BenchJob job, float before, float now) {
        Set<Cue> cues = EnumSet.noneOf(Cue.class);
        for (int part = 0; part < job.parts(); part++) {
            add(cues, Cue.ARM, job.at(part, 0.0F), before, now);
            add(cues, Cue.ARM, job.at(part, AssemblyPlan.FETCHED), before, now);
            add(cues, Cue.ATTACH, job.at(part, AssemblyPlan.CARRIED), before, now);
            add(cues, Cue.SOLDER, job.solderBegins(part), before, now);
        }
        if (job.upgrades()) {
            for (UpgradePlan.Step step : UpgradePlan.Step.values()) {
                float length = step.ends() - step.begins();
                if (step.takesOff()) {
                    add(cues, Cue.ARM, step.begins(), before, now);
                    add(cues, Cue.ARM, step.begins() + UpgradePlan.TAKEN * length, before, now);
                } else if (step.turns()) {
                    add(cues, Cue.TURN, step.begins() + AssemblyPlan.GRIPPED * length, before, now);
                }
            }
        } else {
            boolean held = AssemblyPlan.turnStep(now) >= AssemblyPlan.GRIPPED;
            if (held && AssemblyPlan.turnStep(before) < AssemblyPlan.GRIPPED) {
                cues.add(Cue.TURN);
            }
        }
        return cues;
    }

    private static void add(Set<Cue> cues, Cue cue, float at, float before, float now) {
        if (before < at && now >= at) {
            cues.add(cue);
        }
    }
}
