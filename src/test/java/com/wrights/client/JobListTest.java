package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.job.BuildJob;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.JobControl;
import com.wrights.network.BlueprintPayloads.JobLine;

import static org.junit.jupiter.api.Assertions.*;

class JobListTest {
    enum Is {
        RUNNING, PAUSED, QUEUED, NO_ITEMS, NO_WRIGHTS, FLOOR, SAVING, DONE, STOPPED, UNDONE
    }

    static UUID id(int n) {
        return new UUID(3, n);
    }

    static JobLine job(int n, Is is, int done) {
        return job(n, is, done, 0);
    }

    static JobLine job(int n, Is is, int done, int operations) {
        boolean finished = is == Is.DONE || is == Is.STOPPED || is == Is.UNDONE;
        int wait = is == Is.NO_ITEMS ? BuildJob.WAIT_ITEMS : is == Is.FLOOR ? BuildJob.WAIT_FLOOR : BuildJob.WAIT_NONE;
        int hold = is == Is.PAUSED ? BuildJob.HOLD_MANUAL : is == Is.NO_WRIGHTS ? BuildJob.HOLD_NO_WRIGHTS : BuildJob.HOLD_NONE;
        return new JobLine(id(n), "Job " + n, done, 100, 0, 0, is == Is.PAUSED || is == Is.NO_WRIGHTS, is == Is.SAVING, finished, finished && is != Is.UNDONE, false,
                is == Is.STOPPED, is == Is.UNDONE, "minecraft:overworld", new BlockPos(1, 2, 3), BlockPos.ZERO, 5, 6, 7, 2, List.of(new UUID(4, n), new UUID(5, n)), 400, hold, wait, 1,
                BlockPos.ZERO, false, is == Is.QUEUED, 2, 4, "", false, List.of(), done, operations);
    }

    static void jobs(JobLine... jobs) {
        WrightsClientState.jobs = List.of(jobs);
    }

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private long now;
    private JobList list;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        jobs();
        now = 100_000;
        list = new JobList(sent::add, () -> now);
    }

    private static List<Integer> numbers(List<JobLine> jobs) {
        return jobs.stream().map(job -> (int) job.id().getLeastSignificantBits()).toList();
    }

    @Test
    void sortsJobsIntoRunningWaitingAndFinished() {
        int n = 0;
        List<JobLine> all = new ArrayList<>();
        for (Is is : Is.values()) {
            all.add(job(n++, is, 10));
        }
        WrightsClientState.jobs = all;
        assertEquals(List.of(6, 5, 1, 0), numbers(list.running()));
        assertEquals(List.of(4, 3, 2), numbers(list.waiting()));
        assertEquals(List.of(7, 8, 9), numbers(list.finished()));
    }

    @Test
    void pausesTheJobThatWasClicked() {
        jobs(job(1, Is.RUNNING, 10), job(2, Is.PAUSED, 10));
        list.pause(id(1));
        list.pause(id(2));
        assertEquals(List.of(new JobControl(id(1), JobControl.PAUSE), new JobControl(id(2), JobControl.RESUME)), sent);
    }

    @Test
    void aJobThatFinishedMeanwhileIsNotTouched() {
        jobs(job(1, Is.DONE, 100), job(2, Is.RUNNING, 10));
        list.pause(id(1));
        list.stop(id(1));
        list.stop(id(1));
        list.crew(id(1), 1);
        list.pause(id(9));
        list.stop(id(9));
        assertEquals(List.of(), sent);
    }

    @Test
    void stopAsksFirstOnlyWhenSomethingIsBuilt() {
        jobs(job(1, Is.QUEUED, 0), job(2, Is.RUNNING, 10));
        list.stop(id(1));
        assertEquals(List.of(new JobControl(id(1), JobControl.STOP)), sent);
        list.stop(id(2));
        assertEquals(1, sent.size());
        assertTrue(list.stopping(id(2)));
        list.stop(id(2));
        assertEquals(new JobControl(id(2), JobControl.STOP), sent.get(1));
        assertFalse(list.stopping(id(2)));
    }

    @Test
    void theQuestionGoesAwayByItself() {
        jobs(job(2, Is.RUNNING, 10));
        list.stop(id(2));
        now += JobList.ASK_MILLIS + 1;
        assertFalse(list.stopping(id(2)));
        list.stop(id(2));
        assertEquals(List.of(), sent);
    }

    @Test
    void aCardThatJustMovedDoesNotTakeClicks() {
        list.shown(Map.of(id(1), 0, id(2), 1));
        assertTrue(list.steady(id(1)));
        now += 1000;
        list.shown(Map.of(id(2), 0));
        assertFalse(list.steady(id(2)), "it slid in under the mouse");
        now += JobList.MOVED_MILLIS + 1;
        list.shown(Map.of(id(2), 0));
        assertTrue(list.steady(id(2)));
    }

    @Test
    void moreAndFewerWrights() {
        jobs(job(1, Is.RUNNING, 10));
        list.crew(id(1), 1);
        list.crew(id(1), -1);
        assertEquals(List.of(new BlueprintPayloads.SetJobQuota(id(1), 3), new BlueprintPayloads.SetJobQuota(id(1), 1)), sent);
    }

    @Test
    void allAtOnce() {
        jobs(job(1, Is.PAUSED, 1), job(2, Is.RUNNING, 1), job(3, Is.DONE, 100));
        assertFalse(list.allPaused());
        assertTrue(list.anyPaused());
        list.pauseAll();
        jobs(job(1, Is.PAUSED, 1), job(3, Is.DONE, 100));
        assertTrue(list.allPaused());
        list.resumeAll();
        jobs(job(2, Is.RUNNING, 1), job(4, Is.QUEUED, 0), job(3, Is.DONE, 100), job(5, Is.STOPPED, 10));
        assertFalse(list.anyPaused());
        UUID none = new UUID(0, 0);
        assertEquals(List.of(new JobControl(none, JobControl.PAUSE_ALL), new JobControl(none, JobControl.RESUME_ALL)), sent);
    }

    @Test
    void clearingTheRunningOnesAsksFirst() {
        jobs(job(1, Is.RUNNING, 1), job(3, Is.DONE, 100));
        list.removeRunning();
        assertEquals(List.of(), sent);
        list.removeRunning();
        list.removeFinished();
        UUID none = new UUID(0, 0);
        assertEquals(List.of(new JobControl(none, JobControl.REMOVE_ACTIVE), new JobControl(none, JobControl.REMOVE_DONE)), sent);
    }

    @Test
    void finishedJobsCanBeDoneAgainUndoneAndRemoved() {
        jobs(job(1, Is.DONE, 100), job(2, Is.UNDONE, 0));
        list.redo(id(1));
        list.undo(id(1));
        list.undo(id(2));
        list.remove(id(2));
        assertEquals(List.of(new JobControl(id(1), JobControl.REDO), new JobControl(id(1), JobControl.UNDO), new JobControl(id(2), JobControl.REMOVE)), sent);
    }
}
