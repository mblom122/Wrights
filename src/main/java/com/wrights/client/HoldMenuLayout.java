package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

/**
 * Where everything in the Shift menu goes, on a 480 x 270 canvas that is centred on the screen,
 * set against its bottom edge and made smaller when the screen is.
 *
 * @param scale     canvas units to GUI pixels
 * @param originX   left edge of the canvas in GUI pixels
 * @param originY   top edge of the canvas in GUI pixels
 * @param nameWidth room for the name under each platform
 * @param parents   one row of buttons per level above this one, the tools first
 */
record HoldMenuLayout(float scale, float originX, float originY, float nameWidth,
        List<Spot> platforms, List<List<Box>> parents, Box controller) {
    static final int WIDTH = 480;
    static final int HEIGHT = 270;
    /** Platforms are seen at an angle: their height is this much of their width. */
    static final float SQUASH = 0.42F;

    /** A platform: its centre, its radius and the size of the hologram on it. */
    record Spot(float x, float y, float r, float iconScale) {
    }

    record Box(float x, float y, float w, float h) {
    }

    /** Top of the name line under a platform. */
    float nameY(Spot spot) {
        return spot.y() + spot.r() * SQUASH + 7;
    }

    static HoldMenuLayout of(int guiW, int guiH, int platforms, int[] parentCounts) {
        float scale = Math.min(1F, Math.min(guiW / (float) WIDTH, guiH / (float) HEIGHT));
        List<Spot> spots = new ArrayList<>();
        float step;
        if (platforms > 6) {
            int columns = Math.max(5, (platforms + 1) / 2);
            step = 440F / columns;
            for (int i = 0; i < platforms; i++) {
                float x = 20 + step / 2 + i % columns * step;
                spots.add(new Spot(x, (i < columns ? 54 : 116) + arc(x, 12), Math.min(28, step * 0.32F), 0.6F));
            }
        } else {
            boolean wide = platforms <= 4;
            step = wide ? 106 : 75;
            // With two button rows below, the platforms move up a little so their names clear the buttons.
            float top = parentCounts.length == 0 ? 112 : parentCounts.length > 1 ? 94 : wide ? 98 : 102;
            float bend = parentCounts.length == 0 ? 40 : 32;
            for (int i = 0; i < platforms; i++) {
                float x = WIDTH / 2F + (i - (platforms - 1) / 2F) * step;
                spots.add(new Spot(x, top + arc(x, bend), wide ? 46 : 33, wide ? 1.25F : 0.95F));
            }
        }
        List<List<Box>> parents = new ArrayList<>();
        for (int level = 0; level < parentCounts.length; level++) {
            boolean tools = level == 0;
            if (parentCounts.length == 1) {
                parents.add(buttons(parentCounts[level], 156, 26));
            } else {
                parents.add(buttons(parentCounts[level], tools ? 175 : 150, tools ? 17 : 14));
            }
        }
        return new HoldMenuLayout(scale, (guiW - WIDTH * scale) / 2F, guiH - HEIGHT * scale, step - 4,
                List.copyOf(spots), List.copyOf(parents),
                new Box(185, parentCounts.length == 0 ? 186 : 200, 110, 85));
    }

    private static List<Box> buttons(int count, float top, float bend) {
        List<Box> row = new ArrayList<>();
        float width = count == 0 ? 0 : Math.min(74F, 440F / count - 4);
        float left = (WIDTH - count * (width + 4) + 4) / 2F;
        for (int i = 0; i < count; i++) {
            float x = left + i * (width + 4);
            row.add(new Box(x, top + arc(x + width / 2F, bend), width, 18));
        }
        return List.copyOf(row);
    }

    /** How far something at {@code x} hangs below the middle of its row. */
    private static float arc(float x, float amount) {
        float off = (x - WIDTH / 2F) / 187F;
        return off * off * amount;
    }
}
