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
        NONE, ICON, NAME, SORT, MODE, COLOR, GLOW, SWATCH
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
            case NONE, NAME, COLOR -> Optional.empty();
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
