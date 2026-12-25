package com.wrights.client;

import java.util.Optional;

import javax.annotation.Nullable;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.logistics.ChestLabel;
import com.wrights.network.StoragePayloads;

/**
 * The label bar that lies over an open chest: a slot for the chest's picture, the field for its name, a button that
 * sorts the chest and one for the way it sorts, a button for the colour of the text and one for the glow. Where its parts are and what a click or a key does, without drawing
 * anything, so that it can be tested without the game. It never touches the chest's own slots or what is on the cursor.
 *
 * @param x the bar's left edge on the screen
 * @param y its top
 * @param w its width, the same as the chest's own screen
 */
record ChestLabelBar(int x, int y, int w) {
    static final int HEIGHT = 18;
    /** The room the bar needs between the chest's screen and the edge of the window. */
    static final int ROOM = HEIGHT + 4;
    static final int BUTTON = 16;
    /** The role's own colour, then the sixteen dyes. */
    static final int SWATCHES = ChestLabel.COLORS + 1;
    static final int ENTER = 257;
    static final int KEYPAD_ENTER = 335;
    static final int ESCAPE = 256;

    enum Part {
        NONE, ICON, NAME, SORT, MODE, COLOR, GLOW, SWATCH,
        /** The button on the line under or over the bar that opens what the chest takes, or what a request chest wants. */
        TAKES
    }

    /** The height of the line that says what the chest takes, and the width of its button. */
    static final int TAKES_HEIGHT = 12;
    static final int TAKES_BUTTON = 36;
    /** Where the button stands in a chest window's title row: this far from the window's right edge and its top. */
    static final int TITLE_INSET = 7;
    static final int TITLE_TOP = 4;

    /**
     * What the line by the bar says for a chest, and the button that opens its settings.
     *
     * @param textKey   the line; {@code %s} in it is the list of what the chest takes or wants
     * @param buttonKey the word on the button
     * @param tipKey    the button's tooltip
     */
    record Takes(String textKey, String buttonKey, String tipKey) {
        /**
         * @param listed whether there is anything to list: rules for a storage chest that picks, lines for a request chest
         */
        static Takes of(com.wrights.logistics.ChestRole role, com.wrights.logistics.ChestFilter.Mode mode, boolean listed) {
            return switch (role) {
                case STORAGE -> new Takes(switch (mode) {
                    case ANY -> "menu.wrights.filter_any";
                    case REMEMBER -> "menu.wrights.filter_remember";
                    default -> listed ? "menu.wrights.filter_rules" : "menu.wrights.filter_nothing";
                }, "menu.wrights.filter_button", "menu.wrights.filter_tip");
                case REQUEST -> new Takes(listed ? "menu.wrights.wants_list" : "menu.wrights.wants_nothing", "menu.wrights.wants_button", "menu.wrights.wants_tip");
                // No filter to set: the line says what wrights do with such a chest, and the button opens its settings.
                case DUMP -> new Takes("hud.wrights.storage_role_tip_dump", "menu.wrights.filter_button", "menu.wrights.settings_tip");
                case SUPPLY -> new Takes("hud.wrights.storage_role_tip_supply", "menu.wrights.filter_button", "menu.wrights.settings_tip");
                case MACHINE -> new Takes(listed ? "menu.wrights.feed_list" : "menu.wrights.feed_nothing", "menu.wrights.feed_button", "menu.wrights.feed_tip");
            };
        }
    }

    /**
     * Where the line that says what the chest takes goes: on the far side of the bar from the chest's screen.
     *
     * @return its top, or -1 when it does not fit on the screen
     */
    int takesY(int guiTop, int screenHeight) {
        if (y < guiTop) {
            int top = y - TAKES_HEIGHT - 4;
            return top >= 1 ? top : -1;
        }
        int top = y + HEIGHT + 4;
        return top + TAKES_HEIGHT <= screenHeight ? top : -1;
    }

    /** Where the button that opens what the chest takes stands. {@code onLine}: on the line by the bar, else in the chest's title row. */
    record Spot(int x, int y, int w, int h, boolean onLine) {
        boolean over(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        }
    }

    /** Where the mark of a chest that waits stands when there is no line for the reason: left of the button in the title row. */
    static Spot markSpot(Spot button) {
        return new Spot(Math.max(0, button.x() - TAKES_HEIGHT - 2), button.y(), TAKES_HEIGHT, button.h(), false);
    }

    /**
     * Where the button goes: on the line by the bar when that has room, else in the title row of the chest's own
     * window, at its right end. It is never left out, whatever the size of the window and the scale of the screens.
     *
     * @param bar   the bar of this chest screen, or null when it has no room
     * @param width the width of the button, from the word on it
     */
    static Spot takesSpot(@Nullable ChestLabelBar bar, int guiLeft, int guiTop, int guiWidth, int screenWidth, int screenHeight, int width) {
        int lineY = bar == null ? -1 : bar.takesY(guiTop, screenHeight);
        if (lineY >= 0) {
            return new Spot(bar.x(), lineY, width, TAKES_HEIGHT, true);
        }
        int left = Math.max(0, Math.min(guiLeft + guiWidth - TITLE_INSET - width, screenWidth - width));
        int top = Math.max(0, Math.min(guiTop + TITLE_TOP, screenHeight - TAKES_HEIGHT));
        return new Spot(left, top, width, TAKES_HEIGHT, false);
    }

    /**
     * Whether an open container shows the line "No tag. Right-click it with the Storage tool to tag it.": only to a
     * player who can tag, with the controller in hand, on a container in the world that has no tag.
     */
    static boolean untaggedLine(boolean mayTag, boolean controller, boolean containerInWorld, boolean tagged) {
        return mayTag && controller && containerInWorld && !tagged;
    }

    /** What lies under the mouse. {@code swatch} is the place in the colour row, counted from 0, for {@link Part#SWATCH}. */
    record Hit(Part part, int swatch) {
        static final Hit NONE = new Hit(Part.NONE, 0);
    }

    /** What to do with a key that was pressed. */
    enum Key {
        /** Not the bar's: the chest's screen gets it as always. */
        PASS,
        /** Typed into the name. The chest's screen must not see it, or E would close it. */
        TYPE,
        /** Keeps the name and leaves the field. */
        SAVE
    }

    /**
     * Where the bar goes for a chest screen at this place: above it when there is room, else below, else nowhere.
     *
     * @return null when the bar does not fit, and nothing is shown
     */
    @Nullable
    static ChestLabelBar place(int guiLeft, int guiTop, int guiWidth, int guiHeight, int screenHeight) {
        if (guiWidth < 150) {
            return null;
        }
        if (guiTop >= ROOM) {
            return new ChestLabelBar(guiLeft, guiTop - ROOM + 2, guiWidth);
        }
        if (guiTop + guiHeight + ROOM <= screenHeight) {
            return new ChestLabelBar(guiLeft, guiTop + guiHeight + 2, guiWidth);
        }
        return null;
    }

    int iconX() {
        return x;
    }

    int nameX() {
        return x + HEIGHT + 2;
    }

    int nameWidth() {
        return sortX() - 2 - nameX();
    }

    /** The button that sorts the chest. */
    int sortX() {
        return modeX() - BUTTON - 2;
    }

    /** The button that changes the way it sorts. */
    int modeX() {
        return colorX() - BUTTON - 2;
    }

    int colorX() {
        return glowX() - BUTTON - 2;
    }

    int glowX() {
        return x + w - BUTTON;
    }

    int swatchWidth() {
        return w / SWATCHES;
    }

    boolean over(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + HEIGHT;
    }

    /** @param colors the colour row is open, and covers the bar */
    Hit hit(double mouseX, double mouseY, boolean colors) {
        if (!over(mouseX, mouseY)) {
            return Hit.NONE;
        }
        if (colors) {
            int index = (int) ((mouseX - x) / swatchWidth());
            return index < SWATCHES ? new Hit(Part.SWATCH, index) : Hit.NONE;
        }
        if (mouseX < x + HEIGHT) {
            return new Hit(Part.ICON, 0);
        }
        if (mouseX >= nameX() && mouseX < nameX() + nameWidth()) {
            return new Hit(Part.NAME, 0);
        }
        if (mouseX >= sortX() && mouseX < sortX() + BUTTON) {
            return new Hit(Part.SORT, 0);
        }
        if (mouseX >= modeX() && mouseX < modeX() + BUTTON) {
            return new Hit(Part.MODE, 0);
        }
        if (mouseX >= colorX() && mouseX < colorX() + BUTTON) {
            return new Hit(Part.COLOR, 0);
        }
        if (mouseX >= glowX()) {
            return new Hit(Part.GLOW, 0);
        }
        return Hit.NONE;
    }

    /** The colour a place in the colour row stands for: the role's own first, then the dyes in their order. */
    static int colorOf(int swatch) {
        return swatch <= 0 ? ChestLabel.ROLE_COLOR : swatch - 1;
    }

    /**
     * What a click on a part asks of the server, or empty when it asks nothing.
     *
     * @param carried the kind of item on the cursor, or null for an empty hand. It is only looked at: the slot is a
     *                picture of an item, and takes nothing
     */
    static Optional<CustomPacketPayload> click(StoragePayloads.OpenLabel label, Hit hit, @Nullable ResourceLocation carried) {
        return switch (hit.part()) {
            case ICON -> carried != null ? Optional.of(StoragePayloads.LabelSet.icon(label.pos(), carried))
                    // An empty hand takes the player's own pick away, when there is one.
                    : label.icon().isPresent() ? Optional.of(StoragePayloads.LabelSet.icon(label.pos(), null)) : Optional.empty();
            case GLOW -> Optional.of(StoragePayloads.LabelSet.glow(label.pos(), !label.glow()));
            case SWATCH -> Optional.of(StoragePayloads.LabelSet.color(label.pos(), colorOf(hit.swatch())));
            case SORT -> Optional.of(new StoragePayloads.SortAsk(label.pos(), false));
            case MODE -> Optional.of(new StoragePayloads.SortAsk(label.pos(), true));
            case NONE, NAME, COLOR, TAKES -> Optional.empty();
        };
    }

    /** @param typing the name field has the keys */
    static Key key(int key, boolean typing) {
        if (!typing) {
            return Key.PASS;
        }
        return key == ENTER || key == KEYPAD_ENTER || key == ESCAPE ? Key.SAVE : Key.TYPE;
    }
}
