package com.wrights.client;

import com.wrights.client.QuickEditLayout.Area;

/**
 * Where the main menu sits: a 480 x 270 canvas in the middle of the screen, made smaller when the screen is.
 * Every place in the menu is counted on the canvas.
 *
 * @param scale canvas units to GUI pixels
 * @param left  left edge of the canvas in GUI pixels
 * @param top   top edge of the canvas in GUI pixels
 */
record MenuLayout(float scale, float left, float top) {
    static final Area WINDOW = new Area(12, 8, 456, 254);
    /** Free canvas beside the window when it stands at the left edge. */
    private static final int EDGE = 4;
    static final Area TITLE = new Area(24, 16, 122, 14);
    /** A short message, such as why a click did nothing. It lies on the title, where there is nothing to click on any page. */
    static final Area NOTICE = new Area(18, 9, 144, 25);
    static final Area CORNER = new Area(350, 16, 106, 12);
    /** The house that goes to the front page. It is at the same place on every page. */
    static final Area HOME = new Area(24, 228, 22, 22);
    static final Area BACK = new Area(48, 228, 60, 22);
    static final Area FOOT = new Area(116, 228, 188, 22);
    /** The one bright button of a page. */
    static final Area ACTION = new Area(312, 226, 144, 26);

    static MenuLayout guide(int guiW, int guiH) {
        float scale = Math.min(guiW / (float) HoldMenuLayout.WIDTH, guiH / (float) HoldMenuLayout.HEIGHT);
        return new MenuLayout(scale, (guiW - HoldMenuLayout.WIDTH * scale) / 2F, (guiH - HoldMenuLayout.HEIGHT * scale) / 2F);
    }

    static MenuLayout of(int guiW, int guiH) {
        float scale = Math.min(1F, Math.min(guiW / (float) HoldMenuLayout.WIDTH, guiH / (float) HoldMenuLayout.HEIGHT));
        return new MenuLayout(scale, (guiW - HoldMenuLayout.WIDTH * scale) / 2F, (guiH - HoldMenuLayout.HEIGHT * scale) / 2F);
    }

    /** The window at the left edge, and smaller where it must be, so that {@code lane} GUI pixels are free to the right of it. */
    static MenuLayout beside(int guiW, int guiH, int lane) {
        float scale = Math.min(1F, Math.min((guiW - lane) / (float) (WINDOW.w() + 2 * EDGE), guiH / (float) HoldMenuLayout.HEIGHT));
        return new MenuLayout(scale, (EDGE - WINDOW.x()) * scale, (guiH - HoldMenuLayout.HEIGHT * scale) / 2F);
    }

    double toScreenX(double x) {
        return left + x * scale;
    }

    double toScreenY(double y) {
        return top + y * scale;
    }

    double toCanvasX(double x) {
        return (x - left) / scale;
    }

    double toCanvasY(double y) {
        return (y - top) / scale;
    }
}
