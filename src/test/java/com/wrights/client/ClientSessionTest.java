package com.wrights.client;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.wrights.client.WrightsClientState.ActiveBuild;
import com.wrights.client.WrightsClientState.Ghost;

import static org.junit.jupiter.api.Assertions.*;

class ClientSessionTest {
    @AfterEach
    void disconnect() {
        WrightsClientState.resetSession(null);
    }

    @Test
    void disconnectClearsServerStateAndControllerPreviews() {
        WrightsClientState.libraryKnown = true;
        WrightsClientState.libraryGlobal = true;
        WrightsClientState.selected = UUID.randomUUID();
        WrightsClientState.generation = 500;
        WrightsClientState.markedJobs.add(UUID.randomUUID());
        WrightsClientState.editGhosts = List.of(cell(1, 2, 3));
        WrightsClientState.showCapturePreview(List.of(cell(4, 5, 6)), true);
        addJob("overworld");
        assertFalse(WrightsClientState.activeCellsIn("overworld").isEmpty());

        disconnect();

        assertFalse(WrightsClientState.libraryKnown);
        assertFalse(WrightsClientState.libraryGlobal);
        assertNull(WrightsClientState.selected);
        assertEquals(-1, WrightsClientState.generation);
        assertTrue(WrightsClientState.activeBuilds.isEmpty());
        assertTrue(WrightsClientState.activeCellsIn("overworld").isEmpty());
        assertTrue(WrightsClientState.markedJobs.isEmpty());
        assertTrue(WrightsClientState.editGhosts.isEmpty());
        assertTrue(WrightsClientState.captureGhosts.isEmpty());
        assertFalse(WrightsClientState.captureConcealed);
    }

    @Test
    void overlappingJobsOnlyHideThePreviewInTheirOwnDimensionUntilBothFinish() {
        UUID first = addJob("overworld");
        UUID second = addJob("overworld");
        UUID other = addJob("nether");
        long pos = BlockPos.asLong(12, 21, 32);
        assertTrue(WrightsClientState.activeCellsIn("end").isEmpty());
        var here = WrightsClientState.activeCellsIn("overworld");
        assertEquals(1, here.size());
        assertTrue(here.contains(pos));

        WrightsClientState.dropJobGhost(other, 2, 1, 2);
        WrightsClientState.dropJobGhost(first, 2, 1, 2);
        WrightsClientState.dropJobGhost(first, 2, 1, 2);
        assertTrue(here.contains(pos));
        WrightsClientState.dropJobGhost(second, 2, 1, 2);
        assertTrue(here.isEmpty());
        assertTrue(WrightsClientState.activeCellsIn("nether").isEmpty());
    }

    @Test
    void dropsTrackTheRelocatedCellAndKeepAllSixteenCoordinateBits() {
        JobGhosts cells = new JobGhosts(4);
        cells.put(cell(3, 4, 5));
        cells.put(cell(3, 4100, 5));
        cells.put(cell(65535, 65535, 65535));
        cells.put(cell(3, 4, 5));
        assertEquals(3, cells.view().size());
        assertTrue(cells.remove(3, 4, 5));
        assertFalse(cells.remove(3, 4, 5));
        assertTrue(cells.remove(65535, 65535, 65535));
        assertEquals(List.of(cell(3, 4100, 5)), cells.view());
        assertTrue(cells.remove(3, 4100, 5));
        assertTrue(cells.view().isEmpty());
    }

    /** To another place on the hotbar and back, and out of the world and in again: the tool that was in hand comes back. */
    @Test
    void everyToolComesBackWhenTheControllerDoes() {
        com.wrights.TestConfigs.fresh();
        java.util.Map<WrightsClientState.Mode, Runnable> tools = new java.util.LinkedHashMap<>();
        tools.put(WrightsClientState.Mode.JOBS, WrightsClientState::enterJobs);
        tools.put(WrightsClientState.Mode.STORAGE, WrightsClientState::enterStorage);
        tools.put(WrightsClientState.Mode.INFO, WrightsClientState::enterInfo);
        tools.put(WrightsClientState.Mode.LINK, WrightsClientState::enterLink);
        tools.put(WrightsClientState.Mode.MINE, WrightsClientState::enterMine);
        tools.forEach((mode, enter) -> {
            com.wrights.research.Research.acceptClient(com.wrights.research.ResearchSet.EMPTY, 1);
            enter.run();
            assertEquals(mode, WrightsClientState.mode);
            WrightsClientState.noteUnequipped();
            assertEquals(WrightsClientState.Mode.NONE, WrightsClientState.mode);
            WrightsClientState.tryResume();
            assertEquals(mode, WrightsClientState.mode, "another place on the hotbar and back");
            WrightsClientState.noteUnequipped();
            disconnect();
            com.wrights.research.Research.acceptClient(com.wrights.research.ResearchSet.EMPTY, 1);
            WrightsClientState.tryResume();
            assertEquals(mode, WrightsClientState.mode, "another game");
        });
    }

    /** Past Shape and on to Storage: the server's answer about Shape comes after that. */
    @Test
    void aLateAnswerDoesNotBringBuildBack() {
        for (WrightsClientState.Mode mode : List.of(WrightsClientState.Mode.STORAGE, WrightsClientState.Mode.MINE, WrightsClientState.Mode.LINK,
                WrightsClientState.Mode.JOBS, WrightsClientState.Mode.INFO, WrightsClientState.Mode.CARRY)) {
            assertTrue(WrightsClientState.keepsTask(mode, WrightsClientState.Mode.BUILD), mode.name());
            assertTrue(WrightsClientState.keepsTask(mode, WrightsClientState.Mode.NONE), mode.name());
        }
        assertTrue(WrightsClientState.keepsTask(WrightsClientState.Mode.BUILD, WrightsClientState.Mode.NONE));
        for (WrightsClientState.Mode mode : List.of(WrightsClientState.Mode.NONE, WrightsClientState.Mode.CAPTURE, WrightsClientState.Mode.SAVING)) {
            assertFalse(WrightsClientState.keepsTask(mode, WrightsClientState.Mode.BUILD), "A saved copy goes on to Build: " + mode);
        }
    }

    @Test
    void theStorageRoleIsWrittenDown() {
        com.wrights.TestConfigs.fresh();
        StorageTool.pick(3);
        assertEquals(3, com.wrights.WrightsClientConfig.LAST_ROLE.get());
        assertEquals(com.wrights.logistics.ChestRole.REQUEST, StorageTool.pick().role());
        StorageTool.pick(-1);
        assertEquals(5, com.wrights.WrightsClientConfig.LAST_ROLE.get());
        StorageTool.pick(1);
    }

    private static UUID addJob(String dimension) {
        UUID id = UUID.randomUUID();
        JobGhosts cells = new JobGhosts(2);
        cells.put(cell(2, 1, 2));
        cells.put(cell(3, 1, 2)); // Clipped out.
        WrightsClientState.activeBuilds.put(id,
                new ActiveBuild(new BlockPos(10, 20, 30), 3, 3, 3, cells, dimension, false));
        return id;
    }

    private static Ghost cell(int x, int y, int z) {
        return new Ghost(x, y, z, 1, 1, 1, 1);
    }
}
