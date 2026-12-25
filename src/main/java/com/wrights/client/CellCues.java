package com.wrights.client;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.wrights.block.AdvancedAssemblerBlockEntity.Mode;

/**
 * When one Advanced Assembler is heard. It has no hum: every sound is a moment of what the arms are seen to do, from the same
 * {@link CellPlan} that moves them, so it fits at every speed. It is told where the block is once a tick.
 */
final class CellCues {
    enum Cue {
        /** An arm sets off. */
        ARM(0.25F, 8),
        /** A hand begins to weld. */
        WELD(0.18F, 10),
        /** A wright comes down from the ring or goes up through it. */
        TELEPORT(0.3F, 0),
        /** What was made is gone from the middle. */
        DONE(0.4F, 0);

        final float volume;
        /** Ticks it stays quiet after a sound of its kind, so four arms at once are not four sounds on top of each other. */
        final int gap;

        Cue(float volume, int gap) {
            this.volume = volume;
            this.gap = gap;
        }
    }

    /** What to play now. {@code stopped}: the work was broken off, so what still sounds has to end. */
    record Heard(Set<Cue> cues, boolean stopped) {
    }

    private static final float START = -1.0F;
    /** When in its way out the wright or component is through the ring, or laid aside. */
    private static final float GONE = 1.0F - AdvancedAssemblerRenderer.READY;

    private Mode mode;
    @Nullable
    private UUID job;
    /** The tier it is at. A wright that goes up several is worked on again without having been away. */
    private int step;
    /** How far this mode was when last heard. The server may set it back a little; nothing is played twice for that. */
    private float heard;
    private final Map<Cue, Long> last = new EnumMap<>(Cue.class);

    /** For a block that came into earshot like this. What it did before is not heard. */
    CellCues(Mode mode, @Nullable UUID job, int step, float progress) {
        this.mode = mode;
        this.job = job;
        this.step = step;
        this.heard = progress;
    }

    /**
     * @param ring whether it comes or goes through the ring
     * @param plan the arms' plan for the job, or null at rest or while the models load
     */
    Heard tick(long tick, Mode mode, @Nullable UUID job, int step, float progress, boolean ring, @Nullable CellPlan plan) {
        boolean other = !Objects.equals(job, this.job);
        boolean stopped = other && this.job != null && this.mode != Mode.LEAVING;
        if (other || mode != this.mode || step != this.step) {
            heard = START;
        }
        this.mode = mode;
        this.job = job;
        this.step = step;
        Set<Cue> cues = between(mode, ring, plan, heard, progress);
        heard = Math.max(heard, progress);
        cues.removeIf(cue -> last.containsKey(cue) && tick - last.get(cue) < cue.gap);
        cues.forEach(cue -> last.put(cue, tick));
        return new Heard(cues, stopped);
    }

    /** Each kind at most once, however far the work came. */
    static Set<Cue> between(Mode mode, boolean ring, @Nullable CellPlan plan, float before, float now) {
        Set<Cue> cues = EnumSet.noneOf(Cue.class);
        switch (mode) {
            case IDLE -> { }
            case ARRIVING -> {
                add(cues, Cue.ARM, 0.0F, before, now);
                if (ring) {
                    boolean waits = plan != null && plan.makesRoom();
                    add(cues, Cue.TELEPORT, waits ? CellPlan.ROOM + AdvancedAssemblerRenderer.READY * (1.0F - CellPlan.ROOM) : AdvancedAssemblerRenderer.READY, before, now);
                }
                if (plan != null && plan.carries()) {
                    plan.moves().forEach(at -> add(cues, Cue.ARM, at, before, now));
                }
            }
            case WORKING -> {
                if (plan != null) {
                    plan.moves().forEach(at -> add(cues, Cue.ARM, at, before, now));
                    plan.welds.forEach(weld -> add(cues, Cue.WELD, weld.begins(), before, now));
                }
            }
            case LEAVING -> {
                if (ring) {
                    add(cues, Cue.TELEPORT, 0.0F, before, now);
                }
                if (plan != null && plan.carries()) {
                    plan.moves().forEach(at -> add(cues, Cue.ARM, at, before, now));
                }
                add(cues, Cue.DONE, GONE, before, now);
                add(cues, Cue.ARM, GONE, before, now);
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
