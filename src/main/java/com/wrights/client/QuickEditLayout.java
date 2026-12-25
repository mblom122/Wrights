package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

/**
 * Where everything in a quick settings screen goes: the hologram on the left, the panel with its rows on the right.
 *
 * @param left    path, hologram and controller, or null when the screen is too narrow for them
 * @param view    the part of the panel the rows show in; taller content scrolls
 * @param rowTops top of each row, counted from the top of the content
 */
record QuickEditLayout(Area left, Area panel, Area view, Area footer, int[] rowTops, int contentHeight) {
    /** Narrower screens drop the hologram. */
    static final int FULL_WIDTH = 400;
    static final int ROW_GAP = 2;
    private static final int MARGIN = 4;
    private static final int LEFT = 168;
    private static final int PANEL = 300;
    private static final int PAD = 10;
    private static final int HEAD = 28;
    private static final int FOOT = 28;
    /** The left side needs this much height to look right. */
    private static final int MIN_HEIGHT = 254;

    record Area(int x, int y, int w, int h) {
        boolean has(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        }
    }

    static QuickEditLayout of(int guiW, int guiH, int[] rowHeights) {
        int[] tops = new int[rowHeights.length];
        int content = 0;
        for (int i = 0; i < rowHeights.length; i++) {
            tops[i] = content;
            content += rowHeights[i] + ROW_GAP;
        }
        content = Math.max(0, content - ROW_GAP);
        int height = Math.min(guiH - MARGIN * 2, Math.max(MIN_HEIGHT, HEAD + content + FOOT));
        int y = (guiH - height) / 2;
        boolean wide = guiW >= FULL_WIDTH;
        int leftW = wide ? LEFT + MARGIN : 0;
        int panelW = Math.min(PANEL, guiW - MARGIN * 2 - leftW);
        int x = (guiW - leftW - panelW) / 2;
        Area panel = new Area(x + leftW, y, panelW, height);
        return new QuickEditLayout(wide ? new Area(x, y, LEFT, height) : null, panel,
                new Area(panel.x() + PAD, y + HEAD, panelW - PAD * 2, height - HEAD - FOOT),
                new Area(panel.x() + PAD, y + height - FOOT + 4, panelW - PAD * 2, 16), tops, content);
    }

    /** How wide a row is on a screen that wide. */
    static int rowWidth(int guiW) {
        return of(guiW, MIN_HEIGHT, new int[0]).view().w();
    }

    int maxScroll() {
        return Math.max(0, contentHeight - view.h());
    }

    /** The smallest change of {@code scroll} that brings a whole row into view. */
    int scrollTo(int row, int height, int scroll) {
        int top = rowTops[row];
        int next = Math.max(top + height - view.h(), Math.min(scroll, top));
        return Math.max(0, Math.min(maxScroll(), next));
    }

    /** Equal parts side by side that together fill the row. */
    static List<Area> split(Area row, int count, int gap) {
        List<Area> parts = new ArrayList<>();
        int whole = row.w() + gap;
        for (int i = 0; i < count; i++) {
            int from = whole * i / count;
            int to = whole * (i + 1) / count;
            parts.add(new Area(row.x() + from, row.y(), to - from - gap, row.h()));
        }
        return parts;
    }

    /** How many bars a gauge has: one for each step, or all there is room for when the range is longer. */
    static int bars(int min, int max, int most) {
        return Math.min(most, min > 0 ? max - min + 1 : max - min);
    }

    /**
     * Lit bars of a gauge. Zero has none and a lowest value above zero has one; from there each step is a bar. In a range
     * longer than the bars small values take bigger steps, since most sizes are far below the limit, and only the
     * highest value lights them all.
     */
    static int barSegments(int value, int min, int max, int most) {
        int bars = bars(min, max, most);
        int first = min > 0 ? 1 : 0;
        if (value >= max) {
            return bars;
        }
        if (value <= min) {
            return first;
        }
        if (max - min + first <= most) {
            return value - min + first;
        }
        double part = Math.log(value - min + 1) / Math.log(max - min + 1);
        return Math.max(1, Math.min(bars - 1, first + (int) Math.round(part * (bars - first))));
    }
}
