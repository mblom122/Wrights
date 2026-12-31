package com.wrights.job;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.wrights.blueprint.MineLaunch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobTitlesTest {
    @Test
    void undoUsesPlaceOnceEvenWhenTheJobWasBuiltAsAShape() {
        var player = java.util.UUID.randomUUID();
        var pos = net.minecraft.core.BlockPos.ZERO;
        var job = BuildJob.shape(player, player, net.minecraft.world.level.Level.OVERWORLD, pos, pos);
        job.setPlaceTool(true);
        job.setBlueprintName("Place - Box");
        var title = JobTitles.jobTitle(null, null, job, "hud.wrights.task_undo");
        assertEquals("hud.wrights.tool_place",
                ((net.minecraft.network.chat.contents.TranslatableContents) title.getContents()).getKey());
        assertEquals("Box", title.getSiblings().getLast().getString());
        assertEquals("Place - Box", JobTitles.jobCardTitle(job, null));
    }

    /** Jobs keep the names worlds have saved, and the player reads the names of the menu. */
    @Test
    void jobsAreShownWithTheNamesOfTheMenu() {
        Map.of(MineLaunch.TITLE_QUARRY, "Dig - Quarry", MineLaunch.TITLE_DIG, "Dig - Tunnel", MineLaunch.TITLE_ORES, "Dig - Mine ores", MineLaunch.TITLE_STAIRS, "Dig - Stairs",
                MineLaunch.TITLE_HARVEST, "Harvest", "Exchange - Floor", "Swap - Floor", "Mirror - Mine", "Mirror - Dig", "Shape - Ring", "Shape - Ring", "Blueprint - Mine - House", "Blueprint - Mine - House")
                .forEach((saved, shown) -> assertEquals(shown, JobTitles.shown(saved)));
        assertTrue(MineLaunch.mineTitle(MineLaunch.TITLE_QUARRY), "The saved name was changed");
    }
}
