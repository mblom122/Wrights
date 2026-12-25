package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.client.AdvancedAssemblerLayout.Area;
import org.junit.jupiter.api.Test;

class AdvancedAssemblerLayoutTest {
    private static final int[][] WINDOWS = {{320, 240}, {360, 240}, {427, 240}, {480, 270}, {640, 360}, {960, 540}, {1920, 1080}};

    @Test
    void theUsualWindowHasTheMeasuresOfTheSketch() {
        AdvancedAssemblerLayout at = AdvancedAssemblerLayout.of(480, 270);
        assertEquals(new Area(18, 12, 444, 246), at.panel());
        assertEquals(new Area(28, 38, 58, 17), at.tab(0));
        assertEquals(new Area(90, 38, 58, 17), at.tab(1));
        assertEquals(new Area(340, 36, 108, 96), at.queue());
        assertEquals(new Area(340, 136, 108, 53), at.done());
        assertEquals(194, at.fewer().y());
        assertEquals(new Area(340, 220, 108, 25), at.build());
        assertEquals(new Area(28 + 45, at.grid().y(), 25, 24), at.cell(0, 0, 0));
        assertEquals(26, at.cell(1, 0, 0).x() - at.cell(0, 0, 0).x());
        assertTrue(at.grid().h() >= 7 * at.stepY() - 1, "All the recipes of today do not fit without rolling");
        assertEquals(9, at.columns());
    }

    @Test
    void nothingOnTheBuildPageOverlaps() {
        for (int[] size : WINDOWS) {
            AdvancedAssemblerLayout at = AdvancedAssemblerLayout.of(size[0], size[1]);
            String on = size[0] + "x" + size[1];
            Area p = at.panel();
            assertTrue(p.x() >= 0 && p.y() >= 0 && p.right() <= size[0] && p.bottom() <= size[1], on + " " + p);
            List<Area> both = List.of(at.tab(0), at.tab(1), at.queue(), at.done(), at.fewer(), at.more(), at.build(), at.heads(), at.grid(), at.name());
            List<Area> wright = new ArrayList<>(both);
            wright.addAll(List.of(at.wright(), at.starts(), at.status(false)));
            for (int i = 0; i < 4; i++) {
                wright.add(at.tile(i));
            }
            apart(on, p, wright);
            assertTrue(at.wright().h() >= 50, on + " leaves no room for the wright: " + at.wright());
            for (int count = 1; count <= 8; count++) {
                List<Area> part = new ArrayList<>(both);
                part.addAll(List.of(at.product(count), at.status(true), at.keep()));
                for (int i = 0; i < count; i++) {
                    part.add(at.ingredient(i, count));
                }
                apart(on, p, part);
                assertTrue(at.product(count).h() >= 40, on + " leaves no room for the picture: " + at.product(count));
            }
            for (Area button : List.of(at.keepFewer(), at.keepMore())) {
                inside(on, at.keep(), button);
            }
            assertTrue(at.keepMore().x() - at.keepFewer().right() >= 14, on + " leaves no room for the number");
            // A narrow tile has its number under the picture and not over it.
            assertTrue(at.cell(0, 0, 0).w() >= 20 || at.cell(0, 0, 0).h() >= at.cell(0, 0, 0).w() + 4, on + " " + at.cell(0, 0, 0));
            assertTrue(at.grid().h() >= 7 * at.stepY() - 1, on + ": all the recipes of today do not fit without rolling");
            for (int column = 0; column < 5; column++) {
                Area cell = at.cell(column, 0, 0);
                assertTrue(cell.w() >= 16 && cell.h() >= 16 && cell.x() >= at.grid().x() + 20 && cell.right() <= at.grid().right(), on + " " + cell);
            }
        }
    }

    @Test
    void everySlotHasAPlaceOfItsOwn() {
        for (int[] size : WINDOWS) {
            AdvancedAssemblerLayout at = AdvancedAssemblerLayout.of(size[0], size[1]);
            String on = size[0] + "x" + size[1];
            List<Area> storage = new ArrayList<>(List.of(at.tab(0), at.tab(1), at.queue(), at.build()));
            for (int slot = 0; slot < AdvancedAssemblerBlockEntity.STOCK; slot++) {
                inside(on, at.parts(), at.stockSlot(slot));
                storage.add(at.stockSlot(slot));
            }
            assertTrue(at.columns() * AdvancedAssemblerLayout.SUPPLY_ROWS >= 25, on + " shows too few materials");
            for (int slot = 0; slot < at.columns() * AdvancedAssemblerLayout.SUPPLY_ROWS; slot++) {
                inside(on, at.materials(), at.supplySlot(slot));
                storage.add(at.supplySlot(slot));
            }
            assertTrue(at.stockSlot(0).x() - at.parts().x() >= 30, on + " leaves too little room for the names of the tiers");
            // Those on the next page stand in the same places.
            assertEquals(at.supplySlot(0), at.supplySlot(at.columns() * AdvancedAssemblerLayout.SUPPLY_ROWS));
            for (int slot = 0; slot < 36; slot++) {
                storage.add(at.playerSlot(slot));
            }
            for (int slot = 1; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
                inside(on, at.done(), at.wrightSlot(slot));
                storage.add(at.wrightSlot(slot));
            }
            if (at.help() != null) {
                storage.add(at.help());
            }
            apart(on, at.panel(), storage);
            apart(on, at.panel(), List.of(at.parts(), at.materials(), at.queue(), at.done(), at.build()));
            inside(on, at.starts(), at.wrightSlot(0));
            inside(on, at.materials(), at.turn(0));
            inside(on, at.materials(), at.turn(1));
        }
        assertNotNull(AdvancedAssemblerLayout.of(480, 270).help());
        assertNotNull(AdvancedAssemblerLayout.of(427, 240).help());
    }

    @Test
    void thePartsStandInTheSameOrderAsTheTilesOnTheOtherPage() {
        AdvancedAssemblerLayout at = AdvancedAssemblerLayout.of(480, 270);
        for (int tier = 1; tier <= 5; tier++) {
            for (int column = 0; column < 4; column++) {
                Area slot = at.stockSlot(AdvancedAssemblerBlockEntity.slot(BuildGrid.PARTS.get(column), tier));
                assertEquals(at.stockSlot(AdvancedAssemblerBlockEntity.slot(BuildGrid.PARTS.getFirst(), 1)).x() + column * 18, slot.x());
                assertEquals(at.stockSlot(AdvancedAssemblerBlockEntity.slot(BuildGrid.PARTS.getFirst(), 1)).y() + (tier - 1) * 18, slot.y());
            }
        }
    }

    private static void inside(String on, Area box, Area a) {
        assertTrue(a.x() > box.x() && a.y() > box.y() && a.right() < box.right() && a.bottom() < box.bottom(), on + ": " + a + " is not in " + box);
    }

    private static void apart(String on, Area panel, List<Area> all) {
        for (int i = 0; i < all.size(); i++) {
            Area a = all.get(i);
            assertTrue(a.w() > 8 && a.h() > 5, on + " " + a);
            inside(on, panel, a);
            for (int j = i + 1; j < all.size(); j++) {
                Area b = all.get(j);
                assertFalse(a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom(), on + ": " + a + " over " + b);
            }
        }
    }
}
