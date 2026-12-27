package com.wrights.client;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.job.JobEventLog;
import com.wrights.network.BlueprintPayloads.HistoryLine;

/** Everything that happened with the jobs, the newest first. */
final class HistoryPage implements MenuPage {
    private static final Area LIST = new Area(24, 52, 426, 170);
    private static final int ROW = 40;

    private int scroll;

    @Override
    public String place() {
        return "history";
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.jobs_all_finished");
    }

    @Override
    public void parts(MenuParts parts) {
        List<HistoryLine> lines = WrightsClientState.history;
        if (lines.isEmpty()) {
            parts.centered(new Area(24, 124, 432, 10), Component.translatable("menu.wrights.history_none"), 1F, HoloStyle.MUTED);
            return;
        }
        parts.text(new Area(24, 38, 300, 9), Component.translatable("menu.wrights.history_tip"), 0.9F, HoloStyle.LIGHT_CYAN);
        int content = lines.size() * ROW - 3;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
        parts.scroll(LIST, content, scroll, ROW, value -> scroll = value);
        for (int i = scroll / ROW; i < lines.size() && i * ROW - scroll < LIST.h(); i++) {
            HistoryLine line = lines.get(i);
            parts.add("line/" + i, new Area(LIST.x(), LIST.y() + i * ROW - scroll, LIST.w() - 2, ROW - 3), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
                draw.rect(at.x() + 4, at.y() + 5, 2, at.h() - 10, color(line.kind()));
                Component what = Component.translatable(title(line.kind()));
                float wide = Math.min(130, draw.font.width(what));
                draw.text(what, at.x() + 11, at.y() + 5, wide, 1F, color(line.kind()));
                draw.text(draw.cut(line.jobName() == null ? "" : line.jobName(), 270, 1F), at.x() + 19 + wide, at.y() + 5, 270, 1F, HoloStyle.TEXT);
                draw.text(stats(line), at.x() + 11, at.y() + 16, at.w() - 20, 0.85F, HoloStyle.LIGHT_CYAN);
                draw.text(detail(line), at.x() + 11, at.y() + 26, at.w() - 20, 0.85F, HoloStyle.MUTED);
            }).tip(detail(line));
        }
        parts.clip(null);
    }

    private static Component stats(HistoryLine line) {
        MutableComponent text = Component.empty();
        if (line.sizeX() > 0 && line.sizeY() > 0 && line.sizeZ() > 0) {
            next(text).append(Component.translatable("menu.wrights.size", line.sizeX(), line.sizeY(), line.sizeZ()));
        }
        if (line.blocks() > 0) {
            next(text).append(Component.translatable("menu.wrights.job_preview_blocks", WrightsUi.count(line.blocks())));
        }
        if (line.elapsedSeconds() > 0) {
            next(text).append(Component.translatable("history.wrights.took", WrightsClientState.formatSeconds(line.elapsedSeconds())));
        }
        if (line.location() != null && !line.location().isBlank()) {
            next(text).append(line.location());
        }
        return text;
    }

    private static MutableComponent next(MutableComponent text) {
        return text.getSiblings().isEmpty() ? text : text.append(", ");
    }

    private static Component detail(HistoryLine line) {
        return line.detail() == null || line.detail().isBlank() ? Component.translatable("history.wrights.detail_none") : Component.literal(line.detail());
    }

    private static String title(int kind) {
        return switch (kind) {
            case JobEventLog.COMPLETED -> "history.wrights.completed";
            case JobEventLog.STOPPED -> "history.wrights.stopped";
            case JobEventLog.UNDONE -> "history.wrights.undone";
            case JobEventLog.PAUSED -> "history.wrights.paused";
            case JobEventLog.RESUMED -> "history.wrights.resumed_title";
            case JobEventLog.STALLED_ITEMS -> "history.wrights.stalled";
            case JobEventLog.OUT_OF_RANGE -> "history.wrights.out_of_range";
            case JobEventLog.WRONG_DIMENSION -> "history.wrights.wrong_dimension";
            case JobEventLog.REJOINED -> "history.wrights.rejoined";
            case JobEventLog.LAUNCHED -> "history.wrights.launched";
            case JobEventLog.QUEUED -> "history.wrights.queued";
            case JobEventLog.REMOVED -> "history.wrights.removed_title";
            case JobEventLog.COPY_DONE -> "history.wrights.copy_done";
            case JobEventLog.UNDOING -> "history.wrights.undoing_title";
            case JobEventLog.SHARE_SPLIT -> "history.wrights.share_split_title";
            default -> "history.wrights.event";
        };
    }

    private static int color(int kind) {
        return switch (kind) {
            case JobEventLog.COMPLETED, JobEventLog.COPY_DONE, JobEventLog.REJOINED, JobEventLog.RESUMED, JobEventLog.LAUNCHED, JobEventLog.SHARE_SPLIT -> MenuParts.GOOD;
            case JobEventLog.STOPPED, JobEventLog.OUT_OF_RANGE, JobEventLog.WRONG_DIMENSION, JobEventLog.REMOVED -> MenuParts.BAD;
            case JobEventLog.STALLED_ITEMS, JobEventLog.PAUSED, JobEventLog.QUEUED, JobEventLog.UNDOING -> JobText.WAITS;
            default -> HoloStyle.MUTED;
        };
    }
}
