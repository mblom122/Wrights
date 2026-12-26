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

    /** Top edge of the vanilla hotbar strip ({@code screenHeight - 22}). */
    public static int hotbarTop(int screen) {
        return screen - 22;
    }

    /** Y so {@code size} sits above hotbar + health / hunger / XP. */
    public static int aboveHotbarY(int screen, int size) {
        return Mth.clamp(screen - HOTBAR_CLEARANCE - size, 2, Math.max(2, screen - size - 2));
    }

    /** Horizontal center over the hotbar. */
    public static int aboveHotbarX(int screen, int size) {
        return Mth.clamp(hotbarLeft(screen) + (HOTBAR_WIDTH - size) / 2, 2, Math.max(2, screen - size - 2));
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
     */
    public static int[] modeBox(int screenW, int screenH, int width, int height, int[] help) {
        return clear(modeX(screenW, width), modeY(screenH, height), screenW, screenH, width, height, help);
    }

    /** The same for a box that would stand at {@code x, y}. */
    static int[] clear(int x, int y, int screenW, int screenH, int width, int height, int[] help) {
        int bars = screenH - HOTBAR_CLEARANCE;
        if (x < hotbarRight(screenW) && x + width > hotbarLeft(screenW) && y + height > bars) {
            y = bars - height;
        }
        if (x < help[2] && x + width > help[0] && y < help[3] && y + height > help[1]) {
            y = help[1] - 4 - height;
        }
        return new int[] {x, Math.max(2, y)};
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
