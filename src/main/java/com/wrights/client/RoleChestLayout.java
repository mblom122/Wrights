package com.wrights.client;

import com.wrights.menu.RoleChestMenu;

/** Where the screen of one of the mod's own chests stands. No game classes, so it can be tested on its own. */
final class RoleChestLayout {
    static final int WIDTH = 176;
    static final int HEIGHT = RoleChestMenu.HEIGHT;
    /** The rows of vanilla's picture of a large chest that are left out, between the chest's slots and the player's. */
    static final int CUT_FROM = 127;
    static final int CUT = 10;

    private RoleChestLayout() {
    }

    /**
     * The top of the screen in a window that high. In the middle when that leaves room for the label bar above it,
     * else just low enough for the bar, and in the middle again when not even that fits.
     */
    static int top(int screenHeight) {
        int middle = (screenHeight - HEIGHT) / 2;
        if (middle >= ChestLabelBar.ROOM || HEIGHT + ChestLabelBar.ROOM > screenHeight) {
            return middle;
        }
        return ChestLabelBar.ROOM;
    }
}
