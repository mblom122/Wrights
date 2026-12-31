package com.wrights.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuideWorkshopTest {
    @Test
    void stairGuidesFollowTheControllerOneFullBlockPerRow() {
        for (String id : java.util.List.of("stairs", "stairsdown", "keys", "modes")) {
            var cells = GuideForms.cells(GuideScene.get(id));
            assertEquals(12, cells.size(), id);
            for (int n = 0; n < cells.size(); n++) {
                int row = n / 3;
                int height = id.equals("stairsdown") ? 2 - row : row;
                assertEquals(new GuideRun.Cell(row + 1, height, n % 3 - 1), cells.get(n), id);
            }
            assertNull(new GuideRun(id).input());
            assertEquals("show.stairs_height", GuideSteps.at(id, 120).text());
            assertEquals("show.stairs_width", GuideSteps.at(id, 150).text());
            assertEquals("show.stairs_confirm", GuideSteps.at(id, 220).text());
        }
        assertNull(new GuideRun("build").input());
    }

    @Test
    void sortingAccountsForItemsInFlightAndSeeksInBothDirections() {
        GuideRun run = new GuideRun("chests");
        for (int i = GuideRun.END; i >= 0; i--) {
            run.scrub(i);
            int total = run.stock(0) + run.stock(1) + run.stock(2);
            assertTrue(total == 11 || total == 12);
            if (i <= 240) assertEquals(0, run.stock(2));
        }
        assertEquals(12, run.stock(1));
        run.scrub(GuideRun.END);
        assertEquals(6, run.stock(0));
        assertEquals(0, run.stock(1));
        assertEquals(6, run.stock(2));
    }

    @Test
    void practiceWaitsForEachCorrectStationAndCanReplay() {
        GuideRun run = new GuideRun("smelt");
        run.mode();
        assertFalse(run.select(1));
        run.tick();
        assertEquals(0, run.time());
        for (int step = 0; step < 3; step++) {
            assertTrue(run.waiting());
            assertTrue(run.select(step));
            for (int i = 0; i < 140; i++) run.tick();
            assertEquals(120 * (step + 1), run.time());
            assertFalse(run.playing());
        }
        run.toggle();
        assertTrue(run.waiting());
        assertEquals(0, run.time());
    }

    @Test
    void furnaceLoadsLightsSmeltsAndEmpties() {
        GuideRun run = new GuideRun("smelt");
        run.scrub(110);
        assertTrue(run.oreLoaded());
        assertFalse(run.lit());
        run.scrub(175);
        assertTrue(run.lit());
        assertTrue(run.heat() > 0 && run.heat() < 100);
        run.scrub(230);
        assertFalse(run.oreLoaded());
        assertTrue(run.ingotReady());
        run.scrub(340);
        assertFalse(run.ingotReady());
        assertFalse(run.lit());
        assertEquals(11, run.blocks());
        run.scrub(360);
        assertEquals(12, run.blocks());
        assertEquals(100, run.charge());
    }

    @Test
    void missingInputsStopAtTheOperationAndResume() {
        for (var scene : GuideScene.ALL) {
            var run = new GuideRun(scene.id());
            if (run.input() == null) continue;
            run.changeInput();
            for (int i = 0; i < 400; i++) run.tick();
            assertTrue(run.blocked());
            assertEquals(run.input().requiredAt, run.time());
            run.scrub(360);
            assertEquals(run.input().requiredAt, run.time());
            run.toggle();
            for (int i = 0; i < 400; i++) run.tick();
            assertEquals(GuideRun.END, run.time());
            assertFalse(run.blocked());
        }
    }

    @Test
    void requestRefillsAfterPickupAndChecksForSpace() {
        var run = new GuideRun("request");
        run.scrub(239);
        assertEquals(16, run.torches());
        run.changeInput();
        run.scrub(320);
        assertTrue(run.blocked());
        assertEquals(12, run.torches());
        run.changeInput();
        for (int i = 0; i < 100; i++) run.tick();
        assertEquals(16, run.torches());
    }

    @Test
    void orbitSeparatesClicksFromDragsAndResetsZoom() {
        var cam = new GuideOrbit();
        cam.drag(174, 108, true);
        assertEquals(1, cam.release(174, 108));
        cam.drag(174, 108, true);
        cam.drag(304, 208, false);
        assertEquals(-1, cam.release(304, 208));
        assertEquals(82, cam.pitch);
        assertFalse(cam.scroll(400, 80, 10));
        assertTrue(cam.scroll(174, 108, 99));
        assertEquals(2.4F, cam.zoom);
        cam.reset();
        assertEquals(1F, cam.zoom);
        assertEquals(0, cam.pick(110, 98));
        assertEquals(2, cam.pick(242, 117));
    }

    @Test
    void setupSearchFindsWordsInAnyOrder() {
        assertTrue(GuideIndex.matches("Build a hollow copper dome", "DOME  copper"));
        assertFalse(GuideIndex.matches("Build a hollow copper dome", "dome beam"));
        assertEquals("survey", GuideIndex.related("survey_module"));
        assertEquals("silk", GuideIndex.related("silk_touch_module"));
        assertEquals("beam", GuideIndex.related("beam_link"));
    }

    @Test
    void domeIsHollowAndBuildsFromTheFloorUp() {
        int previous = -1;
        for (var cell : GuideRun.DOME) {
            assertTrue(cell.y() >= previous);
            assertTrue(cell.x() * cell.x() + cell.y() * cell.y() + cell.z() * cell.z() >= 7);
            previous = cell.y();
        }
        var run = new GuideRun("dome");
        run.scrub(240);
        assertEquals(0, run.domeBlocks());
        run.scrub(360);
        assertEquals(GuideRun.DOME.size(), run.domeBlocks());
        assertEquals(57, run.domeBlocks());
        assertNull(run.input());
        run.scrub(240);
        assertEquals(0, run.domeBlocks());
    }

    @Test
    void oreOrderOnlyReplacesWhatWasUsed() {
        var run = new GuideRun("order");
        assertEquals(6, run.iron());
        run.scrub(240);
        assertEquals(2, run.iron());
        run.scrub(300);
        assertEquals(4, run.iron());
        run.scrub(360);
        assertEquals(6, run.iron());
    }

    @Test
    void speedsCycleAndGuideLayoutKeepsTheSameMouseCoordinates() {
        var page = new GuidePage(GuideScene.get("survey"));
        page.key(org.lwjgl.glfw.GLFW.GLFW_KEY_S, 0);
        // Both module prompts hold their frames twice as long to allow time to read.
        for (int i = 0; i < 119; i++) page.tick();
        assertEquals(0, page.step());
        page.tick();
        assertEquals(1, page.step());
        page.key(org.lwjgl.glfw.GLFW.GLFW_KEY_S, 0);
        // The second chapter has a 49-tick menu prompt at double dwell, then 71 world ticks.
        for (int i = 0; i < 336; i++) page.tick();
        assertEquals(1, page.step());
        page.tick();
        page.tick();
        assertEquals(2, page.step());
        var layout = MenuLayout.guide(900, 360);
        assertTrue(layout.scale() > 1);
        assertEquals(174, layout.toCanvasX(layout.toScreenX(174)), 0.001);
        assertEquals(100, layout.toCanvasY(layout.toScreenY(100)), 0.001);
    }
}
