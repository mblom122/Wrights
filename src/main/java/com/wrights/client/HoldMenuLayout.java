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
    /** The opened button of a row is this much wider than the others, and its text bigger to match. */
    static final float OPENED = 1.35F;
    /** The list of tools used last: under the lowest buttons, right of the controller. */
    static final Box RECENT = new Box(304, 213, 168, 56);

    /** A platform: its centre, its radius and the size of the hologram on it. */
    record Spot(float x, float y, float r, float iconScale) {
    }

    record Box(float x, float y, float w, float h) {
    }

    /** Whether so many platforms stand in two rows. The tools stand in one, also when there are seven. */
    static boolean twoRows(int platforms, int above) {
        return platforms > (above == 0 ? 7 : 6);
    }

    /** Top of the name line under a platform. */
    float nameY(Spot spot) {
        return spot.y() + spot.r() * SQUASH + 7;
    }

    static HoldMenuLayout of(int guiW, int guiH, int platforms, int[] parentCounts) {
        int[] none = new int[parentCounts.length];
        java.util.Arrays.fill(none, -1);
        return of(guiW, guiH, platforms, parentCounts, none);
    }

    /** @param opened which button of each row is the opened one, or -1. It is drawn bigger than the others. */
    static HoldMenuLayout of(int guiW, int guiH, int platforms, int[] parentCounts, int[] opened) {
        float scale = Math.min(1F, Math.min(guiW / (float) WIDTH, guiH / (float) HEIGHT));
        List<Spot> spots = new ArrayList<>();
        float step;
        if (twoRows(platforms, parentCounts.length)) {
            int columns = Math.max(5, (platforms + 1) / 2);
            step = 440F / columns;
            for (int i = 0; i < platforms; i++) {
                float x = 20 + step / 2 + i % columns * step;
                spots.add(new Spot(x, (i < columns ? 54 : parentCounts.length > 1 ? 111 : 116) + arc(x, 12), Math.min(28, step * 0.32F), 0.6F));
            }
        } else {
            boolean wide = platforms <= 4;
            boolean tight = platforms > 6;
            step = wide ? 106 : tight ? 63 : 75;
            // With two button rows below, the platforms move up a little so their names clear the buttons.
            float top = parentCounts.length == 0 ? 112 : parentCounts.length > 1 ? 92 : wide ? 98 : 102;
            float bend = parentCounts.length == 0 ? 40 : parentCounts.length > 1 ? 26 : 32;
            for (int i = 0; i < platforms; i++) {
                float x = WIDTH / 2F + (i - (platforms - 1) / 2F) * step;
                spots.add(new Spot(x, top + arc(x, bend), wide ? 46 : tight ? 29 : 33, wide ? 1.25F : tight ? 0.82F : 0.95F));
            }
        }
        List<List<Box>> parents = new ArrayList<>();
        for (int level = 0; level < parentCounts.length; level++) {
            boolean tools = level == 0;
            if (parentCounts.length == 1) {
                parents.add(buttons(parentCounts[level], opened[level], 159, 26));
            } else {
                parents.add(buttons(parentCounts[level], opened[level], tools ? 181 : 151, 8));
            }
        }
        return new HoldMenuLayout(scale, (guiW - WIDTH * scale) / 2F, guiH - HEIGHT * scale, step - 4,
                List.copyOf(spots), List.copyOf(parents),
                new Box(185, parentCounts.length == 0 ? 186 : parentCounts.length > 1 ? 204 : 200, 110, 85));
    }

    private static List<Box> buttons(int count, int opened, float top, float bend) {
        List<Box> row = new ArrayList<>();
        boolean one = opened >= 0 && opened < count;
        // The opened one takes the width of a button and a bit; the others share what is left.
        float parts = one ? count - 1 + OPENED : count;
        float width = count == 0 ? 0 : Math.min(74F, (456F - 4 * (count - 1)) / parts);
        float x = (WIDTH - width * parts - 4 * (count - 1)) / 2F;
        for (int i = 0; i < count; i++) {
            boolean big = i == opened;
            float w = big ? width * OPENED : width;
            float y = top + arc(x + w / 2F, bend);
            row.add(big ? new Box(x, y - 4, w, 24) : new Box(x, y, w, 18));
            x += w + 4;
        }
        return List.copyOf(row);
    }

    /** How far something at {@code x} hangs below the middle of its row. */
    private static float arc(float x, float amount) {
        float off = (x - WIDTH / 2F) / 187F;
        return off * off * amount;
    }
}
