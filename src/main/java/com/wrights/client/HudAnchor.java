package com.wrights.client;

import net.minecraft.util.Mth;

import com.wrights.WrightsClientConfig;

/** Where a hint stack or a toast stack is drawn on the screen. */
public final class HudAnchor {
    public static final int TOP = 0;
    public static final int BOTTOM = 1;
    public static final int LEFT = 2;
    public static final int RIGHT = 3;
    public static final int CENTER = 4;
    public static final int CUSTOM = 5;
    /**
     * Room from the bottom of the screen so Bottom placement clears the hotbar, XP bar,
     * and survival health / hunger (and armor / air) rows — close above the hearts, not mid-screen.
     * Vanilla hearts sit at {@code height - 39}; armor / air at {@code height - 49}.
     */
    public static final int HOTBAR_CLEARANCE = 46;
    /** Vanilla hotbar width; used to park Ctrl/Shift menus beside it. */
    public static final int HOTBAR_WIDTH = 182;
    /** Gap between the mode menu and the hotbar edge. */
    public static final int HOTBAR_GAP = 4;
    /** How wide the game's slot beside the hotbar is, for a thing in the other hand. */
    static final int OTHER_HAND = 29;

    private HudAnchor() {
    }

    /** Left edge of the centered vanilla hotbar. */
    public static int hotbarLeft(int screen) {
        return (screen - HOTBAR_WIDTH) / 2;
    }

    /** Right edge of the centered vanilla hotbar. */
    public static int hotbarRight(int screen) {
        return hotbarLeft(screen) + HOTBAR_WIDTH;
    }

    /** Left and right edge of the hotbar with the slot the game draws beside it for a thing in the other hand. */
    static int[] hotbar(int screen, boolean slotLeft, boolean slotRight) {
        return new int[] {hotbarLeft(screen) - (slotLeft ? OTHER_HAND : 0), hotbarRight(screen) + (slotRight ? OTHER_HAND : 0)};
    }

    /**
     * How high the bars at the bottom have to count for the game's short message to stand clear of a panel. The game centres
     * the message 9 over the bars, and never lower than 68 from the bottom.
     *
     * @param bars how high they are
     * @param top  of the panel, or -1 when there is none
     */
    static int messageHeight(int screen, int bars, int top, int bottom) {
        int middle = screen - Math.max(bars + 9, 68);
        if (top < 0 || middle + 7 <= top || middle - 6 >= bottom || top < 14) {
            return bars;
        }
        return screen - top - 2;
    }

    public static int hintSpot() {
        return Mth.clamp(WrightsClientConfig.HUD_HINT.get(), TOP, CUSTOM);
    }

    public static int toastSpot() {
        return Mth.clamp(WrightsClientConfig.HUD_TOAST.get(), TOP, CUSTOM);
    }

    public static int x(int spot, int custom, int screen, int size) {
        int raw = switch (spot) {
            case LEFT -> 6;
            case RIGHT -> screen - 6 - size;
            case CUSTOM -> custom * screen / 1000 - size / 2;
            default -> (screen - size) / 2;
        };
        return Mth.clamp(raw, 2, Math.max(2, screen - size - 2));
    }

    public static int y(int spot, int custom, int screen, int size) {
        int raw = switch (spot) {
            case TOP -> 6;
            // Above hotbar + hearts / hunger / XP (mode title + help default).
            case BOTTOM -> screen - HOTBAR_CLEARANCE - size;
            case CUSTOM -> custom * screen / 1000 - size / 2;
            default -> (screen - size) / 2;
        };
        return Mth.clamp(raw, 2, Math.max(2, screen - size - 2));
    }

    public static int hintX(int screen, int size) {
        return x(hintSpot(), WrightsClientConfig.HUD_HINT_X.get(), screen, size);
    }

    public static int hintY(int screen, int size) {
        return y(hintSpot(), WrightsClientConfig.HUD_HINT_Y.get(), screen, size);
    }

    public static int toastX(int screen, int size) {
        return x(toastSpot(), WrightsClientConfig.HUD_TOAST_X.get(), screen, size);
    }

    public static int toastY(int screen, int size) {
        return y(toastSpot(), WrightsClientConfig.HUD_TOAST_Y.get(), screen, size);
    }

    public static int modeSpot() {
        return Mth.clamp(WrightsClientConfig.HUD_MODE.get(), TOP, CUSTOM);
    }

    /**
     * Left/Right park beside the hotbar: Left ends just left of it, Right starts just right of
     * it, both clear of the centered action-bar text. Other spots match hint/toast placement.
     */
    public static int modeX(int screen, int size) {
        int spot = modeSpot();
        int raw = switch (spot) {
            case LEFT -> hotbarLeft(screen) - HOTBAR_GAP - size;
            case RIGHT -> hotbarRight(screen) + HOTBAR_GAP;
            case CUSTOM -> WrightsClientConfig.HUD_MODE_X.get() * screen / 1000 - size / 2;
            default -> (screen - size) / 2;
        };
        return Mth.clamp(raw, 2, Math.max(2, screen - size - 2));
    }

    /**
     * Left/right sit on the bottom edge beside the hotbar. Other spots match hint/toast placement.
     */
    public static int modeY(int screen, int size) {
        int spot = modeSpot();
        if (spot == LEFT || spot == RIGHT) {
            return Mth.clamp(screen - size - 2, 2, Math.max(2, screen - size - 2));
        }
        return y(spot, WrightsClientConfig.HUD_MODE_Y.get(), screen, size);
    }

    /** The widest a line of help may be before it goes on to the next line. */
    public static int lineWidth(int screen) {
        return Math.min(320, screen - 20);
    }

    /**
     * Where a box of the mode menu goes: beside the hotbar when it fits there, else over the bars, and never on the help lines.
     *
     * @param help left, top, right and bottom of the help lines over the hotbar
     * @param bar  left and right edge of the hotbar, from {@link #hotbar}
     */
    static int[] modeBox(int screenW, int screenH, int width, int height, int[] help, int[] bar) {
        int spot = modeSpot();
        return clear(beside(modeX(screenW, width), spot, screenW, width, bar), modeY(screenH, height), screenW, screenH, width, height, help, bar);
    }

    /** A box beside the hotbar goes further out when a slot for the other hand is there. */
    static int beside(int x, int spot, int screenW, int width, int[] bar) {
        return switch (spot) {
            case LEFT -> Math.max(2, Math.min(x, bar[0] - HOTBAR_GAP - width));
            case RIGHT -> Math.max(2, Math.min(screenW - width - 2, Math.max(x, bar[1] + HOTBAR_GAP)));
            default -> x;
        };
    }

    /** The same for a box that would stand at {@code x, y}. */
    static int[] clear(int x, int y, int screenW, int screenH, int width, int height, int[] help, int[] bar) {
        int bars = screenH - HOTBAR_CLEARANCE;
        if (x < bar[1] && x + width > bar[0] && y + height > bars) {
            y = bars - height;
        }
        if (x < help[2] && x + width > help[0] && y < help[3] && y + height > help[1]) {
            y = help[1] - 4 - height;
        }
        return new int[] {x, Math.max(2, y)};
    }

    /**
     * Where a panel starts that the player has put somewhere by hand. With many lines it grows down over the hearts and the
     * hotbar, so it is lifted off them. One with its middle in the bars was meant to be there.
     */
    static int overBars(int x, int y, int width, int height, int screenW, int screenH) {
        int bars = screenH - HOTBAR_CLEARANCE;
        boolean across = x < hotbarRight(screenW) && x + width > hotbarLeft(screenW);
        return across && y + height > bars && y + height / 2 < bars ? Math.max(2, bars - height) : y;
    }

    /** How small a box over the bars is drawn, so that it stays beside what stands in the middle of the screen. */
    static float besideMiddle(int screen, int width) {
        return Mth.clamp((screen / 2 - 84) / (float) width, 0.5F, 1F);
    }

    /** The widest a message at the side may be, so that it stays beside the words in the middle of the screen. */
    static int messageWidth(int screen, int most) {
        return Math.min(most, Math.max(150, screen / 2 - 84));
    }

    /** Where messages go that would stand at {@code y}: over the help lines when they meet, or under them when there is no room over. */
    static int apart(int y, int size, int screen, int top, int bottom) {
        if (top < 0 || y >= bottom || y + size <= top) {
            return y;
        }
        int over = top - 4 - size;
        return over >= 2 ? over : Mth.clamp(bottom + 4, 2, Math.max(2, screen - size - 2));
    }

    public static int fraction(int center, int screen) {
        if (screen <= 0) {
            return 500;
        }
        return Mth.clamp(center * 1000 / screen, 0, 1000);
    }
}
