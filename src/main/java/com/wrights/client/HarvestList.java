package com.wrights.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;

import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.RoutinePayloads;

/** The player's harvests that go on, from the jobs the client has already. It asks the server for nothing. */
public final class HarvestList {
    /**
     * @param ready crystals that are full-grown now and not taken yet
     * @param taken all it has taken
     * @param state what it does or waits for, in the player's words
     * @param paused the player has paused it
     * @param wrong it waits for something the player has to see to
     */
    record On(UUID id, String name, int ready, int taken, Component state, boolean paused, boolean wrong) {
    }

    private static Map<UUID, RoutinePayloads.Zone> zones = Map.of();

    private HarvestList() {
    }

    /** The areas and settings of all of them. */
    public static void accept(RoutinePayloads.HarvestZones list) {
        Map<UUID, RoutinePayloads.Zone> next = new HashMap<>();
        list.zones().forEach(zone -> next.put(zone.job(), zone));
        zones = next;
    }

    static void reset() {
        zones = Map.of();
    }

    /** Null when the server has not said, or it is over. */
    @Nullable
    static RoutinePayloads.Zone zone(UUID id) {
        return zones.get(id);
    }

    static String name(UUID id) {
        JobLine job = JobList.job(id);
        return job == null ? "" : job.name();
    }

    /** What to outline for it. */
    static List<AABB> boxes(JobLine job) {
        RoutinePayloads.Zone zone = zone(job.id());
        if (zone == null) {
            BlockPos at = job.origin();
            return List.of(new AABB(at.getX(), at.getY(), at.getZ(), at.getX() + job.sizeX(), at.getY() + job.sizeY(), at.getZ() + job.sizeZ()));
        }
        return zone.areas().stream().map(area -> new AABB(area.min().getX(), area.min().getY(), area.min().getZ(), area.max().getX() + 1, area.max().getY() + 1, area.max().getZ() + 1)).toList();
    }

    /** "Only this block", "9 x 6 x 12", or how many places it has. */
    static Component size(JobLine job) {
        RoutinePayloads.Zone zone = zone(job.id());
        if (zone != null && zone.areas().size() == 1) {
            RoutinePayloads.Box area = zone.areas().getFirst();
            return ToolViews.sides(area.max().getX() - area.min().getX() + 1, area.max().getY() - area.min().getY() + 1, area.max().getZ() - area.min().getZ() + 1);
        }
        return zone == null ? ToolViews.sides(job.sizeX(), job.sizeY(), job.sizeZ()) : Component.translatable("menu.wrights.harvest_places", zone.areas().size());
    }

    static List<JobLine> jobs() {
        return WrightsClientState.jobs.stream().filter(JobText::harvests).toList();
    }

    static List<On> on() {
        return jobs().stream()
                .map(job -> new On(job.id(), job.name(), Math.max(0, job.total() - job.done()), job.done(), JobText.state(job), job.paused(), JobText.color(job) == JobText.WAITS)).toList();
    }
}
