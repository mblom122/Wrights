package com.wrights.client;

/** Which part of a map shows in a window, and how big. The middle of the window never leaves the map. */
final class MapView {
    static final double MIN_ZOOM = 0.35;
    static final double MAX_ZOOM = 1.5;
    /** One step of the mouse wheel. */
    private static final double STEP = 1.18;
    /** How fast a flight closes in, per second. */
    private static final double SPEED = 7;

    private final ResearchMapLayout.Bounds bounds;
    private double left;
    private double top;
    private double width;
    private double height;
    /** The point of the map in the middle of the window. */
    private double x;
    private double y;
    private double zoom = 0.8;

    private boolean flying;
    private double toX;
    private double toY;
    private double toZoom;

    MapView(ResearchMapLayout.Bounds bounds) {
        this.bounds = bounds;
    }

    /** Where the window is on the screen. The middle of the map part shown stays in the middle. */
    void place(double left, double top, double width, double height) {
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
    }

    double zoom() {
        return zoom;
    }

    boolean flying() {
        return flying;
    }

    double toScreenX(double mapX) {
        return left + width / 2 + (mapX - x) * zoom;
    }

    double toScreenY(double mapY) {
        return top + height / 2 + (mapY - y) * zoom;
    }

    double toMapX(double screenX) {
        return x + (screenX - left - width / 2) / zoom;
    }

    double toMapY(double screenY) {
        return y + (screenY - top - height / 2) / zoom;
    }

    /** Drags the map this far across the screen. */
    void pan(double screenX, double screenY) {
        flying = false;
        x -= screenX / zoom;
        y -= screenY / zoom;
        keepOnMap();
    }

    /** Closer for positive steps. The point under the mouse stays there. */
    void zoom(double steps, double mouseX, double mouseY) {
        flying = false;
        double holdX = toMapX(mouseX);
        double holdY = toMapY(mouseY);
        zoom = Math.clamp(zoom * Math.pow(STEP, steps), MIN_ZOOM, MAX_ZOOM);
        x += holdX - toMapX(mouseX);
        y += holdY - toMapY(mouseY);
        keepOnMap();
    }

    void flyTo(double mapX, double mapY, double zoom) {
        toX = mapX;
        toY = mapY;
        toZoom = Math.clamp(zoom, MIN_ZOOM, MAX_ZOOM);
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
        keepOnMap();
    }

    private void keepOnMap() {
        double midX = (bounds.left() + bounds.right()) / 2;
        double midY = (bounds.top() + bounds.bottom()) / 2;
        double out = Math.hypot((x - midX) / (bounds.right() - midX), (y - midY) / (bounds.bottom() - midY));
        if (out > 1) {
            x = midX + (x - midX) / out;
            y = midY + (y - midY) / out;
        }
    }
}
