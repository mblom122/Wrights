package com.wrights.client;

import java.util.List;
import java.util.UUID;
import java.util.function.LongSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.CrewChoice;
import com.wrights.dig.DigMode;
import com.wrights.job.HarvestJobs;
import com.wrights.network.BlueprintPayloads.JobControl;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.CrewPayloads;
import com.wrights.network.RoutinePayloads;

/**
 * One harvest: its name, its area, who takes the crystals and how. Nothing else changes by it. The name, who and how are sent
 * when the player saves, and only what they changed. Its area is changed in the world, where it is saved by itself.
 */
final class HarvestPage implements MenuPage {
    private static final Area NAME = new Area(24, 36, 200, 20);
    private static final Area PLACE = new Area(24, 78, 212, 142);
    private static final Area WORK = new Area(244, 78, 212, 142);

    private final UUID id;
    private final RoutineWorld world;
    private final RowClicks clicks;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private EditBox name;
    /** What the player has changed here and not saved; null for what is as it was. */
    @Nullable
    private String called;
    @Nullable
    private Integer crew;
    @Nullable
    private DigMode dig;
    /** The player chose wrights. {@link #who} is null for the usual ones. */
    private boolean chose;
    @Nullable
    private CrewChoice who;

    HarvestPage(UUID id, RoutineWorld world, LongSupplier clock) {
        this.id = id;
        this.world = world;
        clicks = new RowClicks(clock);
    }

    static HarvestPage live(UUID id) {
        return new HarvestPage(id, RoutineWorld.live(), net.minecraft.Util::getMillis);
    }

    @Override
    public boolean gone() {
        return JobList.job(id) == null || JobList.job(id).finished();
    }

    @Override
    public String place() {
        return "harvest " + id;
    }

    @Override
    public Component title() {
        return RoutineTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        name = frame.field(NAME, Component.translatable("menu.wrights.harvest_name"), HarvestJobs.MAX_NAME);
        name.setValue(called != null ? called : HarvestList.name(id));
        name.setResponder(this::rename);
    }

    @Override
    public Component backLabel() {
        return Component.translatable("menu.wrights.edit_cancel");
    }

    @Override
    public void entered() {
        if (frame != null) {
            frame.setFocused(null);
        }
    }

    void rename(String value) {
        called = value.strip().equals(HarvestList.name(id)) ? null : value;
    }

    private boolean changed() {
        return called != null || crew != null || dig != null || chose;
    }

    private void save() {
        if (called != null) {
            world.send(new RoutinePayloads.HarvestName(id, called.strip()));
        }
        if (crew != null) {
            world.send(new RoutinePayloads.HarvestCrew(id, crew));
        }
        if (dig != null) {
            world.send(new RoutinePayloads.HarvestDig(id, dig));
        }
        if (chose) {
            world.send(new CrewPayloads.SetJobCrew(id, who));
        }
        called = null;
        crew = null;
        dig = null;
        chose = false;
        if (frame != null) {
            frame.back();
        }
    }

    @Override
    public Action action() {
        return new Action(Component.translatable("menu.wrights.edit_save"), world.lock() != null ? world.lock() : changed() ? null : Component.translatable("menu.wrights.edit_same"), this::save);
    }

    @Override
    public void tick() {
        JobLine job = JobList.job(id);
        if (job == null || job.finished()) {
            if (frame != null) {
                frame.back();
            }
            return;
        }
        if (name != null) {
            name.setEditable(world.lock() == null);
            if (!name.isFocused() && called == null && !job.name().equals(name.getValue())) {
                // It got another name while the page was open.
                name.setValue(job.name());
            }
        }
    }

    @Override
    public void parts(MenuParts parts) {
        JobLine job = JobList.job(id);
        if (job == null) {
            parts.centered(new Area(24, 120, 432, 10), Component.translatable("menu.wrights.jobs_none"), 1F, HoloStyle.MUTED);
            return;
        }
        RoutineTabs.add(parts, RoutineTabs.HARVEST, frame, true);
        Component state = JobText.state(job);
        parts.text(new Area(232, 38, 224, 9), JobText.crystals(job), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.wrapped(new Area(24, 60, 432, 16), state, 0.9F, JobText.color(job)).tip(state);
        place(parts, job);
        work(parts, job);
        Component lock = world.lock();
        parts.button("pause", new Area(112, 228, 96, 22), Component.translatable(job.paused() ? "menu.wrights.jobs_go_on" : "menu.wrights.pause"), false,
                () -> control(job.paused() ? JobControl.RESUME : JobControl.PAUSE)).lock(lock);
        boolean asks = clicks.asking(id);
        parts.button("delete", new Area(212, 228, 96, 22), Component.translatable(asks ? "menu.wrights.plans_delete_sure" : "menu.wrights.delete"), asks, () -> {
            if (clicks.sure(id)) {
                control(JobControl.REMOVE);
            }
        }).lock(lock);
    }

    private void control(int action) {
        world.send(new RoutinePayloads.JobsControl(List.of(id), action));
    }

    private void place(MenuParts parts, JobLine job) {
        parts.panel(PLACE, HoloStyle.INNER_EDGE);
        int x = PLACE.x() + 8;
        int w = PLACE.w() - 16;
        Component far = world.far(job.dimension());
        Component tip = Component.translatable("menu.wrights.list_show_tip");
        Runnable show = () -> world.show(List.of(HarvestListPage.shown(job)));
        parts.text(new Area(x, PLACE.y() + 7, w, 10), Component.translatable("menu.wrights.harvest_reach"), 1F, HoloStyle.LIGHT_CYAN);
        parts.text(new Area(x, PLACE.y() + 21, w, 11), HarvestList.size(job), 1.1F, HoloStyle.TEXT);
        spot(parts, "place", new Area(x, PLACE.y() + 35, w, 12), world.place(job.anchor(), job.dimension()), show).tip(tip).lock(far);
        parts.button("show", new Area(x, PLACE.y() + 51, w / 2 - 2, 20), Component.translatable("menu.wrights.jobs_mark"), false, show).tip(tip).lock(far);
        parts.button("area", new Area(x + w / 2 + 2, PLACE.y() + 51, w / 2 - 2, 20), Component.translatable("menu.wrights.harvest_change"), false, this::change)
                .tip(Component.translatable("menu.wrights.harvest_change_tip"))
                .lock(changed() ? Component.translatable("menu.wrights.harvest_change_first") : far != null ? Component.translatable("menu.wrights.harvest_change_world") : RoutineTabs.toolLock());

        RoutinePayloads.Zone zone = HarvestList.zone(id);
        BlockPos chest = zone == null ? null : zone.chest().orElse(null);
        parts.text(new Area(x, PLACE.y() + 84, w, 10), Component.translatable("menu.wrights.harvest_goes"), 1F, HoloStyle.LIGHT_CYAN);
        if (chest == null) {
            parts.wrapped(new Area(x, PLACE.y() + 98, w, 30), Component.translatable("hud.wrights.mine_drops_inventory"), 0.9F, HoloStyle.TEXT);
        } else {
            Component name = Component.translatable("menu.wrights.harvest_chest", JobCrew.at(chest));
            spot(parts, "chest", new Area(x, PLACE.y() + 97, w, 12), name,
                    () -> world.show(List.of(new RoutineWorld.Shown("chest/" + id, job.dimension(), List.of(new AABB(chest)), name)))).tip(tip).lock(far);
        }
    }

    /** A place that shows itself in the world at a click. */
    private static MenuParts.Part spot(MenuParts parts, String id, Area area, Component text, Runnable show) {
        return parts.add(id, area, (draw, at, hover) -> draw.text(text, at.x(), at.y() + 2, at.w(), 0.9F, hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN)).click(show);
    }

    private void work(MenuParts parts, JobLine job) {
        parts.panel(WORK, HoloStyle.INNER_EDGE);
        int x = WORK.x() + 8;
        int w = WORK.w() - 16;
        Component lock = world.lock();
        RoutinePayloads.Zone zone = HarvestList.zone(id);
        int crew = this.crew != null ? this.crew : zone == null ? 0 : zone.crew();
        DigMode dig = this.dig != null ? this.dig : zone == null ? null : zone.mode();
        int most = JobList.most(job);
        parts.text(new Area(x, WORK.y() + 7, w, 10), Component.translatable("menu.wrights.crew_who"), 1F, HoloStyle.LIGHT_CYAN);
        parts.button("less", new Area(x, WORK.y() + 21, 20, 20), Component.literal("-"), false, () -> crew(crew == 0 ? 1 : Math.max(1, crew - WrightsUi.nudgeStep())))
                .lock(lock).tip(Component.translatable("menu.wrights.jobs_less_tip"));
        parts.centered(new Area(x + 22, WORK.y() + 27, 76, 9), crew == 0 ? Component.translatable("menu.wrights.harvest_crew_any") : crew == 1 ? Component.translatable("menu.wrights.harvest_crew_one")
                : Component.translatable("menu.wrights.jobs_wrights", crew), 0.9F, HoloStyle.TEXT);
        parts.button("more", new Area(x + 100, WORK.y() + 21, 20, 20), Component.literal("+"), false, () -> crew(Math.min(most, crew + WrightsUi.nudgeStep())))
                .lock(lock).tip(Component.translatable("menu.wrights.jobs_more_tip"));
        parts.button("any", new Area(x + 124, WORK.y() + 21, w - 124, 20), Component.translatable("menu.wrights.harvest_crew_any"), crew == 0, () -> crew(0))
                .lock(lock).tip(Component.translatable("menu.wrights.harvest_crew_any_tip"));
        parts.button("who", new Area(x, WORK.y() + 45, w, 20), Component.translatable("menu.wrights.harvest_who"), false, () -> {
            if (frame != null) {
                frame.open(new JobChoicePage(id, () -> chose ? who : JobChoicePage.own(id), next -> {
                    who = next;
                    chose = !java.util.Objects.equals(next, JobChoicePage.own(id));
                }, world::lock));
            }
        }).tip(Component.translatable("menu.wrights.crew_one_about"));

        parts.text(new Area(x, WORK.y() + 84, w, 10), Component.translatable("menu.wrights.dig_way"), 1F, HoloStyle.LIGHT_CYAN);
        List<DigMode> modes = java.util.Arrays.stream(DigMode.values()).filter(DigMode::keeps).toList();
        List<Area> places = QuickEditLayout.split(new Area(x, WORK.y() + 97, w, 20), modes.size(), 3);
        for (int i = 0; i < modes.size(); i++) {
            DigMode mode = modes.get(i);
            parts.button("dig/" + mode.id(), places.get(i), Component.translatable(DigCards.key(mode, mode == DigMode.KEEP ? "_short" : "")), dig == mode,
                    () -> dig(mode)).tip(Component.translatable(DigCards.key(mode, "_tip"))).lock(lock != null ? lock : DigCards.lock(mode, true));
        }
        parts.wrapped(new Area(x, WORK.y() + 122, w, 18), Component.translatable("menu.wrights.harvest_only"), 0.85F, HoloStyle.MUTED);
    }

    void dig(DigMode mode) {
        RoutinePayloads.Zone zone = HarvestList.zone(id);
        dig = zone != null && zone.mode() == mode ? null : mode;
    }

    private void crew(int wrights) {
        RoutinePayloads.Zone zone = HarvestList.zone(id);
        crew = zone != null && zone.crew() == wrights ? null : wrights;
    }

    /** Puts the tool in the hand, and the next two corners are the new area of this harvest. */
    private void change() {
        if (!ControllerHand.take()) {
            return;
        }
        MineTool.choose(MineTool.HARVEST);
        WrightsClientState.enterMine();
        HarvestZone.edit(id);
        ZoneGlow.hide(id);
        Minecraft.getInstance().setScreen(null);
    }
}
