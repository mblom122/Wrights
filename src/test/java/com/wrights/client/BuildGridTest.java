package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.wrights.client.BuildGrid.Cell;
import com.wrights.client.BuildGrid.Place;
import org.junit.jupiter.api.Test;

class BuildGridTest {
    private static final Place PLATING = new Place(BuildGrid.PLATING, BuildGrid.NEXT);
    private static final Place MORE = new Place(BuildGrid.MORE, BuildGrid.NEXT);

    private static BuildGrid grid(Place... places) {
        return BuildGrid.of(places.length, i -> places[i]);
    }

    @Test
    void everyTierHasItsWrightFirstAlsoWithoutRecipes() {
        BuildGrid grid = grid();
        assertEquals(List.of(1, 2, 3, 4, 5), grid.rows());
        assertEquals(5, grid.cells().size());
        for (int tier = 1; tier <= 5; tier++) {
            Cell cell = grid.at(0, tier - 1);
            assertTrue(cell.wright());
            assertEquals(tier, cell.group());
        }
        assertFalse(grid.hasParts(1));
    }

    @Test
    void partsStandInTheColumnOfTheirKind() {
        BuildGrid grid = grid(new Place(3, 4), new Place(2, 1), new Place(3, 2));
        assertEquals(0, grid.at(4, 2).recipe());
        assertEquals(1, grid.at(1, 1).recipe());
        assertEquals(2, grid.at(2, 2).recipe());
        assertNull(grid.at(1, 2));
        assertTrue(grid.hasParts(3) && !grid.hasParts(1));
    }

    @Test
    void platingAndTheRestGoOnAsManyRowsAsTheyNeed() {
        Place[] all = new Place[18];
        for (int i = 0; i < all.length; i++) {
            all[i] = i % 3 == 0 ? PLATING : MORE;
        }
        BuildGrid grid = grid(all);
        // Six platings and twelve others, five in a row. Only the first row of each has its name.
        assertEquals(List.of(1, 2, 3, 4, 5, BuildGrid.PLATING, 0, BuildGrid.MORE, 0, 0), grid.rows());
        Set<Integer> seen = new HashSet<>();
        Set<List<Integer>> places = new HashSet<>();
        for (Cell cell : grid.cells()) {
            assertTrue(places.add(List.of(cell.column(), cell.row())), cell + " lies on another");
            assertTrue(cell.column() < BuildGrid.COLUMNS && cell.row() < grid.rows().size(), cell.toString());
            if (!cell.wright()) {
                assertTrue(seen.add(cell.recipe()));
            }
        }
        assertEquals(18, seen.size());
    }

    /** A data pack can have two ways to the same part. */
    @Test
    void aSecondRecipeForTheSamePartIsNotLost() {
        BuildGrid grid = grid(new Place(2, 1), new Place(2, 1));
        assertEquals(0, grid.at(1, 1).recipe());
        assertEquals(1, grid.at(0, 5).recipe());
        assertEquals(BuildGrid.MORE, grid.rows().get(5));
    }
}
