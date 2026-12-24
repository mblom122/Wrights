package com.wrights.learn;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LearnProgressTest {
    @Test
    void onlyTheLessonGoingOnCanEnd() {
        LearnProgress progress = new LearnProgress();
        assertFalse(progress.happened(Lesson.WAKE), "nothing was started");
        progress.start(Lesson.WAKE);
        assertFalse(progress.happened(Lesson.DIG));
        assertTrue(progress.happened(Lesson.WAKE));
        assertEquals(-1, progress.active());
        assertFalse(progress.happened(Lesson.WAKE), "it ended already");
    }

    @Test
    void aLessonIsPaidForOnce() {
        LearnProgress progress = new LearnProgress();
        for (int time = 0; time < 2; time++) {
            progress.start(Lesson.SHAPE);
            assertTrue(progress.happened(Lesson.SHAPE));
            assertEquals(time == 0 ? 1 << Lesson.SHAPE.ordinal() : 0, progress.pay());
        }
        assertEquals(1 << Lesson.SHAPE.ordinal(), progress.done());
    }

    @Test
    void whatIsOwedAndGoingOnSurvivesASave() {
        LearnProgress progress = new LearnProgress();
        progress.start(Lesson.PARTS);
        progress.happened(Lesson.PARTS);
        progress.start(Lesson.DIG);
        LearnProgress loaded = new LearnProgress(progress.done(), progress.owed(), progress.active(), progress.seen());
        assertEquals(Lesson.DIG.ordinal(), loaded.active());
        assertEquals(1 << Lesson.PARTS.ordinal(), loaded.pay());
        assertEquals(0, loaded.pay());
    }

    @Test
    void aBrokenSaveOwesNothingExtra() {
        LearnProgress loaded = new LearnProgress(0, -1, 99, -1);
        assertEquals(0, loaded.pay());
        assertEquals(-1, loaded.active());
    }

    @Test
    void whatWasLookedAtStaysSeen() {
        LearnProgress progress = new LearnProgress();
        assertTrue(progress.see(3));
        assertFalse(progress.see(1), "nothing new in it");
        assertTrue(progress.see(4));
        assertEquals(7, new LearnProgress(0, 0, -1, progress.seen()).seen());
    }

    /** Five levels cost 7 + 9 + 11 + 13 + 15 points. */
    @Test
    void theLessonsAloneDoNotPayForAnAge() {
        int all = 0;
        for (Lesson lesson : Lesson.values()) {
            assertTrue(lesson.experience(100) >= 7, "the first level at least: " + lesson);
            assertEquals(0, lesson.experience(0));
            all += lesson.experience(100);
        }
        assertTrue(all < 55, "all of them: " + all);
    }
}
