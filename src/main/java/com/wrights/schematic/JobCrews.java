package com.wrights.schematic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.wrights.job.BuildJob;

/**
 * Which of one player's jobs each wright is on, and how many of them have any. Every job that waits asks for each wright that
 * may come, every tick, and without this each of those questions went through all the jobs.
 *
 * @param changes {@link BuildJob#crewChanges} when it was worked out. After another change it says nothing any more.
 */
record JobCrews(int changes, Map<UUID, List<BuildJob>> wrights, int working) {
    static JobCrews of(List<BuildJob> jobs) {
        int changes = BuildJob.crewChanges();
        Map<UUID, List<BuildJob>> wrights = new HashMap<>();
        int working = 0;
        for (BuildJob job : jobs) {
            for (UUID wright : job.crewUnits()) {
                wrights.computeIfAbsent(wright, id -> new ArrayList<>(1)).add(job);
            }
            working += !job.finished() && job.kind() != BuildJob.Kind.COPY && job.holdsWrights() ? 1 : 0;
        }
        return new JobCrews(changes, wrights, working);
    }

    List<BuildJob> with(UUID wright) {
        return wrights.getOrDefault(wright, List.of());
    }
}
