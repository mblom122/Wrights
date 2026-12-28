package com.wrights.client;

import java.util.List;
import java.util.UUID;
import java.util.function.LongSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads.JobControl;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.RoutinePayloads;

/** Every harvest that goes on, a row for each. */
final class HarvestListPage implements MenuPage {
    static final Area VIEW = new Area(24, 58, 426, 164);

    private final RoutineWorld world;
    private final RoutineList list;
    @Nullable
    private MenuFrame frame;

    HarvestListPage(RoutineWorld world, LongSupplier clock) {
        this.world = world;
        list = new RoutineList(VIEW, clock, world::lock);
    }

    static HarvestListPage live() {
        return new HarvestListPage(RoutineWorld.live(), net.minecraft.Util::getMillis);
    }

    @Override
    public String place() {
        return "harvests";
    }

    @Override
    public Component title() {
        return RoutineTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    static RoutineWorld.Shown shown(JobLine job) {
        return new RoutineWorld.Shown(job.id(), job.dimension(), HarvestList.boxes(job), Component.literal(job.name()));
    }

    private RoutineList.Row row(JobLine job) {
        UUID id = job.id();
        Component state = JobText.state(job);
        int color = JobText.color(job);
        return new RoutineList.Row(id, job.name(), Component.translatable("menu.wrights.list_two", world.place(job.anchor(), job.dimension()), HarvestList.size(job)), state,
                color == JobText.WAITS ? color : JobList.idle(job) ? HoloStyle.MUTED : MenuParts.GOOD, job.paused(),
                Component.literal(job.name()).append("\n").append(state).append("\n").append(JobText.crystals(job)).append("\n").append(Component.translatable("menu.wrights.list_open_tip")),
                world.far(job.dimension()), null, () -> {
                    if (frame != null) {
                        frame.open(new HarvestPage(id, world, net.minecraft.Util::getMillis));
                    }
                }, () -> world.show(List.of(shown(job))), () -> control(List.of(id), job.paused() ? JobControl.RESUME : JobControl.PAUSE), () -> control(List.of(id), JobControl.REMOVE));
    }

    private void control(List<UUID> jobs, int action) {
        world.send(new RoutinePayloads.JobsControl(jobs, action));
    }

    @Override
    public void parts(MenuParts parts) {
        RoutineTabs.add(parts, RoutineTabs.HARVEST, frame);
        List<JobLine> jobs = HarvestList.jobs();
        parts.text(new Area(24, 41, 280, 9), Component.translatable("menu.wrights.harvest_list_about"), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.button("settings", new Area(320, 34, 136, 20), Component.translatable("menu.wrights.harvest_settings"), false, () -> {
            if (frame != null) {
                frame.open(RoutineTabs.harvestTool());
            }
        }).tip(Component.translatable("menu.wrights.harvest_settings_tip"));
        List<UUID> ids = jobs.stream().map(JobLine::id).toList();
        List<JobLine> near = jobs.stream().filter(job -> world.here(job.dimension())).toList();
        list.parts(parts, jobs.stream().map(this::row).toList(), new RoutineList.All(near.isEmpty() ? Component.translatable("menu.wrights.list_other_world") : null,
                () -> world.show(near.stream().map(HarvestListPage::shown).toList()), pause -> control(ids, pause ? JobControl.PAUSE : JobControl.RESUME), () -> control(ids, JobControl.REMOVE)),
                Component.translatable("menu.wrights.harvest_list_empty"));
    }

    @Override
    public Action action() {
        return new Action(Component.translatable("menu.wrights.harvest_new"), RoutinesPage.harvestLock() != null ? RoutinesPage.harvestLock() : RoutineTabs.toolLock(),
                Component.translatable("menu.wrights.harvest_new_tip"), () -> {
                    if (!ControllerHand.take()) {
                        return;
                    }
                    WrightsClientConfig.setMineStyle(MineTool.HARVEST);
                    WrightsClientState.enterMine();
                    net.minecraft.client.Minecraft.getInstance().setScreen(null);
                });
    }
}
