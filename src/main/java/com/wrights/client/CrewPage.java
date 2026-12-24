package com.wrights.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.JobLine;

/** Every wright and what it does. The chosen one can be sent to another job. */
final class CrewPage implements MenuPage {
    private static final Area LIST = new Area(24, 52, 226, 170);
    private static final Area SIDE = new Area(266, 38, 190, 184);
    private static final Area MOVES = new Area(272, 142, 172, 76);
    private static final int ROW = 24;
    private static final int MOVE_ROW = 19;

    private final Consumer<CustomPacketPayload> send;
    private final Supplier<Component> lock;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private UUID chosen;
    private int scroll;
    private int moveScroll;

    CrewPage(Consumer<CustomPacketPayload> send, Supplier<Component> lock) {
        this.send = send;
        this.lock = lock;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.jobs_title");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    @Override
    public void parts(MenuParts parts) {
        JobsPage.tabs(parts, JobsPage.Tab.CREW, frame);
        List<JobCrew.Wright> wrights = new ArrayList<>(JobCrew.all());
        wrights.sort(Comparator.comparing(wright -> wright.job() != null));
        long free = wrights.stream().filter(wright -> wright.job() == null).count();
        parts.text(new Area(LIST.x(), 38, LIST.w(), 9), wrights.isEmpty() ? Component.translatable("menu.wrights.front_none") : Component.translatable("menu.wrights.jobs_free", free, wrights.size()), 0.9F, HoloStyle.LIGHT_CYAN);
        int content = wrights.size() * ROW - 2;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
        parts.scroll(LIST, content, scroll, ROW, value -> scroll = value);
        for (int i = 0; i < wrights.size(); i++) {
            JobCrew.Wright wright = wrights.get(i);
            int y = LIST.y() + i * ROW - scroll;
            if (y + ROW <= LIST.y() || y >= LIST.y() + LIST.h()) {
                continue;
            }
            Component doing = wright.job() == null ? Component.translatable("menu.wrights.crew_is_free") : Component.translatable("screen.wrights.drone_on_other", wright.job().name());
            parts.add("wright/" + wright.id(), new Area(LIST.x(), y, LIST.w() - 2, ROW - 2), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), wright.id().equals(chosen), hover);
                draw.text(wright.name(), at.x() + 7, at.y() + 3, 140, 0.9F, HoloStyle.TEXT);
                draw.text(doing, at.x() + 7, at.y() + 13, at.w() - 14, 0.75F, wright.job() == null ? MenuParts.GOOD : HoloStyle.LIGHT_CYAN);
                if (wright.tierName() != null) {
                    float wide = Math.min(60, draw.font.width(wright.tierName()) * 0.8F);
                    draw.text(wright.tierName(), at.x() + at.w() - 7 - wide, at.y() + 4, wide, 0.8F, HoloStyle.MUTED);
                }
            }).click(() -> {
                chosen = wright.id();
                moveScroll = 0;
            });
        }
        parts.clip(null);
        parts.panel(SIDE, HoloStyle.INNER_EDGE);
        JobCrew.Wright one = wrights.stream().filter(wright -> wright.id().equals(chosen)).findFirst().orElse(null);
        if (one == null) {
            parts.wrapped(new Area(SIDE.x() + 8, 110, SIDE.w() - 16, 40), Component.translatable("screen.wrights.roster_pick"), 1F, HoloStyle.MUTED);
        } else {
            side(parts, one);
        }
    }

    private void side(MenuParts parts, JobCrew.Wright wright) {
        JobLine job = wright.job();
        parts.add("model", new Area(270, 42, 74, 74), (draw, at, hover) -> {
            draw.platform(307, 98, 30, false, false);
            draw.graphics.flush();
            AgePage.wright(draw.graphics, Math.max(1, wright.tier()), 307, 80, 52, LightTexture.FULL_BRIGHT);
        });
        parts.text(new Area(348, 46, 102, 10), wright.name(), 1F, HoloStyle.TEXT);
        if (wright.tierName() != null) {
            parts.text(new Area(348, 58, 102, 9), wright.tierName(), 0.9F, HoloStyle.MUTED);
        }
        Component doing = job == null ? Component.translatable("menu.wrights.crew_is_free") : JobCrew.doing(job, wright.id());
        parts.wrapped(new Area(348, 70, 102, 18), doing, 0.8F, job == null ? MenuParts.GOOD : HoloStyle.LIGHT_CYAN).tip(job == null ? doing : JobCrew.where(job, wright.id()));
        if (job != null) {
            boolean marked = WrightsClientState.wrightMarked(wright.id());
            parts.button("mark", new Area(348, 90, 102, 15), Component.translatable(marked ? "menu.wrights.jobs_marked" : "menu.wrights.jobs_mark"), marked, () -> WrightsClientState.toggleWright(wright.id()))
                    .tip(Component.translatable("menu.wrights.crew_mark_tip"));
            if (JobCrew.visits()) {
                parts.button("visit", new Area(348, 108, 102, 15), Component.translatable("menu.wrights.crew_visit"), false, () -> {
                    send.accept(new BlueprintPayloads.VisitWright(wright.id()));
                    if (frame != null) {
                        frame.onClose();
                    }
                });
            }
        }
        parts.text(new Area(MOVES.x(), 130, MOVES.w(), 9), Component.translatable("menu.wrights.crew_move"), 0.9F, HoloStyle.LIGHT_CYAN);
        List<JobLine> to = WrightsClientState.jobs.stream().filter(line -> !line.finished() && !line.saving()).toList();
        int content = (to.size() + 1) * MOVE_ROW - 2;
        moveScroll = Mth.clamp(moveScroll, 0, Math.max(0, content - MOVES.h()));
        parts.scroll(MOVES, content, moveScroll, MOVE_ROW, value -> moveScroll = value);
        move(parts, 0, wright, Util.NIL_UUID, Component.translatable("menu.wrights.crew_home"), job == null);
        for (int i = 0; i < to.size(); i++) {
            JobLine line = to.get(i);
            move(parts, i + 1, wright, line.id(), Component.literal(line.name()), job != null && job.id().equals(line.id()));
        }
        parts.clip(null);
    }

    private void move(MenuParts parts, int row, JobCrew.Wright wright, UUID job, Component label, boolean here) {
        parts.button("move/" + job, new Area(MOVES.x(), MOVES.y() + row * MOVE_ROW - moveScroll, MOVES.w() - 2, MOVE_ROW - 2), label, here, () -> {
            if (!here) {
                send.accept(new BlueprintPayloads.MoveDrone(wright.id(), job));
            }
        }).lock(lock.get());
    }
}
