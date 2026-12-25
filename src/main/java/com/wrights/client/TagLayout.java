package com.wrights.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Where the texts that float over tagged chests go on the screen, so that those over chests standing close do
 * not lie on top of each other. The one the player looks at is written in full and stays where it is. The
 * others, the nearest first, are written in full where there is room; where there is not, only their role line
 * is written, and that is moved up, a line at a time, until it is free. One that finds no room is left out.
 *
 * <p>All measures are as seen from the eye: a length across the view divided by how far away it is. So nothing
 * here knows of the window's size or the field of view.
 */
final class TagLayout {
    /** How many lines up a short text is tried before it is left out. */
    static final int LIFTS = 8;
    /** The space kept between two texts, in line heights of the lower one. */
    private static final double GAP = 0.15D;

    private TagLayout() {
    }

    /**
     * One text that wants to be shown.
     *
     * @param x      the middle of the text across the view, right of the centre
     * @param y      the bottom of the text, above the centre
     * @param depth  how far in front of the eye it is; at or behind the eye it is not laid out
     * @param width  the width of its widest line
     * @param brief  the width of its role line
     * @param line   the height of one line
     * @param lines  how many lines it has in full
     * @param aimed  the player looks at its chest
     */
    record Ask(double x, double y, double depth, double width, double brief, double line, int lines, boolean aimed) {
    }

    /**
     * @param shown false for a text that is left out
     * @param brief only the role line is written
     * @param lift  how far up from its own place the text is written
     */
    record Placed(boolean shown, boolean brief, double lift) {
        static final Placed FULL = new Placed(true, false, 0.0D);
        static final Placed OUT = new Placed(false, false, 0.0D);
    }

    private record Box(double left, double bottom, double right, double top) {
        boolean meets(Box other) {
            return left < other.right && other.left < right && bottom < other.top && other.bottom < top;
        }
    }

    /** One answer for each text asked for, in the order they were given. */
    static List<Placed> place(List<Ask> asks) {
        Placed[] placed = new Placed[asks.size()];
        Integer[] order = new Integer[asks.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        // The one looked at first, then the nearest: what is placed first keeps its place.
        Arrays.sort(order, Comparator.<Integer, Boolean>comparing(i -> !asks.get(i).aimed()).thenComparingDouble(i -> asks.get(i).depth()));
        List<Box> taken = new ArrayList<>();
        for (int index : order) {
            Ask ask = asks.get(index);
            if (ask.depth() <= 0.0D) {
                // Behind the eye: it is not seen and takes no room.
                placed[index] = Placed.FULL;
                continue;
            }
            Box full = box(ask, ask.width(), ask.lines(), 0.0D);
            if (ask.aimed() || free(full, taken)) {
                placed[index] = Placed.FULL;
                taken.add(full);
                continue;
            }
            placed[index] = Placed.OUT;
            for (int lift = 0; lift <= LIFTS; lift++) {
                double up = lift * ask.line() * (1.0D + 2.0D * GAP);
                Box brief = box(ask, ask.brief(), 1, up);
                if (free(brief, taken)) {
                    placed[index] = new Placed(true, true, up);
                    taken.add(brief);
                    break;
                }
            }
        }
        return List.of(placed);
    }

    private static Box box(Ask ask, double width, int lines, double up) {
        double gap = ask.line() * GAP;
        return new Box(ask.x() - width / 2.0D - gap, ask.y() + up - gap, ask.x() + width / 2.0D + gap, ask.y() + up + lines * ask.line() + gap);
    }

    private static boolean free(Box box, List<Box> taken) {
        for (Box other : taken) {
            if (box.meets(other)) {
                return false;
            }
        }
        return true;
    }
}
