package com.wrights.dig;

import java.util.Locale;

/** What happens to the blocks a digging job takes. Jobs from before there was a choice have none. */
public enum DigMode {
    /** The blocks are gone, at once. */
    VOID,
    /** The blocks as they drop for a plain tool. */
    KEEP,
    /** More from ores: takes a wright with Fortune. */
    FORTUNE,
    /** The blocks whole: takes a wright with Silk Touch. */
    SILK;

    private static final DigMode[] VALUES = values();

    /** Takes time and gives the blocks. */
    public boolean keeps() {
        return this != VOID;
    }

    /** Takes a wright with something in its digging slot. */
    public boolean special() {
        return this == FORTUNE || this == SILK;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Null for a name it does not know. */
    public static DigMode byId(String id) {
        for (DigMode mode : VALUES) {
            if (mode.id().equals(id)) {
                return mode;
            }
        }
        return null;
    }

    /** Void for a number it does not know. */
    public static DigMode at(int index) {
        return index < 0 || index >= VALUES.length ? VOID : VALUES[index];
    }
}
