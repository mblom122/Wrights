package com.wrights.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.WrightHomes;
import com.wrights.item.ControllerItem;
import com.wrights.network.BlueprintPayloads;

/** The first page of the main menu: how the wrights are doing, and the way to everything else. */
final class FrontPage implements MenuPage {
    /** The job that is shown, with how far it is and how long it has left. */
    record Job(Component name, int percent, String left) {
    }

    /**
     * @param held   a controller is in the hand
     * @param energy percent, or -1 without a port
     * @param tier   the best wright's tier, or 0 without one
     * @param job    the first job that runs, or null
     */
    record Status(boolean held, int wrights, int busy, int energy, int tier, @Nullable Job job) {
    }

    /** The colour of what is new. */
    static final int NEWS = 0xFFFFA62B;
    private static final int[] PLATFORM_X = {212, 310, 408};
    private static final int PLATFORM_Y = 140;
    private static final Area CREW = new Area(24, 154, 124, 10);
    private static final Area CARD = new Area(24, 170, 124, 38);
    private static final Area LINE = new Area(160, 184, 296, 10);
    private static final String[] BUTTONS = {"blueprints", "research", "hangar", "learn", "settings"};
    private static final String[] ICONS = {"copy", "sphere", "tower", "path", "cube"};

    private final Supplier<Status> status;
    private final Supplier<List<HoldMenu.Entry>> tools;
    /** How many new lessons there are. */
    private final IntSupplier lessons;
    /** Opens a page by its name. */
    private final Consumer<String> open;

    FrontPage(Supplier<Status> status, Supplier<List<HoldMenu.Entry>> tools, IntSupplier lessons, Consumer<String> open) {
        this.status = status;
        this.tools = tools;
        this.lessons = lessons;
        this.open = open;
    }

    /** The state of the running game. */
    static Status look() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return new Status(false, 0, 0, -1, 0, null);
        }
        WrightHomes.Nearby near = WrightHomes.nearby(player);
        int busy = (int) near.units().stream().filter(unit -> !WrightsClientState.wrightFree(unit.id())).count();
        int tier = near.units().stream().mapToInt(unit -> unit.parts().chassis()).max().orElse(0);
        Job job = WrightsClientState.jobs.stream().filter(FrontPage::runs).findFirst()
                .map(line -> new Job(Component.literal(line.name()), WrightsClientState.percent(line), WrightsClientState.timeLeft(line))).orElse(null);
        return new Status(ControllerItem.isHeld(player), near.units().size(), busy, near.energyPercent(), tier, job);
    }

    private static boolean runs(BlueprintPayloads.JobLine job) {
        return !job.finished() && !job.saving() && !job.queued();
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.front_title");
    }

    @Override
    @Nullable
    public Component corner() {
        int energy = status.get().energy();
        return energy < 0 ? null : Component.translatable("menu.wrights.front_energy", energy + "%");
    }

    @Override
    public void opened(MenuFrame frame) {
        MainMenu.atFront();
    }

    static Component crew(Status now) {
        return now.wrights() == 0 ? Component.translatable("menu.wrights.front_none")
                : now.busy() == 0 ? Component.translatable("menu.wrights.front_free", now.wrights())
                : Component.translatable("menu.wrights.front_busy", now.busy(), now.wrights());
    }

    static Component line(Status now, @Nullable String over) {
        return Component.translatable("menu.wrights.front_" + (over != null ? over : now.held() ? "hint" : "no_controller"));
    }

    @Override
    public void parts(MenuParts parts) {
        Status now = status.get();
        parts.add("wright", new Area(30, 50, 112, 100), (draw, at, hover) -> {
            draw.platform(86, 122, 56, false, now.tier() == 0);
            draw.graphics.flush();
            AgePage.wright(draw.graphics, Math.max(1, now.tier()), 86, 96, 92, now.tier() == 0 ? 0x500050 : LightTexture.FULL_BRIGHT);
        });
        parts.centered(CREW, crew(now), 1F, now.wrights() == 0 ? HoloStyle.MUTED : HoloStyle.TEXT);
        job(parts, now);

        List<HoldMenu.Entry> entries = tools.get();
        String over = null;
        for (int i = 0; i < Math.min(PLATFORM_X.length, entries.size()); i++) {
            HoldMenu.Entry entry = entries.get(i);
            MenuParts.Part part = parts.platform(entry.id(), PLATFORM_X[i], PLATFORM_Y, 46, 1.25F, entry.icon(), Component.translatable(entry.labelKey()),
                    1F, 92, false, i, () -> open.accept(entry.id())).lock(entry.locked() ? Component.translatable(entry.lockedKey()) : null);
            if (parts.over(part)) {
                over = entry.id();
            }
        }
        parts.centered(LINE, line(now, over), 0.9F, over == null && !now.held() ? 0xFFFFA62B : HoloStyle.LIGHT_CYAN);

        HoldMenu.Entry copy = entries.stream().filter(entry -> entry.id().equals("build")).flatMap(entry -> entry.children().stream())
                .filter(entry -> entry.id().equals("copy")).findFirst().orElse(null);
        for (int i = 0; i < BUTTONS.length; i++) {
            String id = BUTTONS[i];
            if (id.equals("blueprints") && copy == null) {
                continue;
            }
            Area at = new Area(24 + i * 87, 226, 84, 24);
            String icon = ICONS[i];
            boolean locked = id.equals("blueprints") && copy.locked();
            int news = id.equals("learn") ? lessons.getAsInt() : 0;
            parts.add(id, at, (draw, area, hover) -> {
                draw.button(area.x(), area.y(), area.w(), area.h(), false, hover && !locked);
                draw.icon(icon + (locked ? "_g" : "_c"), area.x() + 4, area.y() + 4, 20, 16, 1F);
                draw.text(Component.translatable("menu.wrights.front_" + id), area.x() + 27, area.y() + 8, area.w() - (locked || news > 0 ? 45 : 31), 0.95F, locked ? HoloStyle.MUTED : HoloStyle.TEXT);
                if (locked) {
                    draw.lock(area.x() + area.w() - 11, area.y() + 8);
                }
                if (news > 0) {
                    draw.framed(area.x() + area.w() - 17, area.y() + 6, 13, 12, 3, NEWS, NEWS, NEWS);
                    draw.graphics.flush();
                    draw.centered(Component.literal(Integer.toString(news)), area.x() + area.w() - 10.2F, area.y() + 8, 11, 1F, 0xFF10161E);
                }
            }).click(() -> open.accept(id)).lock(locked ? Component.translatable(copy.lockedKey()) : null)
                    .tip(news > 0 ? Component.translatable(news == 1 ? "menu.wrights.front_news_one" : "menu.wrights.front_news", news) : null);
        }
    }

    private void job(MenuParts parts, Status now) {
        Job job = now.job();
        parts.add("job", CARD, (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            if (job == null) {
                draw.centered(Component.translatable("menu.wrights.front_idle"), at.x() + at.w() / 2F, at.y() + 15, at.w() - 10, 0.9F, HoloStyle.MUTED);
                return;
            }
            float left = Math.min(40, draw.font.width(job.left()) * 0.8F);
            draw.text(job.name(), at.x() + 7, at.y() + 7, at.w() - 18 - left, 1F, HoloStyle.TEXT);
            draw.text(Component.literal(job.left()), at.x() + at.w() - 7 - left, at.y() + 8, left, 0.8F, HoloStyle.LIGHT_CYAN);
            draw.bar(at.x() + 7, at.y() + 22, at.w() - 42, 8, 12, job.percent() / 100F, HoloStyle.CYAN);
            draw.text(Component.literal(job.percent() + "%"), at.x() + at.w() - 31, at.y() + 22, 26, 0.9F, HoloStyle.TEXT);
        }).click(() -> open.accept("wrights")).tip(Component.translatable("menu.wrights.front_jobs_tip"));
    }
}
