package com.wrights.client;

/**
 * Which part of a map shows in a window, and how big. Close up there are a few fixed sizes, so what is
 * shown never depends on where the map is dragged. The map always lies on whole pixels.
 */
final class MapView {
    /** The sizes a slice can be seen in. */
    static final double[] STEPS = {1.0, 1.25, 1.5};
    /** Around the whole map in the window. */
    private static final double RIM = 4;
    /** How fast a flight closes in, per second. */
    private static final double SPEED = 7;

    private double left;
    private double top;
    private double width;
    private double height;
    private double pixel = 1;
    private ResearchMapLayout.Bounds bounds = new ResearchMapLayout.Bounds(0, 0, 0, 0);
    /** The point of the map in the middle of the window. */
    private double x;
    private double y;
    private double zoom = 1;

    private boolean flying;
    private double toX;
    private double toY;
    private double toZoom;

    /** Where the window is on the screen. The middle of the map part shown stays in the middle. */
    void place(double left, double top, double width, double height) {
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
    }

    /** The size of one real pixel, in the units of the screen. */
    void pixel(double pixel) {
        this.pixel = pixel;
    }

    /** The part of the map the middle of the window stays in. */
    void keepIn(ResearchMapLayout.Bounds bounds) {
        this.bounds = bounds;
    }

    /** The size where all of that shows. */
    double fit(ResearchMapLayout.Bounds all) {
        return Math.min((width - 2 * RIM) / (all.right() - all.left()), (height - 2 * RIM) / (all.bottom() - all.top()));
    }

    double zoom() {
        return zoom;
    }

    /** The next fixed size in that direction, or the last one there is. */
    static double step(double zoom, boolean closer) {
        double next = zoom;
        for (double step : STEPS) {
            if (closer && step > zoom + 1e-6) {
                return step;
            }
            if (!closer && step < zoom - 1e-6) {
                next = step;
            }
        }
        return next;
    }

    boolean flying() {
        return flying;
    }

    private double onPixel(double at) {
        return Math.rint(at / pixel) * pixel;
    }

    /** The lab is put on a whole pixel and everything else is counted from it, so it all moves as one. */
    double toScreenX(double mapX) {
        return onPixel(left + width / 2 - x * zoom) + mapX * zoom;
    }

    double toScreenY(double mapY) {
        return onPixel(top + height / 2 - y * zoom) + mapY * zoom;
    }

    double toMapX(double screenX) {
        return (screenX - toScreenX(0)) / zoom;
    }

    double toMapY(double screenY) {
        return (screenY - toScreenY(0)) / zoom;
    }

    /** Drags the map this far across the screen. */
    void pan(double screenX, double screenY) {
        flying = false;
        x -= screenX / zoom;
        y -= screenY / zoom;
        keepOnMap();
    }

    /** Another size. The point under the mouse stays there. */
    void zoom(double zoom, double mouseX, double mouseY) {
        flying = false;
        double holdX = toMapX(mouseX);
        double holdY = toMapY(mouseY);
        this.zoom = zoom;
        x += holdX - toMapX(mouseX);
        y += holdY - toMapY(mouseY);
        keepOnMap();
    }

    void flyTo(double mapX, double mapY, double zoom) {
        toX = Math.clamp(mapX, bounds.left(), bounds.right());
        toY = Math.clamp(mapY, bounds.top(), bounds.bottom());
        toZoom = zoom;
        flying = true;
    }

    /** Goes there at once. */
    void jumpTo(double mapX, double mapY, double zoom) {
        flyTo(mapX, mapY, zoom);
        land();
    }

    void tick(double seconds) {
        if (!flying) {
            return;
        }
        double left = Math.exp(-SPEED * seconds);
        x = toX + (x - toX) * left;
        y = toY + (y - toY) * left;
        zoom = toZoom + (zoom - toZoom) * left;
        if (Math.hypot(x - toX, y - toY) < 0.5 && Math.abs(zoom - toZoom) < 0.002) {
            land();
        }
    }

    private void land() {
        x = toX;
        y = toY;
        zoom = toZoom;
        flying = false;
    }

    private void keepOnMap() {
        x = Math.clamp(x, bounds.left(), bounds.right());
        y = Math.clamp(y, bounds.top(), bounds.bottom());
    }
}
