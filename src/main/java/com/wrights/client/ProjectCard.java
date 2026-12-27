package com.wrights.client;

import com.wrights.client.QuickEditLayout.Area;

/** Where the words about a project go on its card, on the lab's screen and on the Research page of the menu. */
final class ProjectCard {
    /** From one line of the small text to the next. */
    static final int LINE = 8;
    /** The small text is this much of the normal size. */
    static final float SMALL = 0.75F;
    /** Lines a project's name may take on either card. */
    static final int NAME_LINES = 2;
    static final float TITLE = 1.1F;
    /** A project it opens, with its picture, and closer together when there are too many. */
    private static final int ROW = 15;
    private static final int LOW_ROW = 11;
    /** The bar for the levels. */
    private static final int LEVELS = 12;

    /** How the projects that this one opens are shown: not at all, by name, as pictures, or the first of them on one line. */
    enum Opens {
        NONE, NAMES, PICTURES, LINE
    }

    /**
     * The lab's card.
     *
     * @param top     of the first line about the project
     * @param lines   there is room for
     * @param samples where the samples are told, and {@code price} where the power is
     * @param opensAt where the projects it opens start, {@code shown} how many of them have a place, and {@code row} the height of each name
     */
    record Lab(float top, int lines, float samples, float price, Opens opens, float opensAt, int shown, int row) {
    }

    /**
     * @param found   it is done, so it costs nothing more
     * @param power   research uses power on this server
     * @param lines   the text about it takes
     * @param opening how many projects it opens
     */
    static Lab lab(Area card, boolean leveled, boolean found, boolean power, int lines, int opening) {
        float bottom = card.y() + card.h() - 31;
        float price = 0;
        float samples = 0;
        if (!found) {
            if (power) {
                bottom -= 10;
                price = bottom;
            }
            bottom -= 11;
            samples = bottom;
        }
        float top = card.y() + 46 + (leveled ? LEVELS : 0);
        // The words about it go before what it opens.
        float free = bottom - 2 - top - lines * LINE;
        Opens opens = Opens.NONE;
        int shown = 0;
        int row = free >= 9 + ROW * opening ? ROW : LOW_ROW;
        if (opening > 0 && found) {
            shown = Math.clamp((int) ((free - 9) / row), 0, opening);
            if (shown > 0) {
                opens = Opens.NAMES;
                bottom -= 9 + row * shown;
            }
        } else if (opening > 0 && free >= 30) {
            opens = Opens.PICTURES;
            shown = Math.min(5, opening);
            bottom -= 30;
        } else if (opening > 0 && leveled && free >= 14) {
            opens = Opens.LINE;
            shown = 1;
            bottom -= 14;
        }
        return new Lab(top, (int) ((bottom - 2 - top) / LINE), samples, price, opens, bottom, shown, row);
    }

    /** Where the text about the project starts on the menu's card. */
    static float menuTop(Area card, boolean leveled) {
        return card.y() + 52 + (leveled ? LEVELS : 0);
    }

    /** Lines there is room for on the menu's card, over the samples and the power when {@code power}. */
    static int menuLines(boolean leveled, boolean power) {
        return (leveled ? 9 : 10) - (power ? 1 : 0);
    }

    private ProjectCard() {
    }
}
