package com.wrights.client;

import com.wrights.client.ResearchMapLayout.Box;

/** Where the name and the marks of a project are, counted from its platform. Only the zoom changes that. */
final class MapMarks {
    /** Of a name at zoom 1. */
    static final float SCALE = 0.85F;
    /** The longest a name gets before it is made smaller. */
    static final double ROOM = 80;
    /** The dark strip goes this far out from the text. */
    static final double SIDE = 3;
    static final double RIM = 1.5;
    private static final double TOP = 14;
    /** Width and height of a small mark. */
    static final double SIZE = 11;

    private MapMarks() {
    }

    /** The strip of a name that is {@code width} wide at text scale 1. */
    static Box name(double x, double y, double zoom, int width) {
        double text = Math.min(ROOM, width * SCALE) * zoom;
        double w = text + 2 * SIDE * zoom;
        return new Box(x - w / 2, y + TOP * zoom, w, (8 * SCALE + 2 * RIM) * zoom);
    }

    /** The check mark or the padlock, on the platform's right corner. */
    static Box state(double x, double y, double zoom) {
        return new Box(x + 11 * zoom, y + 1 * zoom, SIZE * zoom, SIZE * zoom);
    }

    /** Its number in the queue, over the platform to the right. */
    static Box queue(double x, double y, double zoom) {
        return new Box(x + 12 * zoom, y - 28 * zoom, SIZE * zoom, SIZE * zoom);
    }
}
