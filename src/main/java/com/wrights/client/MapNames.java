package com.wrights.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the names on the research map go. They never get too small to read, and never lie on each
 * other: a name first moves to another side of its project, and the least important ones give way.
 */
final class MapNames {
    /** How close the map opens: every project has its name here. */
    static final double OPEN_ZOOM = 1.0;
    static final float SMALLEST = 0.75F;
    /** Of the map: how wide a name may be close up, so it fits between two projects. */
    private static final double ROOM = 80;
    /** The dark strip goes this far out from the text. */
    static final float SIDE = 3;
    static final float RIM = 1.5F;
    /** For the progress bar under a name. */
    static final float BAR = 6;

    record Box(double x, double y, double w, double h) {
        boolean meets(Box other) {
            return x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h;
        }
    }

    /** A project that wants a name: its middle on the screen, half its platform's width, and the size of the name's strip. Low ranks go first. */
    record Wish<K>(K key, double x, double y, double r, double w, double h, int rank) {
        private List<Box> places() {
            double deep = r * HoldMenuLayout.SQUASH;
            double low = y + deep + 4;
            double high = y - 1.5 * r - h - 2;
            double out = r + 4;
            return List.of(
                    new Box(x - w / 2, low, w, h),
                    new Box(x - w / 2, high, w, h),
                    new Box(x + out, y - h / 2, w, h),
                    new Box(x - out - w, y - h / 2, w, h),
                    new Box(x, low, w, h),
                    new Box(x - w, low, w, h),
                    new Box(x, high, w, h),
                    new Box(x - w, high, w, h));
        }

        private Box platform() {
            return new Box(x - r, y - r * HoldMenuLayout.SQUASH, 2 * r, 2 * r * HoldMenuLayout.SQUASH);
        }
    }

    private MapNames() {
    }

    static float scale(double zoom) {
        return Math.max(SMALLEST, 0.85F * (float) zoom);
    }

    /** How wide the text itself may be at that zoom, with {@code mark} for a tick or a lock before it. */
    static float room(double zoom, float mark) {
        return (float) (ROOM * Math.max(zoom, OPEN_ZOOM)) - mark;
    }

    /** @param width of the whole name in the font, at scale 1 */
    static <K> Wish<K> wish(K key, double x, double y, double r, double zoom, int width, float mark, boolean bar, int rank) {
        double text = Math.min(room(zoom, mark), width * scale(zoom));
        return new Wish<>(key, x, y, r, Math.max(bar ? 46 : 0, text + mark + 2 * SIDE), 8 * scale(zoom) + 2 * RIM + (bar ? BAR : 0), rank);
    }

    /** The strip of every name there is room for. Nothing goes over {@code taken}. */
    static <K> Map<K, Box> place(List<Wish<K>> wishes, List<Box> taken) {
        List<Wish<K>> order = new ArrayList<>(wishes);
        order.sort(Comparator.comparingInt(Wish::rank));
        List<Box> used = new ArrayList<>(taken);
        Map<K, Box> names = new LinkedHashMap<>();
        for (Wish<K> wish : order) {
            Box best = null;
            for (Box place : wish.places()) {
                if (used.stream().anyMatch(place::meets)) {
                    continue;
                }
                boolean clear = wishes.stream().noneMatch(other -> other != wish && place.meets(other.platform()));
                if (clear) {
                    best = place;
                    break;
                }
                best = best == null ? place : best;
            }
            if (best != null) {
                used.add(best);
                names.put(wish.key(), best);
            }
        }
        return names;
    }
}
