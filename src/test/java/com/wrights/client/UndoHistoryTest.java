package com.wrights.client;

import java.util.List;

import org.junit.jupiter.api.Test;

import static com.wrights.client.JobListTest.Is.*;
import static com.wrights.client.JobListTest.job;
import static org.junit.jupiter.api.Assertions.*;

class UndoHistoryTest {
    @Test
    void onlyMovesWhenServerChangesTheList() {
        var active = job(1, RUNNING, 1);
        var newest = job(2, DONE, 100);
        var older = job(3, STOPPED, 40);
        var jobs = List.of(active, newest, older);
        var first = UndoHistory.from(jobs);
        assertSame(newest, first.next());
        assertEquals(2, first.remaining());
        assertEquals(first, UndoHistory.from(jobs));
        var second = UndoHistory.from(List.of(active, job(2, UNDONE, 100), older));
        assertSame(older, second.next());
        assertEquals(1, second.remaining());
        var empty = UndoHistory.from(List.of(active, job(2, UNDONE, 100), job(3, UNDONE, 40)));
        assertNull(empty.next());
        assertEquals(0, empty.remaining());
    }

    @Test
    void repeatEventsRequireReleasingTheKey() {
        var press = new UndoHistory.Press();
        assertTrue(press.tick(true, true));
        assertFalse(press.tick(false, true));
        assertFalse(press.tick(true, true));
        assertFalse(press.tick(false, false));
        assertTrue(press.tick(true, false), "quick tap between ticks");
        assertTrue(press.tick(true, true));
    }
}
