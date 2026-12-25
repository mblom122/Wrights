package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

class ResearchLabLayoutTest {
    private static final int[][] SIZES = {{480, 270}, {320, 240}, {960, 540}, {427, 240}, {640, 360}, {384, 216}};

    private static boolean inside(Area in, Area out) {
        return in.x() >= out.x() && in.y() >= out.y() && in.x() + in.w() <= out.x() + out.w() && in.y() + in.h() <= out.y() + out.h();
    }

    private static boolean overlap(Area a, Area b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    private static void apart(String where, List<Area> areas, Area window) {
        for (int i = 0; i < areas.size(); i++) {
            assertTrue(areas.get(i).w() > 0 && areas.get(i).h() > 0, where + areas.get(i));
            assertTrue(inside(areas.get(i), window), where + areas.get(i) + " leaves " + window);
            for (int j = 0; j < i; j++) {
                assertFalse(overlap(areas.get(i), areas.get(j)), where + areas.get(i) + " and " + areas.get(j));
            }
        }
    }

    private static final List<Branch> FOUR = List.of(Branch.CONTROLLER, Branch.WRIGHTS, Branch.DIGGING, Branch.PORTS);

    /** The map with the projects of these categories only. */
    private static ResearchMapLayout with(List<Branch> slices) {
        return ResearchMapLayout.build(java.util.Arrays.stream(ResearchNode.values()).filter(node -> slices.contains(node.branch())).toList());
    }

    @Test
    void theDrawingIsFollowedAtTheNormalSize() {
        var layout = ResearchLabLayout.of(480, 270, with(FOUR));
        assertEquals(new Area(8, 6, 464, 256), layout.window());
        assertEquals(new Area(12, 37, 456, 192), layout.map());
        assertEquals(new Area(86, 13, 73, 20), layout.branches().get(0));
        assertEquals(86 + 3 * 77, layout.branches().get(3).x());
        assertEquals(new Area(420, 204, 18, 18), layout.zoomOut());
        assertEquals(new Area(442, 204, 18, 18), layout.zoomIn());
        assertEquals(140, layout.queue().get(0).x());
        assertEquals(140 + 3 * 26, layout.more().x());
        assertEquals(26, layout.queue().get(1).x() - layout.queue().get(0).x());
        assertEquals(252, layout.goals().x());
        assertEquals(164, layout.card().w());
        assertEquals(154, layout.card().h());
    }

    @Test
    void nothingOverlapsOrLeavesTheScreen() {
        check(ResearchNode.slices());
    }

    @Test
    void thereIsRoomForMoreCategories() {
        List<Branch> five = new ArrayList<>(FOUR);
        five.add(Branch.POWER);
        check(five);
        check(List.of(Branch.values()));
        assertEquals(BranchTab.Look.BESIDE, BranchTab.look(ResearchLabLayout.of(480, 270, with(five)).branches().get(0)));
        for (Area tab : ResearchLabLayout.of(480, 270, with(List.of(Branch.values()))).branches()) {
            assertEquals(BranchTab.Look.UNDER, BranchTab.look(tab), "All six keep their names, under the pictures");
        }
        assertEquals(BranchTab.Look.UNDER, BranchTab.look(ResearchPage.tab(0, 6)));
        assertEquals(BranchTab.Look.PICTURE, BranchTab.look(ResearchLabLayout.of(320, 240, with(List.of(Branch.values()))).branches().get(0)));
        assertEquals(new Area(12, 37, 456, 192), ResearchLabLayout.of(480, 270, with(List.of(Branch.values()))).map(), "The map does not pay for it");
        for (List<Branch> slices : List.of(ResearchNode.slices(), five, List.of(Branch.values()))) {
            var places = with(slices);
            List<Area> plates = slices.stream().map(branch -> ResearchPage.plate(branch, places)).toList();
            apart("B menu", plates, ResearchPage.MAP);
            List<Area> tabs = new ArrayList<>();
            for (int i = 0; i < slices.size(); i++) {
                tabs.add(ResearchPage.tab(i, slices.size()));
            }
            apart("B menu", tabs, new Area(166, 8, 292, 25));
        }
    }

    private static void check(List<Branch> slices) {
        var places = with(slices);
        for (int[] size : SIZES) {
            var layout = ResearchLabLayout.of(size[0], size[1], places);
            String where = size[0] + "x" + size[1] + ": ";
            assertTrue(inside(layout.window(), new Area(0, 0, size[0], size[1])), where);
            List<Area> all = new ArrayList<>(layout.branches());
            all.addAll(layout.queue());
            all.addAll(List.of(layout.more(), layout.title(), layout.samples(), layout.map(), layout.running(), layout.seeGoals()));
            if (layout.goals() != null) {
                all.add(layout.goals());
            }
            apart(where, all, layout.window());
            // With the power gauge the title moves up, and both keep clear of everything else.
            all.remove(layout.title());
            all.addAll(List.of(layout.titleOverPower(), layout.power()));
            apart(where, all, layout.window());
            apart(where, List.of(layout.zoomIn(), layout.zoomOut(), layout.card()), layout.map());
            apart(where, List.of(layout.samplePanel()), layout.map());
            apart(where, layout.plates(), layout.map());
            apart(where, List.of(layout.zoomIn(), layout.zoomOut(), layout.back(), layout.open()), layout.map());
            // An opened slice keeps the row of buttons free of projects, so its name stands there and covers none.
            assertTrue(layout.open().y() >= layout.map().y() + layout.map().h() - ResearchMap.BUTTON_ROW, where + layout.open());
            // What tells the player to drag has room beside it.
            Area hint = ResearchMap.hint(layout.map(), 106);
            apart(where, List.of(hint, layout.zoomIn(), layout.zoomOut(), layout.back(), layout.open()), layout.map());
            var list = layout.queueList();
            apart(where, List.of(list.panel()), layout.map());
            assertTrue(list.rows() >= 4, where + list.rows());
            for (int i = 0; i < list.rows(); i++) {
                List<Area> row = new ArrayList<>(list.buttons(i));
                assertTrue(inside(list.row(i), list.panel()), where);
                apart(where, row, list.row(i));
                assertTrue(i == 0 || !overlap(list.row(i), list.row(i - 1)));
            }
            for (int i = 0; i < layout.queue().size(); i++) {
                apart(where, layout.queueButtons(i), layout.window());
                Area last = layout.queueButtons(i).get(2);
                assertEquals(layout.queue().get(i).y(), last.y() + last.h(), "The mouse must reach the buttons from the picture");
            }
            var age = layout.agePage();
            List<Area> page = new ArrayList<>(age.platforms());
            page.addAll(List.of(age.back(), age.title(), age.where(), age.goals(), age.price()));
            apart(where, page, layout.window());
            apart(where, List.of(age.button()), age.price());
            assertEquals(5, age.platforms().size());
        }
    }

    @Test
    void theSlotsAreInsideTheSamplePanel() {
        for (int[] size : SIZES) {
            var layout = ResearchLabLayout.of(size[0], size[1]);
            int x = layout.slotsLeft();
            int y = layout.window().y();
            apart(size[0] + "x" + size[1], List.of(
                    // The five sample slots with their light and their names.
                    new Area(x + ResearchLabMenu.SAMPLE_X - 3, y + ResearchLabMenu.SAMPLE_Y - 3, 4 * ResearchLabMenu.SAMPLE_STEP + 22, 32),
                    new Area(x + ResearchLabMenu.INV_X - 1, y + ResearchLabMenu.INV_Y - 1, 162, 54),
                    new Area(x + ResearchLabMenu.INV_X - 1, y + ResearchLabMenu.HOTBAR_Y - 1, 162, 18)), layout.samplePanel());
        }
    }

    @Test
    void aNarrowScreenDropsOnlyTheGoalBar() {
        assertNotNull(ResearchLabLayout.of(480, 270).goals());
        assertEquals(3, ResearchLabLayout.of(320, 240).queue().size());
    }
}
