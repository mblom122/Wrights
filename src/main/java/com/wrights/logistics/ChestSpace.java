package com.wrights.logistics;

import java.util.function.Predicate;

import com.wrights.research.ResearchNode;

/**
 * How much of one of the mod's own chests can be used. Every such chest has six rows of slots, and research opens
 * them: three rows from the start, and one more for each Chest Space project. All the numbers are here. No game
 * classes, so they can be tested on their own.
 */
public final class ChestSpace {
    public static final int COLUMNS = 9;
    /** The rows a chest has before any Chest Space project: as many as a single vanilla chest. */
    public static final int FIRST_ROWS = 3;
    /** The Chest Space projects, each one row more. */
    public static final int LEVELS = 3;
    public static final int ROWS = FIRST_ROWS + LEVELS;
    public static final int SLOTS = ROWS * COLUMNS;

    private ChestSpace() {
    }

    /** The project of a level, 1 to {@link #LEVELS}, or null for level 0, which needs none. */
    public static ResearchNode node(int level) {
        return switch (level) {
            case 1 -> ResearchNode.CHEST_SPACE_1;
            case 2 -> ResearchNode.CHEST_SPACE_2;
            case 3 -> ResearchNode.CHEST_SPACE_3;
            default -> null;
        };
    }

    /** The level someone has: how many of the projects are done, counted from the first without a gap. */
    public static int level(Predicate<ResearchNode> done) {
        int level = 0;
        while (level < LEVELS && done.test(node(level + 1))) {
            level++;
        }
        return level;
    }

    public static int rows(int level) {
        return FIRST_ROWS + Math.clamp(level, 0, LEVELS);
    }

    /** The slots that can be used at a level: 27, 36, 45 or 54. */
    public static int slots(int level) {
        return rows(level) * COLUMNS;
    }

    /** The level a slot needs: 0 for the first three rows, then 1, 2 and 3 for the rows after them. */
    public static int levelOf(int slot) {
        return Math.clamp(slot / COLUMNS - FIRST_ROWS + 1, 0, LEVELS);
    }

    /** The project that opens a slot, or null for a slot of the first three rows. */
    public static ResearchNode needs(int slot) {
        return node(levelOf(slot));
    }

    /**
     * What a comparator reads from the chest, by vanilla's rule but over the slots that can be used only.
     *
     * @param fill how full the slots that can be used are, each from 0 to 1, added together
     * @param any  whether one of them holds anything
     */
    public static int signal(float fill, boolean any, int open) {
        if (open <= 0) {
            return 0;
        }
        return (int) Math.floor(fill / open * 14F) + (any ? 1 : 0);
    }
}
