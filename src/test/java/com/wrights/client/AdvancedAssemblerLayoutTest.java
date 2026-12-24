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
            for (int i = 0; i < com.wrights.recipe.AssemblerRecipe.SHOWN; i++) {
                eight.add(at.component(i));
                assertTrue(at.component(i).h() >= 24, on + " leaves no room for two lines of text");
            }
            for (int i = 0; i < 4; i++) {
                build.add(at.tile(i));
            }
            for (int i = 0; i < 8; i++) {
                eight.add(at.tile(i, 8));
            }
            eight.add(at.view(8));
            assertTrue(at.view(8).h() >= 40, on + " leaves no room for the component");
            apart(on, p, eight);
            build.add(at.view());
            assertTrue(at.view().h() >= 40, on + " leaves no room for the wright");
            assertTrue(at.below().bottom() <= at.view().bottom() + 3, on);
            for (int slot = 0; slot < 20; slot++) {
                parts.add(new Area(at.middle() + AdvancedAssemblerMenu.stockX(slot) - 1, p.y() + AdvancedAssemblerMenu.stockY(slot) - 1, 18, 18));
            }
            parts.add(new Area(at.middle() + AdvancedAssemblerMenu.SUPPLY_X - 1, p.y() + AdvancedAssemblerMenu.SUPPLY_Y - 1, 162, 36));
            parts.add(new Area(at.middle() + AdvancedAssemblerMenu.WRIGHT_X - 1, p.y() + AdvancedAssemblerMenu.WRIGHT_Y - 1, 18, 18));
            parts.add(new Area(at.middle() + AdvancedAssemblerMenu.OUT_X - 1, p.y() + AdvancedAssemblerMenu.WRIGHT_Y - 1, 90, 18));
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
