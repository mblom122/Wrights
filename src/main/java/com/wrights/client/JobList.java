package com.wrights.client;

import java.util.HashMap;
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
    /** How long a button keeps asking "are you sure". */
    static final long ASK_MILLIS = 4000;
    /** A card that slid in under the mouse takes no click for this long. */
    static final long MOVED_MILLIS = 500;
    private static final UUID ALL = Util.NIL_UUID;

    private final Consumer<CustomPacketPayload> send;
    private final LongSupplier clock;
    @Nullable
    private UUID asked;
    private long askedAt;
    private Map<UUID, Integer> places = Map.of();
    private final Map<UUID, Long> moved = new HashMap<>();
    private boolean seen;

    JobList(Consumer<CustomPacketPayload> send, LongSupplier clock) {
        this.send = send;
        this.clock = clock;
    }

    @Nullable
    static JobLine job(UUID id) {
        return WrightsClientState.jobs.stream().filter(job -> job.id().equals(id)).findFirst().orElse(null);
    }

    /** It stands still until something else happens. One the player paused is not waiting: it goes on at a click. */
    static boolean waits(JobLine job) {
        if (job.finished() || job.saving() || job.undoing()) {
            return false;
        }
        boolean held = job.hold() != BuildJob.HOLD_NONE && job.hold() != BuildJob.HOLD_MANUAL;
        if (job.paused()) {
            return held;
        }
        return job.queued() || held || switch (job.waitKind()) {
            case BuildJob.WAIT_ITEMS, BuildJob.WAIT_ENERGY, BuildJob.WAIT_CREDITS, BuildJob.WAIT_FULL, BuildJob.WAIT_NET_FULL, BuildJob.WAIT_NET_OFF, BuildJob.WAIT_GROW, BuildJob.WAIT_ADVENTURE -> true;
            default -> false;
        };
    }

    /** The newest first. */
    List<JobLine> running() {
        return WrightsClientState.jobs.stream().filter(job -> !job.finished() && !waits(job)).toList().reversed();
    }

    List<JobLine> waiting() {
        return WrightsClientState.jobs.stream().filter(JobList::waits).toList().reversed();
    }

    List<JobLine> finished() {
        return WrightsClientState.jobs.stream().filter(JobLine::finished).toList();
    }

    // ------------------------------------------------------------------ clicks on something that moves

    /** Called each time the jobs are listed, with a number for the place of each. */
    void shown(Map<UUID, Integer> next) {
        long now = clock.getAsLong();
        next.forEach((id, place) -> {
            if (seen && !place.equals(places.get(id))) {
                moved.put(id, now);
            }
        });
        moved.keySet().retainAll(next.keySet());
        places = next;
        seen = true;
    }

    boolean steady(UUID id) {
        Long at = moved.get(id);
        return at == null || clock.getAsLong() - at > MOVED_MILLIS;
    }

    // ------------------------------------------------------------------ what can be done

    private boolean sure(UUID id) {
        long now = clock.getAsLong();
        if (id.equals(asked) && now - askedAt <= ASK_MILLIS) {
            asked = null;
            return true;
        }
        asked = id;
        askedAt = now;
        return false;
    }

    /** It asked whether to stop this one and waits for the second click. */
    boolean stopping(UUID id) {
        return id.equals(asked) && clock.getAsLong() - askedAt <= ASK_MILLIS;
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

    /** Pauses every job, or lets all go on when all are paused. */
    void pauseAll() {
        control(ALL, allPaused() ? JobControl.RESUME_ALL : JobControl.PAUSE_ALL);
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
