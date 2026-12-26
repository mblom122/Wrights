package com.wrights.client;

import java.util.List;
import java.util.UUID;

import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bounds and drop cells for a screen that should keep the JEI ingredient list open.
 * JEI itself is optional; this type does not reference it.
 */
public interface JeiPreview {
    int JEI_LANE = 168;

    int jeiLeft();

    int jeiTop();

    int jeiWidth();

    int jeiHeight();

    int jeiScreenWidth();

    int jeiScreenHeight();

    /** How much smaller the screen is drawn round its middle than the numbers above say. */
    default float jeiFactor() {
        return WrightsGuiScale.factor();
    }

    default List<StructureGrid.Spot> dropSpots() {
        return List.of();
    }

    default UUID blueprintId() {
        return null;
    }

    default void acceptDrop(int x, int y, int z, BlockState state) {
    }

    /** Where a part of the page is in the window. */
    default Rect2i jeiOnWindow(int x, int y, int wide, int high) {
        return shrunk(x, y, wide, high, jeiScreenWidth(), jeiScreenHeight(), jeiFactor());
    }

    /** Where a part is when everything is drawn that much smaller round the middle of the window. */
    static Rect2i shrunk(int x, int y, int wide, int high, int windowW, int windowH, float factor) {
        if (factor >= 0.999F) {
            return new Rect2i(x, y, Math.max(1, wide), Math.max(1, high));
        }
        float midX = windowW * 0.5F;
        float midY = windowH * 0.5F;
        return new Rect2i(Math.round(midX + (x - midX) * factor), Math.round(midY + (y - midY) * factor),
                Math.max(1, Math.round(wide * factor)), Math.max(1, Math.round(high * factor)));
    }
}
