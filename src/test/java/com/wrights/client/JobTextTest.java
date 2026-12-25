package com.wrights.client;

import static com.wrights.TestLang.text;
import static com.wrights.client.JobListTest.id;
import static com.wrights.client.JobListTest.job;
import static com.wrights.client.ToolPageTest.part;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import net.minecraft.network.chat.Component;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.client.JobListTest.Is;
import com.wrights.crew.JobType;
import com.wrights.network.CrewPayloads;

class JobTextTest {
    @BeforeEach
    @AfterEach
    void fresh() {
        TestConfigs.fresh();
        JobListTest.jobs();
        CrewState.accept(new CrewPayloads.JobCrews(List.of()));
    }

    /** 400 ticks is 20 seconds. */
    @Test
    void aFinishedJobTellsItsBlocksOperationsAndTime() {
        assertEquals("40 blocks in 6 operations, 20s", text(JobText.progress(job(1, Is.DONE, 40, 6))));
        assertEquals("1 block in 1 operation, 20s", text(JobText.progress(job(1, Is.DONE, 1, 1))));
        assertEquals("40 blocks in 6 operations, 20s", text(JobText.progress(job(1, Is.STOPPED, 40, 6))));
    }

    @Test
    void aRunningJobTellsHowFarItIs() {
        assertEquals("24 of 100 blocks, 4 operations so far", text(JobText.progress(job(1, Is.RUNNING, 24, 4))));
        assertEquals("1 of 100 blocks, 1 operation so far", text(JobText.progress(job(1, Is.RUNNING, 1, 1))));
    }

    /** From before they were counted. Never a nought. */
    @Test
    void aJobWithoutACountShowsNone() {
        assertNull(JobText.progress(job(1, Is.DONE, 40, 0)));
        assertEquals("24 of 100 blocks", text(JobText.progress(job(1, Is.RUNNING, 24, 0))));
        assertFalse(text(JobText.tip(job(1, Is.DONE, 40, 0))).contains("operation"));
        assertNull(JobText.each(job(1, Is.DONE, 40, 0)));
    }

    @Test
    void theAverageIsToldWithMore() {
        assertEquals("About 6.7 blocks per operation", text(JobText.each(job(1, Is.DONE, 40, 6))));
        assertEquals("About 10 blocks per operation", text(JobText.each(job(1, Is.DONE, 40, 4))));
        assertEquals("About 1 block per operation", text(JobText.each(job(1, Is.DONE, 4, 4))));
        assertTrue(text(JobText.tip(job(1, Is.DONE, 40, 6))).contains("About 6.7 blocks per operation"));
    }

    /** Taking away is counted afresh, so the blocks that were built do not go with that number. */
    @Test
    void aJobThatWasUndoneTellsOnlyItsOperations() {
        assertEquals("6 operations", text(JobText.progress(job(1, Is.UNDONE, 40, 6))));
        assertNull(JobText.each(job(1, Is.UNDONE, 40, 6)));
    }

    /** Too hard for the wrights there are: how much is left, why, and a big button that stops it. */
    @Test
    void aJobThatWaitsForABetterWrightReadsWell() {
        JobListTest.jobs(job(1, Is.QUEUED, 24, 4));
        CrewState.accept(new CrewPayloads.JobCrews(List.of(new CrewPayloads.JobCrewLine(id(1), JobType.QUARRY, null, Component.literal("Obsidian needs a Vector wright or better"), null))));
        assertEquals("76 blocks left, 4 operations so far", text(JobText.progress(job(1, Is.QUEUED, 24, 4))));
        assertEquals("Obsidian needs a Vector wright or better", text(JobText.state(job(1, Is.QUEUED, 24, 4))));
        assertEquals("1 block left", text(JobText.progress(job(1, Is.QUEUED, 99, 0))));
        JobsPage page = new JobsPage(new JobList(packet -> {
        }, () -> 100_000), () -> null);
        MenuParts parts = ToolPageTest.parts(page);
        MenuChecks.page(parts.all());
        MenuChecks.big(parts.all(), "stop/");
        MenuParts one = ToolPageTest.parts(page.page(id(1)));
        MenuChecks.page(one.all());
        MenuChecks.big(one.all(), "stop");
        assertNotNull(part(one, "operations"));
    }
}
