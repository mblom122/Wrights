package com.wrights.hangar;

/**
 * Where the places for items lie on the two port screens, on the canvas of the menu. The menus (server and client) and the
 * screens read the same numbers, so the places and what is drawn round them line up.
 */
public final class HangarLayout {
    /** Where the port's places have their items in the bag of the Wright Hangar, on the canvas of the menu. */
    private static final int[] MODULE_X = {30, 52, 74};
    private static final int FUEL_X = 108;
    private static final int UPGRADE_X = 146;
    private static final int UPGRADE_STEP = 24;
    private static final int PORT_Y = 74;
    private static final int BAG_X = 98;
    private static final int BAG_Y = 107;

    /** How far the drawer of the Personal Wrightport is from the bag of the Wright Hangar. */
    private static final int DRAWER_X = 62;
    private static final int DRAWER_Y = 78;

    private HangarLayout() {
    }

    /** Where port place {@code index} (0..2 modules, the fuel place, then the upgrade places) puts its item. */
    public static int[] moduleSlot(int index) {
        int x = index >= com.wrights.item.PortItems.UPGRADES ? UPGRADE_X + (index - com.wrights.item.PortItems.UPGRADES) * UPGRADE_STEP
                : index >= com.wrights.item.PortItems.FUEL ? FUEL_X : MODULE_X[index];
        return new int[] {x, PORT_Y};
    }

    /** First player-inventory item X on the Wright Hangar. */
    public static int invSlotLeft() {
        return BAG_X;
    }

    /** First player-inventory item Y on the Wright Hangar. */
    public static int invSlotTop() {
        return BAG_Y;
    }

    /** As {@link #moduleSlot}, in the drawer of the Personal Wrightport. */
    public static int[] personalModuleSlot(int index) {
        int[] at = moduleSlot(index);
        return new int[] {at[0] + DRAWER_X, at[1] + DRAWER_Y};
    }

    public static int personalInvSlotLeft() {
        return BAG_X + DRAWER_X;
    }

    public static int personalInvSlotTop() {
        return BAG_Y + DRAWER_Y;
    }
}
