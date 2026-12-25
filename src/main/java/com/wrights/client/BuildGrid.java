package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.item.WrightPartItem;
import com.wrights.recipe.AssemblerRecipe;

/**
 * The tiles of all that the Advanced Assembler builds: a row for each tier with the wright and then its parts, the platings, and
 * everything else. It follows the recipes, however many there are.
 *
 * @param rows what each row is of: a tier, {@link #PLATING}, {@link #MORE}, or 0 when it goes on with the row above
 */
record BuildGrid(List<Integer> rows, List<Cell> cells) {
    static final int COLUMNS = 5;
    static final int PLATING = WrightTier.APEX + 1;
    static final int MORE = PLATING + 1;
    /** The kinds of parts in their columns, after the wright. The Storage tab has the same order. */
    static final List<PartSlot> PARTS = List.of(PartSlot.ROTOR, PartSlot.CHASSIS, PartSlot.CORE, PartSlot.FABRICATOR);
    /** The next column that is free. */
    static final int NEXT = 0;
    private static final int WRIGHT = -1;

    /** Where a recipe belongs: a part in the column of its kind, others in the {@link #NEXT} one. */
    record Place(int group, int column) {
    }

    /**
     * @param recipe its place in the list of recipes, or less than 0 for the wright of a tier
     * @param group the tier, {@link #PLATING} or {@link #MORE}
     */
    record Cell(int recipe, int group, int column, int row) {
        boolean wright() {
            return recipe < 0;
        }
    }

    static BuildGrid of(List<AssemblerRecipe> recipes) {
        return of(recipes.size(), i -> place(recipes.get(i)));
    }

    private static Place place(AssemblerRecipe recipe) {
        if (recipe.makes().getItem() instanceof WrightPartItem part) {
            return new Place(part.tier(), 1 + PARTS.indexOf(part.slot()));
        }
        return new Place(ModItems.PLATINGS.stream().anyMatch(plating -> recipe.makes().is(plating.get())) ? PLATING : MORE, NEXT);
    }

    static BuildGrid of(int count, IntFunction<Place> place) {
        List<Integer> rows = new ArrayList<>();
        List<Cell> cells = new ArrayList<>();
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            rows.add(tier);
            cells.add(new Cell(WRIGHT, tier, 0, tier - 1));
        }
        List<Integer> plating = new ArrayList<>();
        List<Integer> more = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Place at = place.apply(i);
            if (at.group == PLATING) {
                plating.add(i);
            } else if (at.group == MORE || cells.stream().anyMatch(cell -> cell.group == at.group && cell.column == at.column)) {
                more.add(i);
            } else {
                cells.add(new Cell(i, at.group, at.column, at.group - 1));
            }
        }
        add(rows, cells, PLATING, plating);
        add(rows, cells, MORE, more);
        return new BuildGrid(rows, cells);
    }

    private static void add(List<Integer> rows, List<Cell> cells, int group, List<Integer> recipes) {
        for (int i = 0; i < recipes.size(); i++) {
            if (i % COLUMNS == 0) {
                rows.add(i == 0 ? group : 0);
            }
            cells.add(new Cell(recipes.get(i), group, i % COLUMNS, rows.size() - 1));
        }
    }

    @Nullable
    Cell at(int column, int row) {
        return cells.stream().filter(cell -> cell.column == column && cell.row == row).findFirst().orElse(null);
    }

    /** Whether something builds parts of that tier. */
    boolean hasParts(int tier) {
        return cells.stream().anyMatch(cell -> !cell.wright() && cell.group == tier);
    }

    static Component name(int group) {
        return group <= WrightTier.APEX ? Component.translatable(WrightTier.nameKey(group)) : Component.translatable("screen.wrights.advanced_" + (group == PLATING ? "plating" : "more"));
    }
}
