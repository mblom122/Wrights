package com.wrights.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.crew.WrightNames;
import com.wrights.network.CrewPayloads;

/** What the server last said about who does which job. */
public final class CrewState {
    private static Map<JobType, CrewChoice> choices = Map.of();
    private static Map<UUID, CrewPayloads.JobCrewLine> jobs = Map.of();

    private static java.util.Set<UUID> stays = java.util.Set.of();

    private static Map<UUID, java.util.Set<JobType>> works = Map.of();

    private CrewState() {
    }

    /** Whether that wright always comes home to the port it lives in now. */
    static boolean stays(UUID wright) {
        return stays.contains(wright);
    }

    /** Shows the player's click at once. The server answers with the same. */
    static void stay(UUID wright, boolean on) {
        java.util.Set<UUID> next = new java.util.HashSet<>(stays);
        if (on ? next.add(wright) : next.remove(wright)) {
            stays = java.util.Set.copyOf(next);
        }
    }

    /** The kinds of job that wright takes. Empty when it takes any. */
    static java.util.Set<JobType> works(UUID wright) {
        return works.getOrDefault(wright, java.util.Set.of());
    }

    static boolean takes(UUID wright, JobType type) {
        return works(wright).isEmpty() || works(wright).contains(type);
    }

    /** Shows the player's click at once. The server answers with the same. */
    static void work(UUID wright, java.util.Set<JobType> kinds) {
        Map<UUID, java.util.Set<JobType>> next = new HashMap<>(works);
        if (kinds.isEmpty() || kinds.size() == JobType.values().length) {
            next.remove(wright);
        } else {
            next.put(wright, java.util.Set.copyOf(kinds));
        }
        works = Map.copyOf(next);
    }

    public static void accept(CrewPayloads.CrewSync sync) {
        choices = Map.copyOf(sync.choices());
        stays = sync.stays();
        works = Map.copyOf(sync.works());
        WrightNames.remember(sync.names());
    }

    public static void accept(CrewPayloads.JobCrews crews) {
        Map<UUID, CrewPayloads.JobCrewLine> next = new HashMap<>();
        crews.lines().forEach(line -> next.put(line.job(), line));
        jobs = next;
    }

    static CrewChoice choice(JobType type) {
        return choices.getOrDefault(type, CrewChoice.EVERYONE);
    }

    /** Who goes on that kind of job now, without the wrights that are set to other work. */
    static CrewChoice going(JobType type) {
        return choice(type).without(works.keySet().stream().filter(wright -> !takes(wright, type)).collect(java.util.stream.Collectors.toSet()));
    }

    /** Shows the player's click at once. The server answers with the same. */
    static void set(JobType type, CrewChoice choice) {
        Map<JobType, CrewChoice> next = new HashMap<>(choices);
        next.put(type, choice);
        choices = Map.copyOf(next);
    }

    @Nullable
    static CrewPayloads.JobCrewLine job(UUID job) {
        return jobs.get(job);
    }
}
