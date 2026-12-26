package com.wrights.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.JobType;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageBoard;

/**
 * What wrights carry by themselves, under Routines: a row for each kind of carrying that comes from the roles of the
 * player's chests. The chests are set up under Storage. Whatever else is carried gets its rows below {@link #content}.
 */
final class LogisticsPage implements MenuPage {
    private static final Area VIEW = new Area(24, 50, 426, 158);
    private static final int ROW_H = 44;
    private static final int STEP = 48;

    /** Carrying that comes from a role, by the role it comes from. */
    enum Kind {
        DUMP(ChestRole.DUMP), REQUEST(ChestRole.REQUEST), MACHINE(ChestRole.MACHINE);

        final ChestRole role;

        Kind(ChestRole role) {
            this.role = role;
        }

        String id() {
            return role.id();
        }
    }

    private final Supplier<StorageBoard.Counts> counts;
    private final Runnable ask;
    private final Consumer<String> open;
    @Nullable
    private MenuFrame frame;
    private int wait;
    private int scroll;

    /**
     * @param counts how many chests there are, or null before the server has answered
     * @param ask    asks the server for that
     * @param open   opens another page of the menu by its name
     */
    LogisticsPage(Supplier<StorageBoard.Counts> counts, Runnable ask, Consumer<String> open) {
        this.counts = counts;
        this.ask = ask;
        this.open = open;
    }

    static LogisticsPage live() {
        return new LogisticsPage(StorageTool::counts, StorageTool::askCounts, MainMenu::open);
    }

    @Override
    public Component title() {
        return RoutineTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        wait = 0;
    }

    @Override
    public void tick() {
        if (--wait <= 0) {
            wait = StoragePage.ASK_TICKS;
            ask.run();
        }
    }

    @Override
    public void parts(MenuParts parts) {
        RoutineTabs.add(parts, RoutineTabs.LOGISTICS, frame);
        parts.text(new Area(24, 38, 320, 9), Component.translatable("menu.wrights.logistics_by_itself"), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.button("who", new Area(364, 33, 92, 15), Component.translatable("menu.wrights.logistics_who"), false, () -> {
            if (frame != null) {
                frame.open(CrewPage.live(CrewPage.View.JOBS).on(CrewPage.View.JOBS, JobType.HAUL));
            }
        }).tip(Component.translatable("menu.wrights.logistics_who_tip"));
        List<Kind> kinds = List.of(Kind.values());
        int content = kinds.size() * STEP - (STEP - ROW_H);
        scroll = net.minecraft.util.Mth.clamp(scroll, 0, Math.max(0, content - VIEW.h()));
        parts.scroll(VIEW, content, scroll, STEP, value -> scroll = value);
        for (int i = 0; i < kinds.size(); i++) {
            kind(parts, kinds.get(i), VIEW.y() + i * STEP - scroll);
        }
        parts.clip(null);
        parts.button("storage", new Area(116, 228, 188, 22), Component.translatable("menu.wrights.logistics_to_storage"), false, () -> open.accept("storage"))
                .tip(Component.translatable("menu.wrights.logistics_to_storage_tip")).lock(StorageTool.lockedWhy());
    }

    /** What that kind of carrying does now: how many chests it is for, or the reason one of them waits. */
    Component state(Kind kind) {
        StorageBoard.Counts now = counts.get();
        if (now == null) {
            return Component.translatable("menu.wrights.storage_asking");
        }
        int chests = now.of(kind.role);
        return chests == 0 ? Component.translatable("menu.wrights.logistics_none_" + kind.id())
                : Component.translatable("menu.wrights.logistics_" + kind.id() + (chests == 1 ? "_one" : "_many"), chests);
    }

    private void kind(MenuParts parts, Kind kind, int y) {
        StorageBoard.Counts now = counts.get();
        boolean any = now != null && now.of(kind.role) > 0;
        int color = StorageTool.color(kind.role);
        parts.add("kind/" + kind.id(), new Area(VIEW.x(), y, VIEW.w(), ROW_H), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
            draw.rect(at.x() + 1, at.y() + 1, 3, at.h() - 2, color);
            draw.icon(StorageTool.icon(kind.role) + (any ? "_c" : "_g"), at.x() + 10, at.y() + 6, 39, 32, 1F);
        });
        parts.text(new Area(VIEW.x() + 58, y + 5, 340, 11), Component.translatable("menu.wrights.logistics_" + kind.id()), 1.1F, any ? HoloStyle.TEXT : HoloStyle.MUTED);
        parts.text(new Area(VIEW.x() + 58, y + 18, 360, 9), Component.translatable("menu.wrights.logistics_" + kind.id() + "_about"), 0.85F, HoloStyle.LIGHT_CYAN);
        parts.text(new Area(VIEW.x() + 58, y + 31, 360, 9), state(kind), 0.9F, any ? MenuParts.GOOD : HoloStyle.MUTED);
    }
}
