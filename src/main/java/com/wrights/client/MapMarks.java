package com.wrights.client;

import com.wrights.client.ResearchMapLayout.Box;

/** Where the name and the marks of a project are, counted from its platform. Only the zoom changes that. */
final class MapMarks {
    /** Of a name, at every zoom. */
    static final float SCALE = 0.85F;
    /** The longest a name gets before it is made smaller. */
    static final double ROOM = 80;
    /** The dark strip goes this far out from the text. */
    static final double SIDE = 3;
    static final double RIM = 1.5;
    static final double HIGH = 8 * SCALE + 2 * RIM;
    /** Between a platform and its name. */
    static final double GAP = 1;
    /** Width and height of a small mark at zoom 1. */
    static final double SIZE = 11;
    /** Of the text that says how many levels are done. */
    static final float LEVEL_SCALE = 0.85F;

    private MapMarks() {
    }

    /** The strip of a name that is {@code width} wide at text scale 1. The text is kept on whole pixels. */
    static Box name(double x, double y, double zoom, double pixel, int width) {
        double w = Math.min(ROOM, width * SCALE) + 2 * SIDE;
        return new Box(x - w / 2, y + Math.rint((ResearchMapLayout.UNDER * zoom + GAP) / pixel) * pixel, w, HIGH);
    }

    /** The platform and the picture on it. */
    static Box picture(double x, double y, double zoom) {
        double r = ResearchMapLayout.R * zoom;
        return new Box(x - r, y - ResearchMapLayout.OVER * zoom, 2 * r, (ResearchMapLayout.OVER + ResearchMapLayout.UNDER) * zoom);
    }

    /** The check mark or the padlock, on the platform's right corner. */
    static Box state(double x, double y, double zoom) {
        return new Box(x + 11 * zoom, y + 1 * zoom, SIZE * zoom, SIZE * zoom);
    }

    /** How many of its levels are done, "3/11", on the platform's left corner. {@code width}: of the text at scale 1. */
    static Box level(double x, double y, double zoom, int width) {
        return new Box(x - 23 * zoom, y + 1 * zoom, (width * LEVEL_SCALE + 5) * zoom, SIZE * zoom);
    }

    /** Its number in the queue, over the platform to the right. */
    static Box queue(double x, double y, double zoom) {
        return new Box(x + 12 * zoom, y - 28 * zoom, SIZE * zoom, SIZE * zoom);
    }
}
