package com.wrights.client;

/**
 * Which part of a map shows in a window, and how big. The size can be anything between the whole map and
 * the closest look, and it eases to where the player turned it. When nothing moves the map lies on whole pixels.
 */
final class MapView {
    /** How much closer one notch of the wheel goes. */
    static final double NOTCH = 1.12;
    /** Around the whole map in the window. */
    private static final double RIM = 4;
    /** How fast a flight and a zoom close in, per second. */
    private static final double SPEED = 7;
    private static final double ZOOM_SPEED = 14;

    private double left;
    private double top;
    private double width;
    private double height;
    private double pixel = 1;
    private ResearchMapLayout.Bounds bounds = new ResearchMapLayout.Bounds(0, 0, 0, 0);
    private double least = 0.01;
    private double most = 100;
    /** The point of the map in the middle of the window. */
    private double x;
    private double y;
    private double zoom = 1;

    private boolean flying;
    private boolean zooming;
    private double toX;
    private double toY;
    private double toZoom = 1;
    /** While zooming: this point of the map stays at this place on the screen. */
    private double holdX;
    private double holdY;
    private double holdAtX;
    private double holdAtY;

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

    double pixel() {
        return pixel;
    }

    /** The whole map, the size where all of it shows and the closest it can be seen. */
    void keepIn(ResearchMapLayout.Bounds bounds, double least, double most) {
        this.bounds = bounds;
        this.least = least;
        this.most = most;
        zoom = Math.clamp(zoom, least, most);
        toZoom = Math.clamp(toZoom, least, most);
        keepOnMap();
    }

    /** The size where all of that shows. */
    double fit(ResearchMapLayout.Bounds all) {
        return Math.min((width - 2 * RIM) / (all.right() - all.left()), (height - 2 * RIM) / (all.bottom() - all.top()));
    }

    double zoom() {
        return zoom;
    }

    /** All of the map shows, or it is on its way there. */
    boolean whole() {
        return toZoom <= least * 1.0001;
    }

    boolean moving() {
        return flying || zooming;
    }

    private double onPixel(double at) {
        return Math.rint(at / pixel) * pixel;
    }

    /** At rest the lab is put on a whole pixel and everything is counted from it, so it all moves as one. */
    double toScreenX(double mapX) {
        double lab = left + width / 2 - x * zoom;
        return (moving() ? lab : onPixel(lab)) + mapX * zoom;
    }

    double toScreenY(double mapY) {
        double lab = top + height / 2 - y * zoom;
        return (moving() ? lab : onPixel(lab)) + mapY * zoom;
    }

    /** The whole pixel for a point of the map. A platform and all that belongs to it are put out from there. */
    double dotX(double mapX) {
        return onPixel(toScreenX(mapX));
    }

    double dotY(double mapY) {
        return onPixel(toScreenY(mapY));
    }

    double toMapX(double screenX) {
        return (screenX - toScreenX(0)) / zoom;
    }

    double toMapY(double screenY) {
        return (screenY - toScreenY(0)) / zoom;
    }

    /** Drags the map this far across the screen. */
    void pan(double screenX, double screenY) {
        stop();
        x -= screenX / zoom;
        y -= screenY / zoom;
        keepOnMap();
    }

    /** Closer, or further away when it is below 0. The point under the mouse stays there. */
    void zoomBy(double notches, double mouseX, double mouseY) {
        double from = zooming ? toZoom : zoom;
        holdX = toMapX(mouseX);
        holdY = toMapY(mouseY);
        holdAtX = mouseX;
        holdAtY = mouseY;
        toZoom = Math.clamp(from * Math.pow(NOTCH, notches), least, most);
        flying = false;
        zooming = true;
    }

    void flyTo(double mapX, double mapY, double zoom) {
        toZoom = Math.clamp(zoom, least, most);
        double in = inside(mapX, mapY, toZoom);
        toX = middleX() + (mapX - middleX()) * in;
        toY = middleY() + (mapY - middleY()) * in;
        zooming = false;
        flying = true;
    }

    /** Goes there at once. */
    void jumpTo(double mapX, double mapY, double zoom) {
        flyTo(mapX, mapY, zoom);
        land();
    }

    void tick(double seconds) {
        if (zooming) {
            zoom = toZoom * Math.pow(zoom / toZoom, Math.exp(-ZOOM_SPEED * seconds));
            if (Math.abs(zoom / toZoom - 1) < 0.0005) {
                zoom = toZoom;
                zooming = false;
            }
            x = holdX - (holdAtX - left - width / 2) / zoom;
            y = holdY - (holdAtY - top - height / 2) / zoom;
            keepOnMap();
        } else if (flying) {
            double rest = Math.exp(-SPEED * seconds);
            x = toX + (x - toX) * rest;
            y = toY + (y - toY) * rest;
            zoom = toZoom + (zoom - toZoom) * rest;
            if (Math.hypot(x - toX, y - toY) < 0.5 && Math.abs(zoom - toZoom) < 0.002) {
                land();
            }
        }
    }

    private void land() {
        x = toX;
        y = toY;
        zoom = toZoom;
        flying = false;
    }

    private void stop() {
        flying = false;
        zooming = false;
        toZoom = zoom;
    }

    private double middleX() {
        return (bounds.left() + bounds.right()) / 2;
    }

    private double middleY() {
        return (bounds.top() + bounds.bottom()) / 2;
    }

    /**
     * How much of the way out from the middle of the map a point can be looked at, 0 to 1. The middle of the
     * window stays on the round map, and the nearer all of it shows, the nearer it stays to the middle.
     */
    private double inside(double mapX, double mapY, double zoom) {
        double out = Math.hypot((mapX - middleX()) / Math.max(1, (bounds.right() - bounds.left()) / 2), (mapY - middleY()) / Math.max(1, (bounds.bottom() - bounds.top()) / 2));
        double room = Math.clamp(2 * (1 - least / zoom), 0, 1);
        return out <= room ? 1 : room / out;
    }

    private void keepOnMap() {
        double in = inside(x, y, zoom);
        x = middleX() + (x - middleX()) * in;
        y = middleY() + (y - middleY()) * in;
    }
}
