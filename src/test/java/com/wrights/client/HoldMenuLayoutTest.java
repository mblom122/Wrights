package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;

import com.wrights.client.HoldMenuLayout.Box;
import com.wrights.client.HoldMenuLayout.Spot;

class HoldMenuLayoutTest {
    /** Every number of platforms under every number of buttons, on all three levels. */
    private static void everyLayout(BiConsumer<String, HoldMenuLayout> check) {
        for (int platforms = 1; platforms <= 10; platforms++) {
            check.accept(platforms + " tools", HoldMenuLayout.of(480, 270, platforms, new int[0]));
            for (int tools = 1; tools <= 7; tools++) {
                check.accept(platforms + " in " + tools, HoldMenuLayout.of(480, 270, platforms, new int[] {tools}));
                for (int second = 1; second <= 6; second++) {
                    check.accept(platforms + " in " + second + " in " + tools,
                            HoldMenuLayout.of(480, 270, platforms, new int[] {tools, second}));
                    for (int open = 0; open < tools; open++) {
                        check.accept(platforms + " in " + second + " in " + tools + " with " + open + " open",
                                HoldMenuLayout.of(480, 270, platforms, new int[] {tools, second}, new int[] {open, open % second}));
                    }
                }
            }
        }
    }

    private static Box plate(Spot spot) {
        float half = spot.r() * HoldMenuLayout.SQUASH;
        return new Box(spot.x() - spot.r(), spot.y() - half, spot.r() * 2, half * 2);
    }

    private static List<Box> names(HoldMenuLayout layout) {
        List<Box> names = new ArrayList<>();
        for (Spot spot : layout.platforms()) {
            names.add(new Box(spot.x() - layout.nameWidth() / 2, layout.nameY(spot), layout.nameWidth(), 8));
        }
        return names;
    }

    private static boolean overlap(Box a, Box b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    private static void inside(String name, Box box) {
        assertTrue(box.x() >= 0 && box.y() >= 0 && box.x() + box.w() <= 480 && box.y() + box.h() <= 270, name + " " + box);
    }

    private static void apart(String name, List<Box> boxes) {
        for (int i = 0; i < boxes.size(); i++) {
            for (int j = i + 1; j < boxes.size(); j++) {
                assertFalse(overlap(boxes.get(i), boxes.get(j)), name + " " + boxes.get(i) + " " + boxes.get(j));
            }
        }
    }

    @Test
    void everythingStaysOnTheCanvas() {
        everyLayout((name, layout) -> {
            layout.platforms().forEach(spot -> inside(name, plate(spot)));
            names(layout).forEach(box -> inside(name, box));
            layout.parents().forEach(row -> row.forEach(box -> inside(name, box)));
        });
    }

    @Test
    void namesAndButtonsNeverCoverEachOther() {
        everyLayout((name, layout) -> {
            List<Box> boxes = names(layout);
            layout.parents().forEach(boxes::addAll);
            apart(name, boxes);
        });
    }

    @Test
    void platformsNeverCoverEachOtherOrAName() {
        everyLayout((name, layout) -> {
            List<Box> boxes = names(layout);
            layout.platforms().forEach(spot -> boxes.add(plate(spot)));
            apart(name, boxes);
        });
    }

    @Test
    void oneRowPerParentLevelWithOneButtonPerEntry() {
        HoldMenuLayout layout = HoldMenuLayout.of(480, 270, 10, new int[] {6, 4});
        assertEquals(10, layout.platforms().size());
        assertEquals(List.of(6, 4), layout.parents().stream().map(List::size).toList());
        // The tools sit below the level that was opened from them.
        assertTrue(layout.parents().get(0).get(2).y() > layout.parents().get(1).get(1).y());
    }

    @Test
    void theOpenedButtonIsBiggerThanTheOthersInItsRow() {
        for (int open = 0; open < 6; open++) {
            for (List<Box> row : HoldMenuLayout.of(480, 270, 4, new int[] {6, 6}, new int[] {open, open}).parents()) {
                Box big = row.get(open);
                for (Box box : row) {
                    assertTrue(box == big || big.w() > box.w() * 1.3F && big.h() > box.h() * 1.3F && box.w() >= 62, open + " " + box + " " + big);
                }
            }
        }
    }

    /** The list of tools used last stands clear of the buttons, the platforms and the controller. */
    @Test
    void theToolsUsedLastHaveACornerOfTheirOwn() {
        inside("used last", HoldMenuLayout.RECENT);
        for (int second = 1; second <= 6; second++) {
            for (int open = 0; open < 6; open++) {
                for (int[] rows : new int[][] {{}, {6}, {6, second}, {7}, {7, second}}) {
                    int[] opened = rows.length == 0 ? rows : rows.length == 1 ? new int[] {open} : new int[] {open, open % second};
                    for (int platforms = 1; platforms <= 10; platforms++) {
                        HoldMenuLayout layout = HoldMenuLayout.of(480, 270, platforms, rows, opened);
                        List<Box> boxes = names(layout);
                        layout.platforms().forEach(spot -> boxes.add(plate(spot)));
                        layout.parents().forEach(boxes::addAll);
                        boxes.add(layout.controller());
                        for (Box box : boxes) {
                            assertFalse(overlap(HoldMenuLayout.RECENT, box), rows.length + " rows, " + open + " open: " + box);
                        }
                    }
                }
            }
        }
    }

    /** The tools of the Shift menu are seven. They stand in one row, and only levels inside them take two. */
    @Test
    void sevenToolsStandInOneRow() {
        assertFalse(HoldMenuLayout.twoRows(7, 0));
        assertTrue(HoldMenuLayout.twoRows(7, 1));
        assertTrue(HoldMenuLayout.twoRows(8, 0));
        List<Spot> spots = HoldMenuLayout.of(480, 270, 7, new int[0]).platforms();
        for (int i = 1; i < 7; i++) {
            assertTrue(spots.get(i).x() > spots.get(i - 1).x());
        }
        assertEquals(240F, spots.get(3).x(), 0.01F);
    }

    @Test
    void aSinglePlatformIsCentred() {
        assertEquals(240F, HoldMenuLayout.of(480, 270, 1, new int[0]).platforms().get(0).x(), 0.01F);
        assertEquals(240F, HoldMenuLayout.of(480, 270, 1, new int[] {3}).platforms().get(0).x(), 0.01F);
    }

    @Test
    void scaleFollowsTheSmallerSideAndNeverGrows() {
        assertEquals(0.666F, HoldMenuLayout.of(320, 240, 6, new int[0]).scale(), 0.001F);
        assertEquals(1F, HoldMenuLayout.of(480, 270, 6, new int[0]).scale());
        assertEquals(1F, HoldMenuLayout.of(960, 540, 6, new int[0]).scale());
    }

    @Test
    void theCanvasIsCentredAgainstTheBottom() {
        HoldMenuLayout big = HoldMenuLayout.of(960, 540, 6, new int[0]);
        assertEquals(240F, big.originX(), 0.01F);
        assertEquals(270F, big.originY(), 0.01F);
        HoldMenuLayout small = HoldMenuLayout.of(320, 240, 6, new int[0]);
        assertEquals(0F, small.originX(), 0.01F);
        assertEquals(60F, small.originY(), 0.01F);
    }

    @Test
    void nothingToShowGivesEmptyLists() {
        HoldMenuLayout layout = HoldMenuLayout.of(480, 270, 0, new int[] {0});
        assertEquals(List.of(), layout.platforms());
        assertEquals(List.of(List.of()), layout.parents());
        assertEquals(List.of(), HoldMenuLayout.of(480, 270, 0, new int[0]).parents());
    }

    @Test
    void threeToolsStandLargeAndApart() {
        HoldMenuLayout layout = HoldMenuLayout.of(480, 270, 3, new int[0]);
        assertEquals(46F, layout.platforms().get(0).r());
        assertEquals(106F, layout.platforms().get(1).x() - layout.platforms().get(0).x(), 0.01F);
    }

    @Test
    void theLevelsOfTheTreeFitEveryWindow() {
        int[][] windows = {{480, 270}, {320, 240}, {960, 540}};
        int[][] levels = {{3}, {5, 3}, {3, 3}, {6, 3}, {4, 3, 5}, {10, 3, 5}, {5, 3, 5}, {2, 3, 5}};
        for (int[] window : windows) {
            for (int[] level : levels) {
                HoldMenuLayout layout = HoldMenuLayout.of(window[0], window[1], level[0],
                        java.util.Arrays.copyOfRange(level, 1, level.length));
                List<Box> boxes = names(layout);
                layout.platforms().forEach(spot -> boxes.add(plate(spot)));
                layout.parents().forEach(boxes::addAll);
                String name = java.util.Arrays.toString(level) + " in " + java.util.Arrays.toString(window);
                apart(name, boxes);
                for (Box box : boxes) {
                    assertTrue(layout.originX() + box.x() * layout.scale() >= 0
                            && layout.originX() + (box.x() + box.w()) * layout.scale() <= window[0]
                            && layout.originY() + box.y() * layout.scale() >= 0
                            && layout.originY() + (box.y() + box.h()) * layout.scale() <= window[1], name + " " + box);
                }
            }
        }
    }
}
