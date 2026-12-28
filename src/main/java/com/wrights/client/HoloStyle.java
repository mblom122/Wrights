package com.wrights.client;

/** Every colour of the hologram menus: the Shift menu and the quick settings. Change them here only. */
final class HoloStyle {
    static final int PANEL_TOP = 0xF2141622;
    static final int PANEL_BOTTOM = 0xF20A0C14;
    static final int PANEL_SOLID = 0xFF0A0C14;
    /** Boxes in the world let a little of it through. */
    static final int HUD_TOP = 0xD6141622;
    static final int HUD_BOTTOM = 0xD60A0C14;
    /** The frame of a tooltip. */
    static final int TIP_FILL = 0xF40A0C14;
    static final int TIP_EDGE_END = 0xFF10707C;
    static final int EDGE = 0xFF6D708A;
    static final int INNER_EDGE = 0xFF2B2D3F;
    static final int CYAN = 0xFF22E0F2;
    static final int LIGHT_CYAN = 0xFFB8FBFF;
    static final int MUTED = 0xFF8B93AB;
    static final int TEXT = 0xFFFFFFFF;
    /** Face of a button or choice that is on. */
    static final int ON_FILL = 0xFF0C3340;
    /** Behind an item in a slot: light enough for coal to be seen on it. The second pair is for the slot that is picked. */
    static final int ITEM_TOP = 0xFF4C536C;
    static final int ITEM_BOTTOM = 0xFF3A4058;
    static final int ITEM_ON_TOP = 0xFF2A6C7E;
    static final int ITEM_ON_BOTTOM = 0xFF1E5262;
    /** Unlit part of a value bar and the track of a scroll bar. */
    static final int BAR_OFF = 0xFF1C2733;
    static final int DARK_TEXT = 0xFF0A0C14;
    static final int KEY = 0xFFE8EDF2;
    /** Text of what cannot be used now. */
    static final int OFF_TEXT = 0xFF5B6278;
    /** A line that says what to look out for. */
    static final int NOTE = 0xFFFFC83D;
    static final int DIM_TOP = 0x73040810;
    static final int DIM_BOTTOM = 0xB0040810;

    /** A platform that is not selected. */
    static final int PLATE = 0xE00E2A35;
    static final int PLATE_EDGE = EDGE;
    static final int PLATE_RING = CYAN;
    static final int PLATE_CONE = CYAN;
    static final int PLATE_UNDER = 0xFF05060A;

    /** The selected platform, in the menu and in the quick settings: white like the controller. */
    static final int SELECTED_PLATE = 0xFFDFE6EA;
    static final int SELECTED_EDGE = 0xFFFFFFFF;
    static final int SELECTED_RING = 0xFF22E0F2;
    static final int SELECTED_CONE = 0xFFC8FAFF;
    static final int SELECTED_GLOW = 0xFF22E0F2;
    /** Texture suffix of the selected hologram, how much brighter it is drawn, and how far it is lifted. */
    static final String SELECTED_HOLOGRAM = "_c";
    static final float SELECTED_BRIGHT = 1.7F;
    static final float SELECTED_LIFT = 3F;

    /** The selected icon tile in the quick settings. */
    static final int TILE_FILL = 0xFF0C3340;
    static final int TILE_EDGE = 0xFFFFFFFF;
    static final int TILE_GLOW = 0xFF22E0F2;
    static final int TILE_NAME = 0xFFFFFFFF;

    private HoloStyle() {
    }
}
