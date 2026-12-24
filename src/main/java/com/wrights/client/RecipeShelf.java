package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightPartItem;
import com.wrights.recipe.AssemblerRecipe;

/**
 * Where the tiles of an assembler's recipes are in their list, from its upper left corner: a row of the parts of each tier, and last
 * everything else. It follows the recipes, however many there are.
 *
 * @param rows the names of the rows
 * @param cells one tile for each recipe
 * @param height how tall the whole list is
 */
record RecipeShelf(List<Row> rows, List<Cell> cells, int height) {
    static final int TILE = 16;
    static final int STEP = TILE + 2;
    private static final int NAME_H = 10;
    /** The kit, the rotors, the core and the head. */
    private static final List<PartSlot> ORDER = List.of(PartSlot.CHASSIS, PartSlot.ROTOR, PartSlot.CORE, PartSlot.FABRICATOR);
    private static final int ITEMS = WrightTier.APEX + 1;

    /** @param tier the tier its parts are of, or one above the last for everything else */
    record Row(int tier, int y) {
        Component name() {
            return tier == ITEMS ? Component.translatable("screen.wrights.make_items") : Component.translatable(WrightTier.nameKey(tier));
        }
    }

    /** @param recipe its place in the list of recipes */
    record Cell(int recipe, int x, int y) {
        boolean has(double px, double py) {
            return px >= x && py >= y && px < x + TILE && py < y + TILE;
        }
    }

    /** @param beside the room for a row's name to the left of its tiles, or 0 to put it above them */
    static RecipeShelf of(List<AssemblerRecipe> recipes, int width, int beside) {
        return of(recipes.size(), i -> place(recipes.get(i)), width, beside);
    }

    /** Sorts by row first and then by place in the row; equal ones stay in the order of the recipes. */
    private static int place(AssemblerRecipe recipe) {
        return recipe.makes().getItem() instanceof WrightPartItem part ? part.tier() * ORDER.size() + ORDER.indexOf(part.slot()) : ITEMS * ORDER.size();
    }

    static RecipeShelf of(int count, IntUnaryOperator place, int width, int beside) {
        List<Integer> sorted = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            sorted.add(i);
        }
        sorted.sort(java.util.Comparator.comparingInt(place::applyAsInt));
        int columns = Math.max(1, (width - beside + STEP - TILE) / STEP);
        List<Row> rows = new ArrayList<>();
        List<Cell> cells = new ArrayList<>();
        int y = 0;
        int column = 0;
        for (int recipe : sorted) {
            int tier = place.applyAsInt(recipe) / ORDER.size();
            if (rows.isEmpty() || rows.getLast().tier() != tier) {
                y += column > 0 ? STEP : 0;
                column = 0;
                rows.add(new Row(tier, y));
                y += beside > 0 ? 0 : NAME_H;
            } else if (column == columns) {
                y += STEP;
                column = 0;
            }
            cells.add(new Cell(recipe, beside + column++ * STEP, y));
        }
        return new RecipeShelf(rows, cells, cells.isEmpty() ? 0 : y + TILE);
    }

    @Nullable
    Cell at(double x, double y) {
        return cells.stream().filter(cell -> cell.has(x, y)).findFirst().orElse(null);
    }

    /** The recipe of the first tile, or 0. */
    int first() {
        return cells.isEmpty() ? 0 : cells.getFirst().recipe();
    }
}
