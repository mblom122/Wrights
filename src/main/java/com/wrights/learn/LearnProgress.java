package com.wrights.learn;

import org.jetbrains.annotations.Nullable;

/** One player's lessons: which are finished, which still have to be paid for, which they have looked at, and the one going on. */
final class LearnProgress {
    private int done;
    private int owed;
    private int seen;
    @Nullable
    private Lesson active;

    LearnProgress() {
    }

    LearnProgress(int done, int owed, int active, int seen) {
        int all = (1 << Lesson.values().length) - 1;
        this.done = done & all;
        this.owed = owed & this.done;
        this.active = Lesson.at(active);
        this.seen = seen & all;
    }

    int done() {
        return done;
    }

    int owed() {
        return owed;
    }

    int seen() {
        return seen;
    }

    int active() {
        return active == null ? -1 : active.ordinal();
    }

    /** The player has looked at these. True when one of them was new. */
    boolean see(int lessons) {
        int before = seen;
        seen |= lessons;
        return seen != before;
    }

    void start(@Nullable Lesson lesson) {
        active = lesson;
    }

    /** What the lesson is about has just happened. True when that ended the lesson going on; experience is owed the first time only. */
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

    /** The lessons to pay for now, one bit each. They are not asked for again. */
    int pay() {
        int lessons = owed;
        owed = 0;
        return lessons;
    }
}
