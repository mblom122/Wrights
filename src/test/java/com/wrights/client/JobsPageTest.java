package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.client.JobListTest.Is;
import com.wrights.network.BlueprintPayloads.JobControl;
import com.wrights.network.BlueprintPayloads.JobLine;

import static com.wrights.client.JobListTest.*;
import static com.wrights.client.ToolPageTest.part;
import static org.junit.jupiter.api.Assertions.*;

class JobsPageTest {
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private Component lock;
    private long now;
    private JobsPage page;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        jobs();
        lock = null;
        now = 100_000;
        page = new JobsPage(new JobList(sent::add, () -> now), () -> lock);
    }

    private MenuParts parts() {
        return ToolPageTest.parts(page);
    }

    private boolean has(String id) {
        return parts().all().stream().anyMatch(part -> part.id().equals(id));
    }

    @Test
    void fitsWithNothingAndWithEveryKind() {
        MenuChecks.page(parts().all());
        List<JobLine> all = new ArrayList<>();
        int n = 0;
        for (int i = 0; i < 30; i++) {
            for (Is is : Is.values()) {
                all.add(job(n++, is, 10, i % 3 * 1234));
            }
        }
        WrightsClientState.jobs = all;
        MenuChecks.page(parts().all());
    }

    @Test
    void aRunningJobHasItsButtons() {
        jobs(job(1, Is.RUNNING, 10));
        part(parts(), "pause/" + id(1)).click().run();
        assertEquals(List.of(new JobControl(id(1), JobControl.PAUSE)), sent);
        part(parts(), "stop/" + id(1)).click().run();
        part(parts(), "stop/" + id(1)).click().run();
        assertEquals(new JobControl(id(1), JobControl.STOP), sent.get(1));
    }

    @Test
    void whenAJobFinishesTheNextOneIsNotStoppedByMistake() {
        jobs(job(1, Is.QUEUED, 0), job(2, Is.RUNNING, 0), job(3, Is.RUNNING, 0));
        parts();
        MenuParts.Part old = part(parts(), "stop/" + id(3));
        now += 1000;
        jobs(job(2, Is.RUNNING, 0), job(3, Is.DONE, 100));
        MenuParts after = parts();
        old.click().run();
        MenuParts.Part under = after.at(old.area().x() + 2, old.area().y() + 2);
        assertEquals("stop/" + id(2), under.id());
        under.click().run();
        assertEquals(List.of(), sent);
        now += 1000;
        part(parts(), "stop/" + id(2)).click().run();
        assertEquals(List.of(new JobControl(id(2), JobControl.STOP)), sent);
    }

    @Test
    void waitingAndFinishedStandBelow() {
        jobs(job(1, Is.QUEUED, 0), job(2, Is.RUNNING, 10), job(3, Is.DONE, 100), job(4, Is.UNDONE, 0));
        MenuParts parts = parts();
        assertTrue(part(parts, "job/" + id(1)).area().y() > part(parts, "job/" + id(2)).area().y());
        assertTrue(part(parts, "job/" + id(3)).area().x() > part(parts, "job/" + id(1)).area().x());
        part(parts, "undo/" + id(3)).click().run();
        assertEquals(List.of(new JobControl(id(3), JobControl.UNDO)), sent);
        assertFalse(has("undo/" + id(4)));
    }

    @Test
    void resumeAllStandsBesidePauseAll() {
        JobControl resume = new JobControl(new java.util.UUID(0, 0), JobControl.RESUME_ALL);
        jobs(job(1, Is.RUNNING, 10), job(3, Is.DONE, 100));
        assertFalse(part(parts(), "pause_all").locked());
        assertTrue(part(parts(), "resume_all").locked(), "Nothing is paused");
        jobs(job(1, Is.RUNNING, 10), job(2, Is.PAUSED, 10));
        assertFalse(part(parts(), "pause_all").locked());
        part(parts(), "resume_all").click().run();
        assertEquals(List.of(resume), sent);
        jobs(job(2, Is.PAUSED, 10));
        assertTrue(part(parts(), "pause_all").locked(), "All are paused");
        assertFalse(part(parts(), "resume_all").locked());
        WrightsClientState.markedJobs.add(id(2));
        MenuChecks.page(parts().all());
        WrightsClientState.markedJobs.clear();
        jobs();
        assertTrue(part(parts(), "resume_all").locked(), "There are no jobs");
    }

    @Test
    void withoutAControllerNothingCanBeChanged() {
        jobs(job(1, Is.RUNNING, 10), job(3, Is.DONE, 100));
        lock = Component.literal("no");
        for (String id : List.of("pause/" + id(1), "stop/" + id(1), "less/" + id(1), "more/" + id(1), "undo/" + id(3), "pause_all", "resume_all")) {
            assertTrue(part(parts(), id).locked(), id);
        }
        assertFalse(part(parts(), "job/" + id(1)).locked());
        assertFalse(part(parts(), "history").locked());
    }

    @Test
    void theDetailsFitForEveryKindAndCloseWhenTheJobIsGone() {
        int n = 1;
        for (Is is : Is.values()) {
            jobs(job(n, is, 10, 1234));
            JobPage one = new JobPage(id(n), new JobList(sent::add, () -> now), () -> lock);
            MenuChecks.page(ToolPageTest.parts(one).all());
            assertFalse(one.gone());
            jobs();
            MenuChecks.page(ToolPageTest.parts(one).all());
            assertTrue(one.gone());
            n++;
        }
    }

    @Test
    void theOtherTabsFit() {
        jobs(job(1, Is.RUNNING, 10), job(2, Is.QUEUED, 0));
        for (MenuPage other : List.of(new CrewPage(sent::add, () -> lock), new StockPage(), new LinkPage(sent::add, () -> lock), new HistoryPage())) {
            MenuChecks.page(ToolPageTest.parts(other).all());
        }
    }

    @Test
    void theNetworkSaysWhatToPutRight() {
        var trouble = com.wrights.storage.DigitalAccess.Trouble.UNWIRED;
        assertEquals("menu.wrights.link_none", LinkPage.state(false, false, trouble));
        assertEquals("menu.wrights.info_unwired", LinkPage.state(true, false, trouble));
        assertEquals("menu.wrights.info_unpowered", LinkPage.state(true, false, com.wrights.storage.DigitalAccess.Trouble.UNPOWERED));
        assertEquals("menu.wrights.info_offline", LinkPage.state(true, false, com.wrights.storage.DigitalAccess.Trouble.NONE));
        assertEquals("menu.wrights.info_online", LinkPage.state(true, true, com.wrights.storage.DigitalAccess.Trouble.NONE));
        assertEquals("message.wrights.digital_unwired", LinkPage.advice(trouble));
    }
}
