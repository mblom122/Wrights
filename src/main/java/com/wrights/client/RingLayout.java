package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

/**
 * Where everything stands on the Personal Wrightport's screen: the player in the middle and a platform for each wright
 * around them, as many to the left as to the right. An odd one stands in front. The platform for one more wright stands
 * in front when that place is free, else at the back to the right.
 *
 * @param wrights the wrights' platforms, in the order of the bays
 * @param free the platform for one more wright, or null
 */
record RingLayout(int width, int height, Box info, Box player, Box energy, Box research, List<Place> wrights, @Nullable Place free) {
    /** What {@link #at} answers for the free platform, and for none. */
    static final int FREE = -2;
    static final int NONE = -1;

    /** Across from the edge (0) to the player (1), and down from the back (0) to the front (1), from front to back, for one side. */
    private static final double[][][] SIDES = {
            {},
            {{0.4, 0.6}},
            {{0.65, 0.8}, {0.1, 0.25}},
            {{0.7, 1}, {0, 0.48}, {0.4, 0}},
            {{0.85, 1}, {0.3, 0.8}, {0, 0.33}, {0.5, 0.03}},
            {{0.85, 1}, {0.3, 0.8}, {0, 0.33}, {0.5, 0.03}, {1, 0}}};

    record Box(int x, int y, int w, int h) {
        int right() {
            return x + w;
        }

        int bottom() {
            return y + h;
        }

        boolean holds(double px, double py) {
            return px >= x && py >= y && px < right() && py < bottom();
        }

        boolean overlaps(Box other) {
            return x < other.right() && other.x < right() && y < other.bottom() && other.y < bottom();
        }
    }

    /** One platform with the wright above it and the word below it, around its middle. {@code size} is how wide all of it is. */
    record Place(int x, int y, int size, int tall) {
        Box box() {
            return new Box(x - size / 2, y - tall / 2, size, tall);
        }
    }

    static RingLayout of(int count, boolean hasFree, int width, int height) {
        boolean small = height < 270 || width < 480;
        int edge = small ? 4 : 12;
        Box info = new Box(edge, small ? 4 : 10, width - 2 * edge, small ? 56 : 64);
        int foot = height - 23;
        Box energy = new Box(edge, foot, width / 2 - edge - 4, 20);
        Box research = new Box(width / 2 + 4, foot, width / 2 - edge - 4, 20);

        int top = info.bottom() + 2;
        int room = foot - 1 - top;
        // The nearest platforms. Sizes are even, so that the two sides mirror each other to the pixel.
        int near = Math.clamp((int) Math.min(width * 0.1376, room * 0.36), 44, 80) / 2 * 2;
        int tall = Math.max(40, near * 85 / 100) / 2 * 2;
        Place front = new Place(width / 2, top + room - tall / 2, near, tall);
        Box player = new Box(width / 2 - near / 2, top, near, front.box().y() - top);

        int side = count / 2;
        List<Place> places = new ArrayList<>();
        for (double[] at : SIDES[side]) {
            Place left = place(at, width, top, room, near, tall);
            places.add(left);
            places.add(mirror(left, width));
        }
        boolean odd = count % 2 == 1;
        if (odd) {
            places.add(front);
        }
        Place free = !hasFree ? null : odd ? mirror(place(new double[] {1, 0}, width, top, room, near, tall), width) : front;
        return new RingLayout(width, height, info, player, energy, research, List.copyOf(places), free);
    }

    private static Place place(double[] at, int width, int top, int room, int near, int tall) {
        double scale = 0.84 + 0.16 * at[1];
        int size = (int) (near * scale) / 2 * 2;
        int high = (int) (tall * scale) / 2 * 2;
        int from = 2 + near / 2;
        int to = width / 2 - near - 2;
        return new Place(from + (int) (at[0] * (to - from)), top + tall / 2 + (int) (at[1] * (room - tall)), size, high);
    }

    private static Place mirror(Place place, int width) {
        return new Place(width - place.x(), place.y(), place.size(), place.tall());
    }

    /** The bay under the mouse, {@link #FREE} or {@link #NONE}. */
    int at(double x, double y) {
        for (int i = 0; i < wrights.size(); i++) {
            if (wrights.get(i).box().holds(x, y)) {
                return i;
            }
        }
        return free != null && free.box().holds(x, y) ? FREE : NONE;
    }
}
