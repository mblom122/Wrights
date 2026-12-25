package com.wrights.client;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;

import com.wrights.crew.JobType;
import com.wrights.job.BuildJob;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.CrewPayloads;

import static org.junit.jupiter.api.Assertions.*;

class HarvestListTest {
    private static JobLine job(int n, int done, int total, int wait, boolean finished) {
        return new JobLine(new UUID(9, n), "Mine - Harvest", done, total, 0, 0, false, false, finished, false, false, false, false, "minecraft:overworld",
                new BlockPos(1, 2, 3), BlockPos.ZERO, 3, 3, 3, 0, List.of(), 0, BuildJob.HOLD_NONE, wait, 1, BlockPos.ZERO, false, false, 1, 4, "", false, List.of(), done, 0);
    }

    @AfterEach
    void empty() {
        WrightsClientState.jobs = List.of();
        CrewState.accept(new CrewPayloads.JobCrews(List.of()));
    }

    @Test
    void itListsTheHarvestsThatGoOnAndNothingElse() {
        WrightsClientState.jobs = List.of(job(1, 7, 7, BuildJob.WAIT_GROW, false), job(2, 4, 6, BuildJob.WAIT_FULL, false), job(3, 9, 9, BuildJob.WAIT_NONE, true),
                job(4, 1, 5, BuildJob.WAIT_NONE, false));
        CrewState.accept(new CrewPayloads.JobCrews(java.util.stream.IntStream.rangeClosed(1, 4)
                .mapToObj(n -> new CrewPayloads.JobCrewLine(new UUID(9, n), n == 4 ? JobType.QUARRY : JobType.HARVEST, null, null, null)).toList()));
        List<HarvestList.On> on = HarvestList.on();
        assertEquals(List.of(new UUID(9, 1), new UUID(9, 2)), on.stream().map(HarvestList.On::id).toList());
        assertTrue(on.get(0).ready() == 0 && on.get(0).taken() == 7 && !on.get(0).wrong(), "Waiting for crystals is no fault");
        assertEquals("menu.wrights.why_grow", ((TranslatableContents) on.get(0).state().getContents()).getKey());
        assertTrue(on.get(1).ready() == 2 && on.get(1).taken() == 4 && on.get(1).wrong(), "A full storage is for the player to see to");
    }
}
