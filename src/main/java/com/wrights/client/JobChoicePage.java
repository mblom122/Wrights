package com.wrights.client;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.CrewPayloads;

/** Who does this one job. Nothing else changes by it. */
final class JobChoicePage implements MenuPage {
    private final UUID job;
    private final Consumer<CustomPacketPayload> send;
    private final Supplier<Component> lock;
    private final CrewPicker picker = new CrewPicker();
    @Nullable
    private MenuFrame frame;

    JobChoicePage(UUID job, Consumer<CustomPacketPayload> send, Supplier<Component> lock) {
        this.job = job;
        this.send = send;
        this.lock = lock;
    }

    @Override
    public boolean gone() {
        return JobList.job(job) == null || JobList.job(job).finished();
    }

    @Override
    public String place() {
        return "who " + job;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.crew_one_title");
    }

    @Override
    @Nullable
    public Component corner() {
        JobLine line = JobList.job(job);
        return line == null ? null : Component.literal(line.name());
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    @Override
    public void tick() {
        JobLine line = JobList.job(job);
        if ((line == null || line.finished()) && frame != null) {
            frame.back();
        }
    }

    @Override
    public void parts(MenuParts parts) {
        CrewPayloads.JobCrewLine line = CrewState.job(job);
        JobType type = line == null ? JobType.BUILD : line.type();
        CrewChoice own = line == null ? null : line.own();
        parts.text(new Area(24, 40, 290, 9), Component.translatable("menu.wrights.crew_one_about"), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.button("usual", new Area(320, 35, 136, 18), Component.translatable("menu.wrights.crew_one_usual"), own == null, () -> send.accept(new CrewPayloads.SetJobCrew(job, null)))
                .lock(lock.get()).tip(CrewPicker.brief(CrewState.choice(type)));
        picker.parts(parts, new Area(24, 60, 432, 160), own != null ? own : CrewState.choice(type), next -> send.accept(new CrewPayloads.SetJobCrew(job, next)), lock.get());
    }
}
