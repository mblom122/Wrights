package com.wrights.client;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.JobType;

/** Which kinds of job a wright takes: the button beside it, and the window where they are picked. */
final class WorkPick {
    /** Says which kinds of job a wright takes. None is any. */
    interface Pick {
        void work(UUID wright, Set<JobType> kinds);
    }

    private static final int COLUMNS = 3;
    private static final int ROW = 20;

    private WorkPick() {
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.port_work_" + key, values);
    }

    /** In a word or two: any work, the kind, or how many kinds. */
    static Component brief(Set<JobType> kinds) {
        return kinds.isEmpty() ? text("any") : kinds.size() == 1 ? CrewWrights.name(kinds.iterator().next()) : text("many", kinds.size());
    }

    static void button(MenuParts parts, Area area, HangarView.Wright wright, Runnable open) {
        Set<JobType> kinds = CrewState.works(wright.id());
        Component tip = text("pick_tip").copy();
        if (!kinds.isEmpty()) {
            var all = text("takes").copy();
            JobType.SHOWN.stream().filter(kinds::contains).forEach(kind -> all.append("\n- ").append(CrewWrights.name(kind)));
            tip = all.append("\n").append(tip);
        }
        parts.button("work", area, text("button", brief(kinds)), !kinds.isEmpty(), open).tip(tip);
    }

    /** Lists the kinds of job in {@code area}, which is a panel already. */
    static void parts(MenuParts parts, Area area, HangarView.Wright wright, Pick pick) {
        Set<JobType> kinds = CrewState.works(wright.id());
        int x = area.x() + 10;
        int w = area.w() - 20;
        parts.text(new Area(x, area.y() + 8, w - 30, 10), text("title", wright.labelled()), 1.25F, HoloStyle.TEXT);
        parts.button("work_any", new Area(x, area.y() + 28, w, ROW), text("any"), kinds.isEmpty(), () -> pick.work(wright.id(), Set.of())).tip(text("any_tip"));
        int wide = (w - (COLUMNS - 1) * 4) / COLUMNS;
        for (int i = 0; i < JobType.SHOWN.size(); i++) {
            JobType kind = JobType.SHOWN.get(i);
            boolean on = kinds.contains(kind);
            Area box = new Area(x + i % COLUMNS * (wide + 4), area.y() + 53 + i / COLUMNS * (ROW + 4), wide, ROW);
            parts.add("work_" + kind.id(), box, (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), on, hover);
                HangarView.markBox(draw, new Area(at.x() + 5, at.y() + 5, 10, 10), on);
                draw.text(CrewWrights.name(kind), at.x() + 20, at.y() + 6, at.w() - 24, 1F, HoloStyle.TEXT);
            }).click(() -> {
                Set<JobType> next = EnumSet.noneOf(JobType.class);
                next.addAll(kinds);
                if (!next.remove(kind)) {
                    next.add(kind);
                }
                pick.work(wright.id(), Set.copyOf(next));
            }).tip(Component.translatable("screen.wrights.port_work_" + kind.id() + "_tip"));
        }
        parts.wrapped(new Area(x, area.y() + 128, w, 20), text("about"), 1F, HoloStyle.MUTED);
    }
}
