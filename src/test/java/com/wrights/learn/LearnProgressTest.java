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
            assertEquals(time == 0 ? 1 : 0, progress.pay());
        }
        assertEquals(1 << Lesson.SHAPE.ordinal(), progress.done());
    }

    @Test
    void whatIsOwedAndGoingOnSurvivesASave() {
        LearnProgress progress = new LearnProgress();
        progress.start(Lesson.PARTS);
        progress.happened(Lesson.PARTS);
        progress.start(Lesson.DIG);
        LearnProgress loaded = new LearnProgress(progress.done(), progress.owed(), progress.active());
        assertEquals(Lesson.DIG.ordinal(), loaded.active());
        assertEquals(1, loaded.pay());
        assertEquals(0, loaded.pay());
    }

    @Test
    void aBrokenSaveOwesNothingExtra() {
        LearnProgress loaded = new LearnProgress(0, -1, 99);
        assertEquals(0, loaded.pay());
        assertEquals(-1, loaded.active());
    }
}
