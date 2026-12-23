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
        WrightsClientState.dockWaitRemaining = 17;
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
        assertFalse(WrightsClientState.dockWaiting());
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
