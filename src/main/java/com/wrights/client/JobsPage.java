package com.wrights.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads.JobLine;

/** What the wrights build and dig now, what waits, and what is finished. */
final class JobsPage implements MenuPage {
    /** The pages behind Wrights. */
    enum Tab {
        JOBS, CREW, STOCK, LINK, STORAGE;

        String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    static final Area VIEW = new Area(24, 52, 426, 170);
    private static final int CARD_H = 50;
    private static final int STEP = 55;
    private static final int ROW_H = 27;
    private static final int ROW_STEP = 30;
    private static final int COLUMN_W = 210;

    private static int scroll;

    private final JobList jobs;
    private final Supplier<Component> lock;
    @Nullable
    private MenuFrame frame;

    /** @param lock why nothing can be changed now, or null */
    JobsPage(JobList jobs, Supplier<Component> lock) {
        this.jobs = jobs;
        this.lock = lock;
    }

    static JobsPage live() {
        return new JobsPage(new JobList(PacketDistributor::sendToServer, net.minecraft.Util::getMillis), PlanActions::carries);
    }

    /** The tabs, on each of their pages. */
    static void tabs(MenuParts parts, Tab now, @Nullable MenuFrame frame) {
        for (Tab tab : Tab.values()) {
            parts.button("tab/" + tab.key(), new Area(226 + tab.ordinal() * 46, 13, 44, 16), Component.translatable("menu.wrights.jobs_tab_" + tab.key()), tab == now, () -> {
                if (frame != null && tab != now) {
                    java.util.function.Consumer<CustomPacketPayload> send = PacketDistributor::sendToServer;
                    frame.swap(switch (tab) {
                        case JOBS -> live();
                        case CREW -> new CrewPage(send, PlanActions::carries);
                        case STOCK -> new StockPage();
                        case LINK -> new LinkPage(send, PlanActions::holds);
                        case STORAGE -> StoragePage.live(null);
                    });
                }
            }).lock(tab == Tab.STORAGE ? StorageTool.lockedWhy() : null);
        }
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.jobs_title");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    /** The details of one job. */
    JobPage page(UUID job) {
        return new JobPage(job, jobs, lock);
    }

    private void open(UUID job) {
        if (frame != null) {
            frame.open(page(job));
        }
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        tabs(parts, Tab.JOBS, frame);
        List<JobLine> running = jobs.running();
        List<JobLine> waiting = jobs.waiting();
        List<JobLine> finished = jobs.finished();
        jobs.shown(places(running, waiting, finished));

        Component credits = JobText.credits();
        parts.text(new Area(24, 38, 200, 9), crew(), 0.9F, HoloStyle.LIGHT_CYAN);
        if (credits != null) {
            parts.text(new Area(250, 38, 200, 9), credits, 0.9F, JobText.creditColor()).tip(JobText.creditTip());
        }

        int top = running.isEmpty() ? 26 : running.size() * STEP;
        int rows = Math.max(1, Math.max(waiting.size(), finished.size()));
        int content = top + 20 + rows * ROW_STEP - (ROW_STEP - ROW_H);
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - VIEW.h()));
        parts.scroll(VIEW, content, scroll, STEP / 2, value -> scroll = value);
        if (running.isEmpty()) {
            parts.centered(new Area(VIEW.x(), VIEW.y() + 8 - scroll, VIEW.w(), 10), Component.translatable("menu.wrights.front_idle"), 1F, HoloStyle.MUTED);
        }
        for (int i = 0; i < running.size(); i++) {
            int y = VIEW.y() + i * STEP - scroll;
            if (shows(y, CARD_H)) {
                card(parts, running.get(i), y);
            }
        }
        int y = VIEW.y() + top - scroll;
        int right = VIEW.x() + VIEW.w() - 2 - COLUMN_W;
        heading(parts, VIEW.x(), y, "menu.wrights.jobs_waiting", waiting.size());
        heading(parts, right, y, "menu.wrights.jobs_finished", finished.size());
        if (!finished.isEmpty()) {
            parts.button("clear", new Area(right + COLUMN_W - 60, y, 60, 14), Component.translatable("menu.wrights.jobs_clear"), false, jobs::removeFinished)
                    .lock(lock.get()).tip(Component.translatable("menu.wrights.jobs_clear_tip"));
        }
        rows(parts, waiting, VIEW.x(), y + 18, "menu.wrights.jobs_none_wait");
        rows(parts, finished, right, y + 18, "menu.wrights.jobs_finished_empty");
        parts.clip(null);
        buttons(parts, running.size() + waiting.size());
    }

    /** Where each job stands. How many wait does not move what is finished beside it. */
    private static Map<UUID, Integer> places(List<JobLine> running, List<JobLine> waiting, List<JobLine> finished) {
        Map<UUID, Integer> places = new HashMap<>();
        for (int i = 0; i < running.size(); i++) {
            places.put(running.get(i).id(), i);
        }
        for (List<JobLine> column : List.of(waiting, finished)) {
            for (int i = 0; i < column.size(); i++) {
                places.put(column.get(i).id(), 1000 + running.size() * 1000 + i);
            }
        }
        return places;
    }

    private static Component crew() {
        var game = net.minecraft.client.Minecraft.getInstance();
        if (game == null || game.player == null) {
            return Component.translatable("menu.wrights.front_none");
        }
        FrontPage.Status now = FrontPage.look();
        return now.wrights() == 0 ? FrontPage.crew(now) : Component.translatable("menu.wrights.jobs_free", now.wrights() - now.busy(), now.wrights());
    }

    private static boolean shows(int y, int h) {
        return y + h > VIEW.y() && y < VIEW.y() + VIEW.h();
    }

    private static void heading(MenuParts parts, int x, int y, String key, int count) {
        Component text = count == 0 ? Component.translatable(key) : Component.translatable(key).append(" " + count);
        parts.text(new Area(x, y + 3, 140, 9), text, 1F, HoloStyle.LIGHT_CYAN);
    }

    /** Does it only when the card has stood still for a moment, so a click never hits another job. */
    private Runnable steady(UUID id, Runnable run) {
        return () -> {
            if (jobs.steady(id)) {
                run.run();
            }
        };
    }

    private void card(MenuParts parts, JobLine job, int y) {
        UUID id = job.id();
        int x = VIEW.x();
        parts.add("job/" + id, new Area(x, y, VIEW.w() - 2, CARD_H), (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), WrightsClientState.markedJobs.contains(id), hover);
            JobText.picture(draw, job, at.x() + 25, at.y() + 40, 19, 28, 30F);
            draw.text(draw.cut(job.name(), 195, 1F), at.x() + 52, at.y() + 6, 195, 1F, HoloStyle.TEXT);
            String left = WrightsClientState.timeLeft(job);
            Component state = left.isEmpty() || job.paused() ? JobText.state(job) : JobText.state(job).copy().append(", ").append(Component.translatable("menu.wrights.jobs_left", left));
            draw.text(state, at.x() + 52, at.y() + 19, 195, 0.9F, JobText.color(job));
            Component note = JobText.note(job);
            if (note != null) {
                draw.text(note, at.x() + 52, at.y() + 42, 195, 0.8F, HoloStyle.LIGHT_CYAN);
            }
            if (JobText.harvests(job)) {
                draw.text(JobText.crystals(job), at.x() + 52, at.y() + 31, 195, 0.9F, HoloStyle.LIGHT_CYAN);
            } else {
                int percent = JobText.percent(job);
                draw.bar(at.x() + 52, at.y() + 31, 164, 8, 24, percent / 100F, job.paused() ? JobText.WAITS : HoloStyle.CYAN);
                draw.text(Component.literal(percent + "%"), at.x() + 221, at.y() + 31, 28, 0.9F, HoloStyle.TEXT);
            }
        }).click(steady(id, () -> open(id))).tip(JobText.tip(job));
        if (!job.saving() && !job.undoing()) {
            parts.button("less/" + id, new Area(x + 262, y + 8, 14, 14), Component.literal("-"), false, steady(id, () -> jobs.crew(id, -1)))
                    .lock(lock.get()).tip(Component.translatable("menu.wrights.jobs_less_tip")).onTop();
            parts.centered(new Area(x + 278, y + 11, 24, 9), Component.literal(Integer.toString(JobList.crew(job))), 1F, HoloStyle.TEXT);
            parts.button("more/" + id, new Area(x + 304, y + 8, 14, 14), Component.literal("+"), false, steady(id, () -> jobs.crew(id, 1)))
                    .lock(lock.get()).tip(Component.translatable("menu.wrights.jobs_more_tip")).onTop();
            parts.centered(new Area(x + 256, y + 30, 68, 9), Component.translatable("menu.wrights.jobs_working_now", job.drones()), 0.8F, HoloStyle.LIGHT_CYAN);
        }
        if (!job.undoing()) {
            parts.button("pause/" + id, new Area(x + 334, y + 6, 82, 17), Component.translatable(job.paused() ? "menu.wrights.jobs_go_on" : "menu.wrights.pause"), false,
                    steady(id, () -> jobs.pause(id))).lock(lock.get()).onTop();
            stop(parts, id, new Area(x + 334, y + 27, 82, 17));
        }
    }

    private void stop(MenuParts parts, UUID id, Area area) {
        boolean asks = jobs.stopping(id);
        parts.button("stop/" + id, area, Component.translatable(asks ? "menu.wrights.jobs_stop_sure" : "menu.wrights.stop"), asks, steady(id, () -> jobs.stop(id)))
                .lock(lock.get()).tip(Component.translatable("menu.wrights.jobs_stop_tip")).onTop();
    }

    private void rows(MenuParts parts, List<JobLine> list, int x, int top, String nothing) {
        if (list.isEmpty()) {
            parts.text(new Area(x, top + 4, COLUMN_W, 9), Component.translatable(nothing), 0.9F, HoloStyle.MUTED);
        }
        for (int i = 0; i < list.size(); i++) {
            int y = top + i * ROW_STEP;
            if (!shows(y, ROW_H)) {
                continue;
            }
            JobLine job = list.get(i);
            UUID id = job.id();
            boolean undo = job.finished() && job.canUndo() && WrightsConfig.allowUndo();
            int room = COLUMN_W - 14 - (job.finished() && !undo ? 0 : 54);
            parts.add("job/" + id, new Area(x, y, COLUMN_W, ROW_H), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), WrightsClientState.markedJobs.contains(id), hover);
                Component note = JobText.note(job);
                Component state = note == null ? JobText.state(job) : Component.translatable("message.wrights.two_notes", JobText.state(job), note);
                var lines = draw.font.split(state, (int) (room / 0.75F));
                // Why it waits can take two lines.
                boolean two = lines.size() > 1 && (note != null || JobText.reason(job) != null);
                draw.text(draw.cut(job.name(), room, 0.95F), at.x() + 7, at.y() + (two ? 3 : 5), room, two ? 0.85F : 0.95F, HoloStyle.TEXT);
                if (two) {
                    draw.line(lines.get(0), at.x() + 7, at.y() + 11, 0.75F, JobText.color(job));
                    draw.line(lines.get(1), at.x() + 7, at.y() + 18.5F, 0.75F, JobText.color(job));
                } else {
                    draw.text(state, at.x() + 7, at.y() + 16, room, 0.8F, JobText.color(job));
                }
            }).click(steady(id, () -> open(id))).tip(JobText.tip(job));
            Area button = new Area(x + COLUMN_W - 56, y + 5, 50, 17);
            if (undo) {
                parts.button("undo/" + id, button, Component.translatable("menu.wrights.undo"), false, steady(id, () -> jobs.undo(id)))
                        .lock(lock.get()).tip(Component.translatable("menu.wrights.jobs_undo_tip")).onTop();
            } else if (!job.finished()) {
                stop(parts, id, button);
            }
        }
    }

    private void buttons(MenuParts parts, int live) {
        Component none = live == 0 ? Component.translatable("menu.wrights.jobs_none") : lock.get();
        parts.button("pause_all", new Area(112, 228, 84, 22), Component.translatable(live > 0 && jobs.allPaused() ? "menu.wrights.jobs_all_go_on" : "menu.wrights.pause_all"), false, jobs::pauseAll).lock(none);
        parts.button("stop_all", new Area(200, 228, 84, 22), Component.translatable(jobs.removingAll() ? "menu.wrights.jobs_stop_sure" : "menu.wrights.stop_all"), jobs.removingAll(), jobs::removeRunning)
                .lock(none).tip(Component.translatable("menu.wrights.jobs_stop_all_tip"));
        parts.button("history", new Area(288, 228, 84, 22), Component.translatable("menu.wrights.jobs_all_finished"), false, () -> {
            if (frame != null) {
                frame.open(new HistoryPage());
            }
        }).tip(Component.translatable("menu.wrights.jobs_history_tip"));
        if (!WrightsClientState.markedJobs.isEmpty() || !WrightsClientState.markedWrights.isEmpty()) {
            parts.button("unmark", new Area(376, 228, 80, 22), Component.translatable("menu.wrights.jobs_unmark"), false, () -> {
                WrightsClientState.clearMarkedJobs();
                WrightsClientState.markedWrights.clear();
            }).tip(Component.translatable("menu.wrights.clear_highlights"));
        }
    }
}
