package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RecipeShelfTest {
    /** Four parts for each of the tiers 2 to 5, and the rest as items, given in a mixed order. */
    private static RecipeShelf shelf(int count, int width, int beside) {
        return RecipeShelf.of(count, i -> i % 3 == 0 ? 24 : 8 + i * 7 % 16, width, beside);
    }

    @Test
    void everyRecipeHasATileOfItsOwn() {
        for (int count : new int[] {0, 1, 13, 24, 60}) {
            for (int[] size : new int[][] {{98, 27}, {94, 0}, {47, 0}, {20, 0}}) {
                RecipeShelf shelf = shelf(count, size[0], size[1]);
                assertEquals(count, shelf.cells().size());
                Set<Integer> seen = new HashSet<>();
                for (RecipeShelf.Cell cell : shelf.cells()) {
                    assertTrue(seen.add(cell.recipe()));
                    assertTrue(cell.x() >= size[1] && cell.x() + RecipeShelf.TILE <= size[0] && cell.y() + RecipeShelf.TILE <= shelf.height(), cell + " in " + size[0]);
                    assertEquals(cell, shelf.at(cell.x() + 1, cell.y() + 1));
                    for (RecipeShelf.Cell other : shelf.cells()) {
                        assertTrue(cell == other || Math.abs(cell.x() - other.x()) >= RecipeShelf.TILE || Math.abs(cell.y() - other.y()) >= RecipeShelf.TILE, cell + " over " + other);
                    }
                    if (size[1] == 0) {
                        shelf.rows().forEach(row -> assertTrue(cell.y() + RecipeShelf.TILE <= row.y() || cell.y() >= row.y() + 10, cell + " over " + row));
                    }
                }
            }
        }
    }

    @Test
    void rowsGoFromLowToHighTierWithItemsLast() {
        RecipeShelf shelf = shelf(24, 98, 27);
        assertEquals(java.util.List.of(2, 3, 4, 5, 6), shelf.rows().stream().map(RecipeShelf.Row::tier).toList());
        assertNull(shelf.at(0, 0));
    }
}
