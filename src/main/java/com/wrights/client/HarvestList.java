package com.wrights.client;

import java.util.List;
import java.util.UUID;

import net.minecraft.network.chat.Component;

/** The player's harvests that go on, from the jobs the client has already. It asks the server for nothing. */
final class HarvestList {
    /**
     * @param ready crystals that are full-grown now and not taken yet
     * @param taken all it has taken
     * @param state what it does or waits for, in the player's words
     * @param paused the player has paused it
     * @param wrong it waits for something the player has to see to
     */
    record On(UUID id, String name, int ready, int taken, Component state, boolean paused, boolean wrong) {
    }

    private HarvestList() {
    }

    static List<On> on() {
        return WrightsClientState.jobs.stream().filter(JobText::harvests)
                .map(job -> new On(job.id(), job.name(), Math.max(0, job.total() - job.done()), job.done(), JobText.state(job), job.paused(), JobText.color(job) == JobText.WAITS)).toList();
    }
}
