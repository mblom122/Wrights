package com.wrights.client;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.JobLine;

/** One job: how far it is, the blocks that are left, and the wrights on it. */
final class JobPage implements MenuPage {
    private static final Area ABOUT = new Area(24, 34, 134, 188);
    private static final Area MODEL = new Area(28, 38, 126, 56);
    private static final Area CREW = new Area(166, 50, 184, 172);
    private static final int ROW = 24;
    /** From one line about the job to the next. */
    private static final int LINE = 10;
    private static final int RIGHT = 364;
    private static final int RIGHT_W = 92;

    private final UUID id;
    private final JobList jobs;
    private final Supplier<Component> lock;
    @Nullable
    private MenuFrame frame;
    private int scroll;

    JobPage(UUID id, JobList jobs, Supplier<Component> lock) {
        this.id = id;
        this.jobs = jobs;
        this.lock = lock;
    }

    /** The job is not in the list any more. */
    @Override
    public boolean gone() {
        return JobList.job(id) == null;
    }

    @Override
    public String place() {
        return "job " + id;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.job_title");
    }

    @Override
    @Nullable
    public Component corner() {
        JobLine job = JobList.job(id);
        return job == null ? null : Component.literal(job.name());
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    @Override
    public void tick() {
        if (gone() && frame != null) {
            frame.back();
        }
    }

    @Override
    public void parts(MenuParts parts) {
        JobLine job = JobList.job(id);
        if (job == null) {
            parts.centered(new Area(24, 120, 432, 10), Component.translatable("menu.wrights.jobs_none"), 1F, HoloStyle.MUTED);
            return;
        }
        about(parts, job);
        if (job.finished() || job.saving()) {
            blocks(parts, job, 166, 38, 184, 9);
        } else {
            crew(parts, job);
        }
        buttons(parts, job);
    }

    // ------------------------------------------------------------------ left

    private void about(MenuParts parts, JobLine job) {
        parts.panel(ABOUT, HoloStyle.INNER_EDGE);
        parts.add("model", MODEL, (draw, at, hover) -> {
            float x = at.x() + at.w() / 2F;
            draw.platform(x, at.y() + at.h() - 18, 40, !job.finished(), false);
            JobText.picture(draw, job, x, at.y() + at.h() - 16, 36, 40, Util.getMillis() % 36_000L / 1000F * QuickEditModel.DEGREES_PER_SECOND);
        });
        int x = ABOUT.x() + 6;
        int w = ABOUT.w() - 12;
        parts.name(new Area(x, 98, w, 10), job.name(), 1.1F, HoloStyle.TEXT).tip(Component.literal(job.name()));
        // Why it waits can take three lines, so that no word is lost or gets too small.
        int y = JobText.reason(job) == null ? 123 : 137;
        if (y > 123) {
            parts.wrapped(new Area(x, 110, w, 24), JobText.state(job), 0.75F, JobText.color(job)).tip(JobText.state(job));
        } else {
            parts.text(new Area(x, 111, w, 9), JobText.state(job), 0.9F, JobText.color(job)).tip(JobText.state(job));
        }
        int percent = JobText.percent(job);
        if (JobText.harvests(job)) {
            parts.text(new Area(x, y, w, 9), JobText.crystals(job), 0.9F, HoloStyle.LIGHT_CYAN);
            y += LINE + 1;
        } else {
            parts.add("bar", new Area(x, y, w, 8), (draw, at, hover) -> {
                draw.bar(at.x(), at.y(), at.w() - 30, 8, 16, percent / 100F, HoloStyle.CYAN);
                draw.text(Component.literal(percent + "%"), at.x() + at.w() - 26, at.y(), 26, 0.9F, HoloStyle.TEXT);
            });
            parts.text(new Area(x, y + LINE + 1, w, 9), Component.translatable("menu.wrights.jobs_done_of", WrightsUi.count(job.done()), WrightsUi.count(job.total())), 0.85F, HoloStyle.LIGHT_CYAN);
            y += 2 * LINE + 1;
        }
        Component operations = JobText.soFar(job);
        if (operations != null) {
            parts.add("operations", new Area(x, y, w, 9), (draw, at, hover) -> draw.text(operations, at.x(), at.y(), at.w(), 0.85F, HoloStyle.LIGHT_CYAN));
            y += LINE;
        }
        Component each = JobText.each(job);
        if (each != null) {
            parts.text(new Area(x, y, w, 9), each, 0.85F, HoloStyle.LIGHT_CYAN).tip(each);
            y += LINE;
        }
        String left = WrightsClientState.timeLeft(job);
        Component time = !left.isEmpty() ? Component.translatable("menu.wrights.jobs_left", left)
                : job.workedTicks() >= 20 ? Component.translatable("history.wrights.took", WrightsClientState.formatSeconds(job.workedTicks() / 20)) : null;
        if (time != null && JobText.reason(job) == null) {
            parts.text(new Area(x, y, w, 9), time, 0.85F, HoloStyle.LIGHT_CYAN);
            y += LINE;
        }
        parts.text(new Area(x, y, w, 9), Component.translatable("menu.wrights.size", job.sizeX(), job.sizeY(), job.sizeZ()), 0.85F, HoloStyle.MUTED);
        y += LINE;
        // The place shows itself in the world.
        parts.add("place", new Area(x, y, w, LINE), (draw, at, hover) ->
                draw.text(Component.translatable("menu.wrights.jobs_place", JobCrew.at(job.anchor())), at.x(), at.y() + 1, at.w(), 0.85F, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.MUTED))
                .click(this::mark).tip(Component.translatable("menu.wrights.jobs_mark_tip"));
        y += LINE;
        for (Component line : java.util.Arrays.asList(JobText.source(job), JobText.skipped(job))) {
            if (line != null) {
                parts.text(new Area(x, y, w, 9), line, 0.85F, HoloStyle.MUTED).tip(line);
                y += LINE;
            }
        }
    }

    private void mark() {
        WrightsClientState.toggleMark(id);
    }

    /** @param most how many kinds there is room for */
    private void blocks(MenuParts parts, JobLine job, int x, int y, int w, int most) {
        List<JobText.Left> left = JobText.left(job);
        if (left.isEmpty()) {
            return;
        }
        parts.text(new Area(x, y, w, 9), Component.translatable("menu.wrights.jobs_blocks_left"), 0.9F, HoloStyle.LIGHT_CYAN);
        for (int i = 0; i < Math.min(most, left.size()); i++) {
            JobText.Left line = left.get(i);
            int have = JobText.carried(line.item());
            parts.add("left/" + i, new Area(x, y + 11 + i * 15, w, 14), (draw, at, hover) -> {
                draw.item(line.item().getDefaultInstance(), at.x() + 7, at.y() + 7, 13);
                draw.text(Component.literal(WrightsUi.count(line.count())), at.x() + 18, at.y() + 3, at.w() - 18, 0.9F, HoloStyle.TEXT);
            }).tip(Component.translatable("menu.wrights.jobs_block_tip", WrightsUi.count(line.count()), line.item().getDefaultInstance().getHoverName(), WrightsUi.count(have)));
        }
        if (left.size() > most) {
            MutableComponent rest = Component.empty();
            left.stream().skip(most).limit(20).forEach(line -> rest.append(rest.getSiblings().isEmpty() ? "" : "\n").append(WrightsUi.count(line.count()) + " ").append(line.item().getDefaultInstance().getHoverName()));
            parts.text(new Area(x, y + 13 + most * 15, w, 9), Component.translatable("menu.wrights.jobs_blocks_more", left.size() - most), 0.85F, HoloStyle.MUTED).tip(rest);
        }
    }

    // ------------------------------------------------------------------ the wrights

    private void crew(MenuParts parts, JobLine job) {
        List<JobCrew.Wright> on = JobCrew.on(job);
        boolean reaches = JobCrew.reaches(job);
        List<JobCrew.Wright> free = JobCrew.all().stream().filter(wright -> wright.job() == null).toList();
        List<JobCrew.Wright> busy = JobCrew.all().stream().filter(wright -> wright.job() != null && !wright.job().id().equals(id)).toList();
        parts.text(new Area(CREW.x(), 38, 110, 9), Component.translatable("menu.wrights.jobs_crew", on.size(), JobList.crew(job)), 0.9F, HoloStyle.LIGHT_CYAN);
        if (!job.undoing()) {
            parts.button("who", new Area(CREW.x() + 112, 33, 70, 15), Component.translatable("menu.wrights.crew_who"), false, () -> {
                if (frame != null) {
                    frame.open(new JobChoicePage(id, PacketDistributor::sendToServer, lock));
                }
            }).tip(Component.translatable("menu.wrights.crew_one_about"));
        }
        Component note = JobText.note(job);
        int rows = (note == null ? 0 : 1) + Math.max(1, on.size()) + 1 + Math.max(1, reaches ? free.size() : 0) + (busy.isEmpty() ? 0 : 1 + busy.size());
        int content = rows * ROW - 2;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - CREW.h()));
        parts.scroll(CREW, content, scroll, ROW, value -> scroll = value);
        int y = CREW.y() - scroll;
        if (note != null) {
            if (shows(y)) {
                parts.wrapped(new Area(CREW.x(), y + 2, CREW.w() - 6, 20), note, 0.85F, HoloStyle.LIGHT_CYAN).tip(note);
            }
            y += ROW;
        }
        if (on.isEmpty()) {
            note(parts, y, Component.translatable(job.quota() > 0 ? "screen.wrights.drones_waiting_quota" : "screen.wrights.drones_none_on", job.quota()));
            y += ROW;
        }
        for (JobCrew.Wright wright : on) {
            Component doing = JobCrew.doing(job, wright.id());
            Component where = JobCrew.where(job, wright.id());
            row(parts, wright, y, doing, where == null ? doing : doing.copy().append("\n").append(where), "-", "menu.wrights.crew_take_tip", false);
            y += ROW;
        }
        note(parts, y + 4, Component.translatable("menu.wrights.crew_free"));
        y += ROW;
        if (free.isEmpty() || !reaches) {
            note(parts, y, free.isEmpty() ? Component.translatable("screen.wrights.drones_none_free") : Component.translatable("screen.wrights.drones_none_free_range", free.size()));
            y += ROW;
        } else {
            for (JobCrew.Wright wright : free) {
                row(parts, wright, y, wright.tierName(), null, "+", "menu.wrights.crew_add_tip", true);
                y += ROW;
            }
        }
        if (!busy.isEmpty()) {
            note(parts, y + 4, Component.translatable("screen.wrights.drones_on_other_header"));
            y += ROW;
            for (JobCrew.Wright wright : busy) {
                row(parts, wright, y, Component.translatable("screen.wrights.drone_on_other", wright.job().name()), null, null, null, false);
                y += ROW;
            }
        }
        parts.clip(null);
    }

    private static boolean shows(int y) {
        return y + ROW > CREW.y() && y < CREW.y() + CREW.h();
    }

    private static void note(MenuParts parts, int y, Component text) {
        if (shows(y)) {
            parts.text(new Area(CREW.x(), y + 7, CREW.w() - 2, 9), text, 0.85F, HoloStyle.MUTED).tip(text);
        }
    }

    private void row(MenuParts parts, JobCrew.Wright wright, int y, @Nullable Component line, @Nullable Component tip, @Nullable String sign, @Nullable String signTip, boolean add) {
        if (!shows(y)) {
            return;
        }
        parts.add("wright/" + wright.id(), new Area(CREW.x(), y, CREW.w() - 2, ROW - 2), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
            draw.text(wright.name(), at.x() + 6, at.y() + 3, at.w() - 34, 0.9F, HoloStyle.TEXT);
            if (line != null) {
                draw.text(line, at.x() + 6, at.y() + 13, at.w() - 34, 0.75F, HoloStyle.LIGHT_CYAN);
            }
        }).tip(tip == null || wright.tier() <= 0 ? tip : tip.copy().append("\n").append(wright.tierName()));
        if (sign != null) {
            parts.button((add ? "add/" : "take/") + wright.id(), new Area(CREW.x() + CREW.w() - 22, y + 3, 16, 16), Component.literal(sign), false,
                    () -> PacketDistributor.sendToServer(new BlueprintPayloads.SetJobDrones(id, wright.id(), add))).lock(lock.get()).tip(Component.translatable(signTip));
        }
    }

    // ------------------------------------------------------------------ right

    private void buttons(MenuParts parts, JobLine job) {
        int y = 34;
        if (job.finished()) {
            right(parts, "redo", y, "menu.wrights.jobs_again", () -> jobs.redo(id)).tip(Component.translatable("menu.wrights.jobs_again_tip"));
            y += 22;
            if (job.canUndo() && WrightsConfig.allowUndo()) {
                right(parts, "undo", y, "menu.wrights.undo", () -> jobs.undo(id)).tip(Component.translatable("menu.wrights.jobs_undo_tip"));
                y += 22;
            }
        } else if (!job.undoing()) {
            right(parts, "pause", y, job.paused() ? "menu.wrights.jobs_go_on" : "menu.wrights.pause", () -> jobs.pause(id));
            y += 22;
            boolean asks = jobs.stopping(id);
            right(parts, "stop", y, asks ? "menu.wrights.jobs_stop_sure" : "menu.wrights.stop", () -> jobs.stop(id)).tip(Component.translatable("menu.wrights.jobs_stop_tip"));
            y += 22;
        }
        boolean marked = WrightsClientState.markedJobs.contains(id);
        parts.button("mark", new Area(RIGHT, y, RIGHT_W, 20), Component.translatable(marked ? "menu.wrights.jobs_marked" : "menu.wrights.jobs_mark"), marked, this::mark)
                .tip(Component.translatable("menu.wrights.jobs_mark_tip"));
        y += 22;
        if (JobCrew.visits()) {
            right(parts, "visit", y, "menu.wrights.jobs_visit", () -> jobs.visit(id));
            y += 22;
        }
        if (job.finished()) {
            right(parts, "remove", y, "menu.wrights.jobs_remove", () -> jobs.remove(id)).tip(Component.translatable("menu.wrights.jobs_remove_tip"));
        } else {
            if (!job.saving() && !job.undoing()) {
                parts.button("less", new Area(RIGHT, y, 20, 20), Component.literal("-"), false, () -> jobs.crew(id, -1)).lock(lock.get()).tip(Component.translatable("menu.wrights.jobs_less_tip"));
                parts.centered(new Area(RIGHT + 21, y + 6, RIGHT_W - 42, 9), Component.translatable("menu.wrights.jobs_wrights", JobList.crew(job)), 0.9F, HoloStyle.TEXT);
                parts.button("more", new Area(RIGHT + RIGHT_W - 20, y, 20, 20), Component.literal("+"), false, () -> jobs.crew(id, 1)).lock(lock.get()).tip(Component.translatable("menu.wrights.jobs_more_tip"));
                y += 22;
            }
            blocks(parts, job, RIGHT, y + 2, RIGHT_W, Math.max(1, (208 - y) / 15 - 1));
        }
    }

    private MenuParts.Part right(MenuParts parts, String name, int y, String label, Runnable click) {
        return parts.button(name, new Area(RIGHT, y, RIGHT_W, 20), Component.translatable(label), label.endsWith("sure"), click).lock(lock.get());
    }
}
