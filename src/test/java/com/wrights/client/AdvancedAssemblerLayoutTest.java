package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import com.wrights.client.AdvancedAssemblerLayout.Area;
import com.wrights.menu.AdvancedAssemblerMenu;
import org.junit.jupiter.api.Test;

class AdvancedAssemblerLayoutTest {
    @Test
    void nothingOverlapsOrLeavesThePanel() {
        for (int[] size : new int[][] {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {960, 540}, {1920, 1080}}) {
            AdvancedAssemblerLayout at = AdvancedAssemblerLayout.of(size[0], size[1]);
            String on = size[0] + "x" + size[1];
            Area p = at.panel();
            assertTrue(p.x() >= 0 && p.y() >= 0 && p.right() <= size[0] && p.bottom() <= size[1], on + " " + p);
            List<Area> build = new ArrayList<>(List.of(at.tab(0), at.tab(1), at.tab(2), at.status(), at.queue(), at.fewer(), at.more(), at.build()));
            for (int i = 1; i <= 5; i++) {
                build.add(at.tier(i));
            }
            List<Area> parts = new ArrayList<>(build);
            parts.remove(at.status());
            List<Area> eight = new ArrayList<>(build);
            eight.removeAll(java.util.stream.IntStream.rangeClosed(1, 5).mapToObj(at::tier).toList());
            // The whole list, which rolls when there is more in it than there is room for.
            eight.add(at.tiers());
            for (int i = 0; i < 4; i++) {
                build.add(at.tile(i));
            }
            for (int count : new int[] {1, 4, 5, 8}) {
                List<Area> make = new ArrayList<>(eight);
                for (int i = 0; i < count; i++) {
                    make.add(at.ingredient(i, count));
                }
                make.add(at.product(count));
                make.add(at.keep(count));
                // Only the smallest window with the longest recipe has a small picture.
                assertTrue(at.product(count).h() >= (count > 4 && size[1] < 250 ? 24 : 40), on + " leaves no room for the component: " + at.product(count));
                apart(on, p, make);
                assertTrue(at.keepsHint(count) == (count <= 4 && size[1] > 250), on);
                Area keep = at.keep(count);
                for (Area button : List.of(at.keepFewer(count), at.keepMore(count))) {
                    assertTrue(button.x() > keep.x() && button.y() > keep.y() && button.right() < keep.right() && button.bottom() < keep.bottom(), on + " " + button);
                }
                assertTrue(at.keepMore(count).x() - at.keepFewer(count).right() >= 18, on + " leaves no room for the number");
                // The game writes 12 above what it is given, with a frame of 4, and moves six lines up to fit in the window.
                int tip = Math.min(at.keepTip(count) - 12, size[1] - 62 - 3) - 4;
                assertTrue(tip >= at.keepMore(count).bottom(), on + ": the help hides the number and the buttons");
            }
            build.addAll(List.of(at.wrights(), at.wright(), at.starts()));
            assertTrue(at.wright().h() >= 38, on + " leaves no room for the wright: " + at.wright());
            assertTrue(at.below().bottom() <= at.starts().y() && at.below().h() >= 38, on + " leaves no room for what it starts from: " + at.below());
            assertTrue(at.starts().bottom() <= at.tile(0).y(), on);
            // The slots stand in their row, with the names of both kinds before them.
            Area row = at.wrights();
            for (int x : new int[] {AdvancedAssemblerMenu.WRIGHT_X, AdvancedAssemblerMenu.DONE_X, AdvancedAssemblerMenu.DONE_X + 4 * 18}) {
                Area slot = new Area(at.middle() + x - 1, p.y() + AdvancedAssemblerMenu.WRIGHT_Y - 1, 18, 18);
                assertTrue(slot.y() >= row.y() && slot.bottom() <= row.bottom() && slot.right() <= row.right(), on + " " + slot + " in " + row);
            }
            assertTrue(AdvancedAssemblerMenu.WRIGHT_X >= 50 && AdvancedAssemblerMenu.DONE_X - AdvancedAssemblerMenu.WRIGHT_X >= 18 + 25, "No room for the names");
            for (int slot = 0; slot < 20; slot++) {
                parts.add(new Area(at.middle() + AdvancedAssemblerMenu.stockX(slot) - 1, p.y() + AdvancedAssemblerMenu.stockY(slot) - 1, 18, 18));
            }
            parts.add(new Area(at.middle() + AdvancedAssemblerMenu.SUPPLY_X - 1, p.y() + AdvancedAssemblerMenu.SUPPLY_Y - 1, 162, 36));
            parts.add(new Area(at.middle() + AdvancedAssemblerMenu.OUT_X - 1, p.y() + AdvancedAssemblerMenu.OUT_Y - 1, 90, 18));
            parts.add(new Area(at.middle() + AdvancedAssemblerMenu.INV_X - 1, p.y() + AdvancedAssemblerMenu.INV_Y - 1, 162, 54));
            parts.add(new Area(at.middle() + AdvancedAssemblerMenu.INV_X - 1, p.y() + AdvancedAssemblerMenu.HOTBAR_Y - 1, 162, 18));
            apart(on, p, build);
            apart(on, p, parts);
        }
    }

    private static void apart(String on, Area panel, List<Area> all) {
        for (int i = 0; i < all.size(); i++) {
            Area a = all.get(i);
            assertTrue(a.w() > 12 && a.x() > panel.x() && a.y() > panel.y() && a.right() < panel.right() && a.bottom() < panel.bottom(), on + " " + a);
            for (int j = i + 1; j < all.size(); j++) {
                Area b = all.get(j);
                assertFalse(a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom(), on + ": " + a + " over " + b);
            }
        }
    }
}
