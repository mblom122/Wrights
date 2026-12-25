package com.wrights.ore;

import java.util.Locale;

import com.wrights.research.ResearchNode;

/** The lenses a player fits for good, in their order. Each lets the scanner tell more ores apart. */
public enum OreLens {
    METALS, MINERALS, GEMS, DEEP;

    /** 1 to 4. A player with none is at 0. */
    public int level() {
        return ordinal() + 1;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String nameKey() {
        return "item.wrights." + id() + "_lens";
    }

    public ResearchNode node() {
        return switch (this) {
            case METALS -> ResearchNode.METALS_LENS;
            case MINERALS -> ResearchNode.MINERALS_LENS;
            case GEMS -> ResearchNode.GEMS_LENS;
            case DEEP -> ResearchNode.DEEP_LENS;
        };
    }

    /** The lens of that level, or null when there is none. */
    public static OreLens at(int level) {
        return level < 1 || level > values().length ? null : values()[level - 1];
    }

    /** The lens for an ore no list names, by the pickaxe it needs. The best one it asks for counts. */
    static OreLens byPickaxe(boolean iron, boolean diamond, boolean better) {
        return better ? DEEP : diamond ? GEMS : iron ? MINERALS : METALS;
    }
}
