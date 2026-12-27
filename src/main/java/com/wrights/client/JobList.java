package com.wrights.client;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;

import com.wrights.job.BuildJob;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.JobControl;
import com.wrights.network.BlueprintPayloads.JobLine;

/** The player's jobs and what can be done with them. Everything goes by the job's id, never by its place in a list. */
final class JobList {
    static final long ASK_MILLIS = RowClicks.ASK_MILLIS;
    static final long MOVED_MILLIS = RowClicks.MOVED_MILLIS;
    private static final UUID ALL = Util.NIL_UUID;

    private final Consumer<CustomPacketPayload> send;
    private final RowClicks clicks;

    JobList(Consumer<CustomPacketPayload> send, LongSupplier clock) {
        this.send = send;
        clicks = new RowClicks(clock);
    }

    @Nullable
    static JobLine job(UUID id) {
        return WrightsClientState.jobs.stream().filter(job -> job.id().equals(id)).findFirst().orElse(null);
    }

    /** A harvest with nothing to take: nothing runs, and nothing waits for the player either. It also counts while they have paused it. */
    static boolean idle(JobLine job) {
        return !job.finished() && !job.saving() && !job.undoing() && job.waitKind() == BuildJob.WAIT_GROW
                && (job.hold() == BuildJob.HOLD_NONE || job.hold() == BuildJob.HOLD_MANUAL) && JobText.reason(job) == null;
    }

    /** It stands still until something else happens. One the player paused is not waiting: it goes on at a click. */
    static boolean waits(JobLine job) {
        if (job.finished() || job.saving() || job.undoing() || idle(job)) {
            return false;
        }
        boolean held = job.hold() != BuildJob.HOLD_NONE && job.hold() != BuildJob.HOLD_MANUAL;
        if (job.paused()) {
            return held;
        }
        return job.queued() || held || switch (job.waitKind()) {
            case BuildJob.WAIT_ITEMS, BuildJob.WAIT_ENERGY, BuildJob.WAIT_CREDITS, BuildJob.WAIT_GROW, BuildJob.WAIT_ADVENTURE -> true;
            default -> BuildJob.storageWait(job.waitKind()) != null;
        };
    }

    /** The newest first. */
    List<JobLine> running() {
        return WrightsClientState.jobs.stream().filter(job -> !job.finished() && !waits(job) && !idle(job)).toList().reversed();
    }

    List<JobLine> waiting() {
        return WrightsClientState.jobs.stream().filter(JobList::waits).toList().reversed();
    }

    /** Harvests that watch and have nothing to take. */
    List<JobLine> routines() {
        return WrightsClientState.jobs.stream().filter(JobList::idle).toList();
    }

    List<JobLine> finished() {
        return WrightsClientState.jobs.stream().filter(JobLine::finished).toList();
    }

    // ------------------------------------------------------------------ clicks on something that moves

    /** Called each time the jobs are listed, with a number for the place of each. */
    void shown(Map<UUID, Integer> next) {
        clicks.shown(next);
    }

    boolean steady(UUID id) {
        return clicks.steady(id);
    }

    // ------------------------------------------------------------------ what can be done

    private boolean sure(UUID id) {
        return clicks.sure(id);
    }

    /** It asked whether to stop this one and waits for the second click. */
    boolean stopping(UUID id) {
        return clicks.asking(id);
    }

    boolean removingAll() {
        return stopping(ALL);
    }

    @Nullable
    private static JobLine live(UUID id) {
        JobLine job = job(id);
        return job == null || job.finished() ? null : job;
    }

    private void control(UUID id, int action) {
        send.accept(new JobControl(id, action));
    }

    /** Pauses it, or lets it go on. */
    void pause(UUID id) {
        JobLine job = live(id);
        if (job != null) {
            control(id, job.paused() ? JobControl.RESUME : JobControl.PAUSE);
        }
    }

    /** Asks first when something is built already. */
    void stop(UUID id) {
        JobLine job = live(id);
        if (job != null && (job.done() <= 0 || sure(id))) {
            control(id, JobControl.STOP);
        }
    }

    static int crew(JobLine job) {
        return Math.max(job.crew().size(), job.quota());
    }

    static int most(JobLine job) {
        return Math.max(1, job.crewCap());
    }

    /** One wright more or fewer; with Ctrl, Shift or Alt more at once. */
    void crew(UUID id, int way) {
        JobLine job = live(id);
        if (job == null || job.saving()) {
            return;
        }
        int next = Mth.clamp(crew(job) + Integer.signum(way) * WrightsUi.nudgeStep(), 0, most(job));
        if (next != crew(job)) {
            send.accept(new BlueprintPayloads.SetJobQuota(id, next));
        }
    }

    void redo(UUID id) {
        JobLine job = job(id);
        if (job != null && job.finished()) {
            control(id, JobControl.REDO);
        }
    }

    void undo(UUID id) {
        JobLine job = job(id);
        if (job != null && job.finished() && job.canUndo()) {
            control(id, JobControl.UNDO);
        }
    }

    /** Takes it off the list. One that is not finished stops, and that asks first. */
    void remove(UUID id) {
        JobLine job = job(id);
        if (job != null && (job.finished() || job.done() <= 0 || sure(id))) {
            control(id, JobControl.REMOVE);
        }
    }

    void visit(UUID id) {
        if (job(id) != null) {
            control(id, JobControl.VISIT);
        }
    }

    boolean allPaused() {
        return WrightsClientState.jobs.stream().filter(job -> !job.finished()).allMatch(JobLine::paused);
    }

    /** There is a job that Resume would let go on. */
    boolean anyPaused() {
        return WrightsClientState.jobs.stream().anyMatch(job -> !job.finished() && job.paused());
    }

    void pauseAll() {
        control(ALL, JobControl.PAUSE_ALL);
    }

    void resumeAll() {
        control(ALL, JobControl.RESUME_ALL);
    }

    void removeRunning() {
        if (sure(ALL)) {
            control(ALL, JobControl.REMOVE_ACTIVE);
        }
    }

    void removeFinished() {
        control(ALL, JobControl.REMOVE_DONE);
    }
}
