package com.wrights.learn;

import org.jetbrains.annotations.Nullable;

/** One player's lessons: which are finished, which still have to be paid for, and the one going on. */
final class LearnProgress {
    private int done;
    private int owed;
    @Nullable
    private Lesson active;

    LearnProgress() {
    }

    LearnProgress(int done, int owed, int active) {
        int all = (1 << Lesson.values().length) - 1;
        this.done = done & all;
        this.owed = owed & this.done;
        this.active = Lesson.at(active);
    }

    int done() {
        return done;
    }

    int owed() {
        return owed;
    }

    int active() {
        return active == null ? -1 : active.ordinal();
    }

    void start(@Nullable Lesson lesson) {
        active = lesson;
    }

    /** What the lesson is about has just happened. True when that ended the lesson going on; samples are owed the first time only. */
    boolean happened(Lesson lesson) {
        if (active != lesson) {
            return false;
        }
        active = null;
        int bit = 1 << lesson.ordinal();
        if ((done & bit) == 0) {
            done |= bit;
            owed |= bit;
        }
        return true;
    }

    /** How many lessons to pay for now. They are not asked for again. */
    int pay() {
        int lessons = Integer.bitCount(owed);
        owed = 0;
        return lessons;
    }
}
