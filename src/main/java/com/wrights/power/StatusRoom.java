package com.wrights.power;

import java.util.List;

import com.wrights.menu.CoalGeneratorMenu;
import com.wrights.menu.GeneratorMenu;

/**
 * The room the texts have in the windows of the machines that make power. In those that burn something the status stands under the
 * bar of the fuel that burns, over the line that says what the machine holds. A text that would need more lines than fit is cut, so it never lies over that line.
 */
public final class StatusRoom {
    /** How much smaller than the game's own letters the status is written. */
    public static final float SCALE = 0.8F;
    /** From the top of the fuel slot down to the first line, and from one line to the next. */
    public static final int FIRST_LINE = 21;
    public static final int LINE_HEIGHT = 9;
    /** How wide a line may be, counted in the pixels of the game's letters before they are made smaller. */
    public static final int WIDTH = (int) ((CoalGeneratorMenu.WIDTH - 18) / SCALE);
    /** How wide the line that says what it holds and its bar are, left of the charging slot. */
    public static final int BESIDE_SLOT = GeneratorMenu.RIGHT_X - 6 - 9;
    /** From that line down to the one under its bar. */
    public static final int UNDER_BAR = 17;
    /** How many lines fit before the line that says what it holds. */
    public static final int LINES = (CoalGeneratorMenu.POWER_Y - CoalGeneratorMenu.FUEL_Y - FIRST_LINE) / LINE_HEIGHT;

    private StatusRoom() {
    }

    /** The lines of a wrapped status that are drawn: no more than fit. */
    public static <T> List<T> held(List<T> lines) {
        return lines.size() <= LINES ? lines : lines.subList(0, LINES);
    }
}
