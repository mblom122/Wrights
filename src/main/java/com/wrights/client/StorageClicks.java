package com.wrights.client;

import javax.annotation.Nullable;

import com.wrights.logistics.ChestRole;

/**
 * What a click with the Storage task does on the container the player looks at. One rule, as for every tool: a
 * right-click does the next thing, a left-click takes it back, and the hint names both. Shift + right-click opens
 * the settings of the container looked at, whatever tool is picked.
 */
final class StorageClicks {
    /** What a click does. */
    enum Do {
        /** Gives the container the picked role. */
        TAG,
        /** Gives a tagged container another role. */
        CHANGE,
        /** Opens the container as without the tool. */
        OPEN,
        /** Opens the quick settings of the tag. */
        SETTINGS,
        /** Takes the tag away. */
        REMOVE,
        /** Says that one more left-click takes the tag and its rules away. */
        WARN,
        /** Says that the chest's role is fixed. */
        FIXED,
        /** Says why the player cannot tag chests yet. */
        LOCKED,
        NOTHING
    }

    /** What the row of the Storage task has picked: one of the four roles, or null for "No tag". */
    record Pick(@Nullable ChestRole role) {
        static Pick of(@Nullable ChestRole role) {
            return new Pick(role);
        }
    }

    /**
     * The container looked at.
     *
     * @param tagged its role now, or null without a tag
     * @param fixed  the role built into one of the mod's own chests, else null
     * @param opens  whether a right-click without the tool opens a screen of its own
     * @param set    whether the tag carries rules, a name, request lines or a priority of its own
     */
    record Aim(@Nullable ChestRole tagged, @Nullable ChestRole fixed, boolean opens, boolean set) {
    }

    private StorageClicks() {
    }

    static Do use(Pick pick, Aim aim) {
        if (aim.fixed() != null) {
            // One of the mod's own chests: its role cannot change, so there is nothing to set but a lost tag.
            if (aim.tagged() == null) {
                return Do.TAG;
            }
            return aim.opens() ? Do.OPEN : Do.SETTINGS;
        }
        if (pick.role() == null) {
            return aim.opens() ? Do.OPEN : aim.tagged() != null ? Do.SETTINGS : Do.NOTHING;
        }
        if (aim.tagged() == null) {
            return Do.TAG;
        }
        if (aim.tagged() != pick.role()) {
            return Do.CHANGE;
        }
        return aim.opens() ? Do.OPEN : Do.SETTINGS;
    }

    /**
     * Shift + right-click with the controller in hand, whatever tool is picked: the settings of the container looked
     * at, tagged or not.
     *
     * @param container whether the block looked at holds items
     * @param sorting   whether the server has chest sorting on
     * @param unlocked  whether the player has researched tagging
     */
    static Do shiftUse(boolean container, boolean sorting, boolean unlocked) {
        if (!container || !sorting) {
            // Not ours: the click does what it does without chest sorting.
            return Do.NOTHING;
        }
        return unlocked ? Do.SETTINGS : Do.LOCKED;
    }

    /**
     * Whether another tool is in the middle of a pick that Shift + right-click belongs to. Then a container under the
     * crosshair does not open its settings, and the click is that tool's: the Wrightport's "point at a chest" (Shift
     * cancels it), Bind inventory and the Mining tool's chest pick, and the Copy tool while it has a first corner,
     * drags a box or holds a move (Shift sets the second corner, lets go of the box, cancels the move).
     */
    static boolean otherToolPicks(boolean portChest, boolean bindInventory, boolean mineChest, boolean copyTool, boolean copyMidPick) {
        return portChest || bindInventory || mineChest || copyTool && copyMidPick;
    }

    /** Whether the Copy tool is in the middle of a pick, by its style: a box being dragged, a move in hand, or a first corner set. */
    static boolean copyMidPick(boolean box, boolean move, boolean boxDragging, boolean moveGrabbed, boolean firstCorner) {
        return box ? boxDragging : move ? moveGrabbed : firstCorner;
    }

    /**
     * Whether a scroll picks the role in the Storage task's row: over a container, without Ctrl, and with Shift only
     * while the Shift menu is not showing, where a scroll is the menu's.
     */
    static boolean scrollPicksRole(boolean container, boolean control, boolean shift, boolean menuOpen) {
        return container && !control && !(shift && menuOpen);
    }

    /**
     * Whether that scroll also picks the role with no container looked at. With Shift it opens the Shift menu instead,
     * and with the controller only in the other hand it moves along the hotbar.
     */
    static boolean scrollsAnywhere(boolean mainHand, boolean shift) {
        return mainHand && !shift;
    }

    /**
     * The roles the settings offer for a container: the four of a chest, or the one built into a chest of the mod's
     * own, and Machine as well on a block that is one.
     */
    static java.util.List<ChestRole> roles(@Nullable ChestRole fixed, boolean machine) {
        return fixed != null ? java.util.List.of(fixed) : machine ? java.util.List.of(ChestRole.values()) : ChestRole.CHESTS;
    }

    /** The role a right-click sets, when {@link #use} says TAG or CHANGE. */
    static ChestRole sets(Pick pick, Aim aim) {
        return aim.fixed() != null ? aim.fixed() : pick.role();
    }

    /** @param warned whether this same tag was warned about a moment ago */
    static Do attack(Aim aim, boolean warned) {
        if (aim.tagged() == null) {
            return Do.NOTHING;
        }
        if (aim.fixed() != null) {
            return Do.FIXED;
        }
        return aim.set() && !warned ? Do.WARN : Do.REMOVE;
    }

    /**
     * The line that names the buttons, with the Machine role picked: on a block that is no machine it says so, since
     * a right-click there sets nothing, and on one that is it does not call the block a chest.
     *
     * @param machine whether the block looked at can be a machine
     */
    static String hint(Pick pick, Aim aim, boolean machine) {
        Do next = use(pick, aim);
        if (pick.role() == ChestRole.MACHINE && aim.fixed() == null && (next == Do.TAG || next == Do.CHANGE)) {
            return !machine ? "hud.wrights.storage_hint_not_machine" : next == Do.TAG ? "hud.wrights.storage_hint_tag_machine" : "hud.wrights.storage_hint_change";
        }
        return hint(pick, aim);
    }

    /** The language key of the line that names the buttons for this state. Its one argument, where it has one, is the role or the chest. */
    static String hint(Pick pick, Aim aim) {
        boolean remove = attack(aim, true) == Do.REMOVE;
        if (aim.fixed() != null && aim.tagged() != null) {
            return use(pick, aim) == Do.SETTINGS ? "hud.wrights.storage_hint_fixed_settings" : "hud.wrights.storage_hint_fixed";
        }
        return switch (use(pick, aim)) {
            case TAG -> "hud.wrights.storage_hint_tag";
            case CHANGE -> "hud.wrights.storage_hint_change";
            case OPEN -> remove ? "hud.wrights.storage_hint_open_remove" : "hud.wrights.storage_hint_open";
            case SETTINGS -> "hud.wrights.storage_hint_settings";
            default -> "hud.wrights.storage_hint_pick";
        };
    }
}
