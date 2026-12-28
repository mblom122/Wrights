package com.wrights.client;

import javax.annotation.Nullable;

import com.wrights.logistics.ChestRole;
import com.wrights.logistics.SideClicks;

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
        /** Opens the settings of the tag. */
        SETTINGS,
        /** Makes a tag for the side looked at. */
        SIDE_NEW,
        /** Gives the tag of the picked role this side too. */
        SIDE_MORE,
        /** Takes one side off a tag that has more. */
        SIDE_LESS,
        /** Says that the block has as many tags as it can have. */
        SIDE_FULL,
        /** Says that Storage is for a whole block, and this one has tags for its sides. */
        WHOLE_ONLY,
        /** Says that wrights cannot feed this block. */
        NOT_MACHINE,
        /** Says which research the Machine role needs. */
        NEEDS_MACHINES,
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

    /**
     * All a click goes by: the container looked at, and what is known of its sides.
     *
     * @param side     the side looked at, or null for a container that is the same all round
     * @param machine  whether the block can be a machine
     * @param brews    a brewing stand, which is told of in words of its own
     * @param machines whether the player has researched the Machine role
     */
    record Spot(Aim aim, @Nullable StorageSides.Aim side, boolean machine, boolean brews, boolean machines) {
    }

    /**
     * What each button does now. The clicks do this and the hint says this, so the two cannot differ.
     *
     * @param useSide  the tag and the sides the right button is about, or null when it is about the whole block
     * @param backSide the same for the left button
     */
    record Plan(Do use, @Nullable SideClicks.Step useSide, Do back, @Nullable SideClicks.Step backSide) {
    }

    private StorageClicks() {
    }

    static Plan plan(Pick pick, Spot spot) {
        StorageSides.Aim side = spot.side();
        SideClicks.Step use = side == null ? null : side.use(pick.role());
        SideClicks.Step back = side == null || side.tags().isEmpty() ? null : side.attack(pick.role());
        return new Plan(use(pick, spot, use), use, back(spot, back), back);
    }

    private static Do use(Pick pick, Spot spot, @Nullable SideClicks.Step step) {
        if (step != null) {
            return step.what() == SideClicks.Do.HAS ? Do.SETTINGS
                    // The server asks for the research before anything else.
                    : pick.role() == ChestRole.MACHINE && !spot.machines() ? Do.NEEDS_MACHINES
                    : step.what() == SideClicks.Do.MORE ? Do.SIDE_MORE : step.what() == SideClicks.Do.FULL ? Do.SIDE_FULL : Do.SIDE_NEW;
        }
        if (spot.side() != null && spot.side().several() && pick.role() != null) {
            return pick.role() == ChestRole.MACHINE ? Do.NOT_MACHINE : Do.WHOLE_ONLY;
        }
        Do next = use(pick, spot.aim());
        if (next != Do.TAG && next != Do.CHANGE || spot.aim().fixed() != null) {
            return next;
        }
        if (pick.role() == ChestRole.MACHINE && !spot.machine()) {
            return Do.NOT_MACHINE;
        }
        return pick.role() == ChestRole.MACHINE && !spot.machines() ? Do.NEEDS_MACHINES : next;
    }

    private static Do back(Spot spot, @Nullable SideClicks.Step step) {
        return step == null ? attack(spot.aim(), true) : switch (step.what()) {
            case LESS -> Do.SIDE_LESS;
            case REMOVE -> Do.REMOVE;
            default -> Do.NOTHING;
        };
    }

    /** The line of the hint that says what the right button does, or why it does nothing. */
    static String useKey(Pick pick, Spot spot, Plan plan) {
        return switch (plan.use()) {
            case TAG -> pick.role() == ChestRole.MACHINE && spot.aim().fixed() == null ? "hud.wrights.storage_hint_tag_machine" : "hud.wrights.storage_hint_tag";
            case CHANGE -> "hud.wrights.storage_hint_change";
            case OPEN -> "hud.wrights.storage_hint_open";
            case SETTINGS -> "hud.wrights.storage_hint_settings";
            case SIDE_NEW -> "hud.wrights.side_hint_new";
            case SIDE_MORE -> "hud.wrights.side_hint_more";
            case SIDE_FULL -> "commands.wrights.storage.too_many_tags";
            case WHOLE_ONLY -> "hud.wrights.side_hint_storage";
            case NOT_MACHINE -> spot.brews() ? "hud.wrights.storage_hint_not_machine_brewing" : "hud.wrights.storage_hint_not_machine";
            case NEEDS_MACHINES -> "message.wrights.research_needed";
            default -> "hud.wrights.storage_hint_pick";
        };
    }

    /** The line that says what the left button does, or null when it does nothing. */
    @Nullable
    static String backKey(Plan plan) {
        return switch (plan.back()) {
            // The tag of a whole block has the number 0, and is the only one.
            case REMOVE -> plan.backSide() == null || plan.backSide().tag() == 0 ? "hud.wrights.storage_hint_remove" : "hud.wrights.side_hint_remove";
            case SIDE_LESS -> "hud.wrights.side_hint_less";
            default -> null;
        };
    }

    /** What a right-click does to the whole container: the settings of a tag, the contents of a chest of the mod's own or of one without a tag. */
    private static Do use(Pick pick, Aim aim) {
        if (aim.fixed() != null) {
            // One of the mod's own chests: its role cannot change, so there is nothing to set but a lost tag.
            if (aim.tagged() == null) {
                return Do.TAG;
            }
            return aim.opens() ? Do.OPEN : Do.SETTINGS;
        }
        if (aim.tagged() == null) {
            return pick.role() != null ? Do.TAG : aim.opens() ? Do.OPEN : Do.NOTHING;
        }
        return pick.role() == null || aim.tagged() == pick.role() ? Do.SETTINGS : Do.CHANGE;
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
}
