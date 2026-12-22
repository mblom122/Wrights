package com.wrights.hangar;

/**
 * Where the menu slots sit on the two hangar screens, relative to the screen's top-left corner. The
 * menus (server and client) and the screens read the same numbers so slots and art line up.
 * <p>
 * The Wright Hangar (block wrightport) panel is {@link #BLOCK_W}×{@link #BLOCK_H}; the Personal
 * Wrightport case is {@link #PERSONAL_W}×{@link #PERSONAL_H}. Both have the 176×90 inventory plate
 * centred under them, {@link #INV_GAP} below.
 */
public final class HangarLayout {
    public static final int BLOCK_W = 400;
    public static final int BLOCK_H = 252;
    public static final int PERSONAL_W = 312;
    public static final int PERSONAL_H = 240;

    public static final int INV_W = 176;
    public static final int INV_H = 90;
    public static final int INV_GAP = 4;
    /** First inventory item, inside the plate. */
    public static final int INV_ITEM = 8;

    /** Module wells on the Wright Hangar: three in a column, the fuel well under them. Item positions. */
    private static final int MODULE_X = 317;
    private static final int MODULE_Y = 51;
    private static final int MODULE_STEP = 22;
    private static final int FUEL_Y = 128;
    /** Upgrade wells on the Wright Hangar, beside the energy bar: energy, then bays. Item positions. */
    public static final int UPGRADE_X = 49;
    public static final int UPGRADE_Y = 51;
    public static final int UPGRADE_STEP = 24;

    private HangarLayout() {
    }

    /** Where port place {@code index} (0..2 modules, the fuel place, then the upgrade places) puts its item on the Wright Hangar. */
    public static int[] moduleSlot(int index) {
        if (index >= com.wrights.item.PortItems.UPGRADES) {
            return new int[] {UPGRADE_X + (index - com.wrights.item.PortItems.UPGRADES) * UPGRADE_STEP, UPGRADE_Y};
        }
        if (index >= com.wrights.item.PortItems.FUEL) {
            return new int[] {MODULE_X, FUEL_Y};
        }
        return new int[] {MODULE_X, MODULE_Y + index * MODULE_STEP};
    }

    /** Left edge of the inventory plate under a panel {@code panelW} wide. */
    public static int invPlateLeft(int panelW) {
        return (panelW - INV_W) / 2;
    }

    public static int invPlateTop(int panelH) {
        return panelH + INV_GAP;
    }

    /** First player-inventory item X on the Wright Hangar. */
    public static int invSlotLeft() {
        return invPlateLeft(BLOCK_W) + INV_ITEM;
    }

    /** First player-inventory item Y on the Wright Hangar. */
    public static int invSlotTop() {
        return invPlateTop(BLOCK_H) + INV_ITEM;
    }

    public static int personalInvSlotLeft() {
        return invPlateLeft(PERSONAL_W) + INV_ITEM;
    }

    public static int personalInvSlotTop() {
        return invPlateTop(PERSONAL_H) + INV_ITEM;
    }

    public static int screenHeight(int panelH) {
        return panelH + INV_GAP + INV_H;
    }
}
