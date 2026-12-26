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
     * @param crew   how many wrights are ready, and what the others do
     * @param energy percent, or -1 without a port
     * @param tier   the best wright's tier, or 0 without one
     * @param running how many jobs run
     * @param job    the first job that runs, or null
     * @param waiting how many jobs wait
     * @param routines how many harvests only watch
     */
    record Status(boolean held, CrewCount crew, int energy, int tier, int running, @Nullable Job job, int waiting, int routines) {
        Status(boolean held, CrewCount crew, int energy, int tier, int running, @Nullable Job job, int waiting) {
            this(held, crew, energy, tier, running, job, waiting, 0);
        }

        Status(boolean held, CrewCount crew, int energy, int tier, int running, @Nullable Job job) {
            this(held, crew, energy, tier, running, job, 0, 0);
        }
    }

    /** The colour of what is new. */
    static final int NEWS = 0xFFFFA62B;
    private static final int[] PLATFORM_X = {197, 271, 345, 419};
    private static final int PLATFORM_Y = 140;
    /** The wright itself is the button to the wrights. */
    private static final Area WRIGHTS = new Area(24, 38, 124, 128);
    private static final Area CARD = new Area(24, 170, 124, 38);
    private static final Area LINE = new Area(160, 184, 296, 10);
    private static final List<String> ORDER = List.of("build", "dig", "routines");
    private static final String[] BUTTONS = {"blueprints", "research", "hangar", "learn", "settings"};
    /** As wide as their names need, so that Link has room after them. */
    private static final int[] WIDE = {84, 77, 64, 73, 77};
    private static final Area LINK = new Area(414, 226, 42, 24);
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
            return new Status(false, CrewCount.NONE, -1, 0, 0, null);
        }
        WrightHomes.Nearby near = WrightHomes.nearby(player);
        int tier = near.units().stream().mapToInt(unit -> unit.parts().chassis()).max().orElse(0);
        Job job = WrightsClientState.jobs.stream().filter(FrontPage::runs).findFirst()
                .map(line -> new Job(Component.literal(line.name()), WrightsClientState.percent(line), WrightsClientState.timeLeft(line))).orElse(null);
        int running = (int) WrightsClientState.jobs.stream().filter(FrontPage::runs).count();
        return new Status(ControllerItem.isHeld(player), CrewCount.of(near), near.energyPercent(), tier, running, job,
                (int) WrightsClientState.jobs.stream().filter(line -> line.queued() && !line.finished() && !line.saving() && !JobList.idle(line)).count(),
                (int) WrightsClientState.jobs.stream().filter(JobList::idle).count());
    }

    private static boolean runs(BlueprintPayloads.JobLine job) {
        return !job.finished() && !job.saving() && !job.queued() && !JobList.idle(job);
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

    /** What the card says when no job runs. */
    static Component idle(Status now) {
        return now.waiting() == 0 ? Component.translatable("menu.wrights.front_idle")
                : now.waiting() == 1 ? Component.translatable("menu.wrights.front_waits_one") : Component.translatable("menu.wrights.front_waits", now.waiting());
    }

    static Component line(Status now, @Nullable String over) {
        return over == null && now.held() ? Component.empty() : Component.translatable("menu.wrights.front_" + (over != null ? over : "no_controller"));
    }

    @Override
    public void parts(MenuParts parts) {
        Status now = status.get();
        MenuParts.Part wrights = parts.add("wrights", WRIGHTS, (draw, at, hover) -> {
            draw.platform(86, 116, 50, hover, now.tier() == 0);
            draw.graphics.flush();
            AgePage.wright(draw.graphics, Math.max(1, now.tier()), 86, 92, 86, now.tier() == 0 ? 0x500050 : LightTexture.FULL_BRIGHT);
            MenuParts.overItems(draw, () -> {
                Component rest = now.crew().rest();
                int up = rest == null ? 0 : 5;
                draw.centered(Component.translatable("hud.wrights.hold_wrights"), 86, 141 - up, at.w(), 1.25F, hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
                draw.centered(now.crew().first(), 86, 156 - up, at.w(), 0.9F, now.crew().all() == 0 ? HoloStyle.MUTED : HoloStyle.TEXT);
                if (rest != null) {
                    draw.centered(rest, 86, 161, at.w(), 0.85F, HoloStyle.MUTED);
                }
            });
        }).click(() -> open.accept("wrights"));
        job(parts, now);

        List<HoldMenu.Entry> entries = tools.get();
        String over = parts.over(wrights) ? "wrights" : null;
        MenuParts.Part jobs = parts.platform("jobs", PLATFORM_X[0], PLATFORM_Y, 35, 1F, "parts", Component.translatable("hud.wrights.main_jobs"), 1F, 72, false, 0, () -> open.accept("jobs"));
        if (parts.over(jobs)) {
            over = "jobs";
        }
        if (now.running() > 0) {
            parts.add("jobs_running", new Area(PLATFORM_X[0] + 18, PLATFORM_Y - 54, 17, 14), (draw, at, hover) -> MenuParts.overItems(draw, () -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.CYAN, HoloStyle.CYAN, HoloStyle.CYAN);
                draw.graphics.flush();
                draw.centered(Component.literal(now.running() > 99 ? "99+" : Integer.toString(now.running())), at.x() + at.w() / 2F + 0.3F, at.y() + 3.5F, at.w() - 2, 1F, 0xFF10161E);
            }));
        }
        List<HoldMenu.Entry> groups = entries.stream().filter(entry -> !entry.id().equals("wrights") && !entry.id().equals("jobs"))
                // Locked ones stand last in the Shift menu. Here each keeps its place.
                .sorted(java.util.Comparator.comparing(entry -> ORDER.indexOf(entry.id()))).limit(PLATFORM_X.length - 1).toList();
        for (int i = 0; i < groups.size(); i++) {
            HoldMenu.Entry entry = groups.get(i);
            MenuParts.Part part = parts.platform(entry.id(), PLATFORM_X[i + 1], PLATFORM_Y, 35, 1F, entry.icon(), Component.translatable(entry.labelKey()),
                    1F, 72, false, i + 1, () -> open.accept(entry.id())).lock(entry.locked() && !entry.id().equals("routines") ? Component.translatable(entry.lockedKey()) : null);
            if (parts.over(part)) {
                over = entry.id();
            }
            if (entry.id().equals("routines") && now.routines() > 0) {
                parts.centered(new Area(PLATFORM_X[i + 1] - 36, 172, 72, 9), now.routines() == 1 ? Component.translatable("menu.wrights.front_routine_on")
                        : Component.translatable("menu.wrights.front_routines_on", now.routines()), 0.8F, HoloStyle.MUTED);
            }
        }
        parts.centered(LINE, line(now, over), 0.9F, over == null && !now.held() ? 0xFFFFA62B : HoloStyle.LIGHT_CYAN);

        HoldMenu.Entry copy = entries.stream().filter(entry -> entry.id().equals("build")).flatMap(entry -> entry.children().stream())
                .filter(entry -> entry.id().equals("copy")).findFirst().orElse(null);
        parts.button("link", LINK, Component.translatable("menu.wrights.wrights_tab_link"), false, () -> open.accept("link_now"))
                .tip(Component.translatable("menu.wrights.front_link_tip")).lock(now.held() ? null : Component.translatable("menu.wrights.controller_needed"));
        int left = 24;
        for (int i = 0; i < BUTTONS.length; i++) {
            Area at = new Area(left, 226, WIDE[i], 24);
            left += WIDE[i] + 3;
            String id = BUTTONS[i];
            if (id.equals("blueprints") && copy == null) {
                continue;
            }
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
                draw.centered(idle(now), at.x() + at.w() / 2F, at.y() + 15, at.w() - 10, 0.9F, now.waiting() > 0 ? HangarView.AMBER : HoloStyle.MUTED);
                return;
            }
            float left = Math.min(40, draw.font.width(job.left()) * 0.8F);
            draw.text(job.name(), at.x() + 7, at.y() + 7, at.w() - 18 - left, 1F, HoloStyle.TEXT);
            draw.text(Component.literal(job.left()), at.x() + at.w() - 7 - left, at.y() + 8, left, 0.8F, HoloStyle.LIGHT_CYAN);
            draw.bar(at.x() + 7, at.y() + 22, at.w() - 42, 8, 12, job.percent() / 100F, HoloStyle.CYAN);
            draw.text(Component.literal(job.percent() + "%"), at.x() + at.w() - 31, at.y() + 22, 26, 0.9F, HoloStyle.TEXT);
        }).click(() -> open.accept("jobs")).tip(Component.translatable("menu.wrights.front_jobs_tip"));
    }
}
