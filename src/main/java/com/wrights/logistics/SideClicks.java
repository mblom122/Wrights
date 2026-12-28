package com.wrights.logistics;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;

/**
 * Which tag a click with the Storage tool means, on a block with sides. The same rules answer the click on the server
 * and tell the player beforehand what it will do. Nothing here looks at the world, so all of it can be tested.
 * <p>
 * A right-click is about the picked role: it gives that tag the side that is clicked, or makes the tag. A left-click takes
 * the side away again: from the tag of the picked role when it has the side, else from the tag that is there.
 */
public final class SideClicks {
    public enum Do {
        /** A new tag, on the sides given. */
        NEW,
        /** The tag gets one side more. */
        MORE,
        /** The tag has the side already: the click opens the block or the tag's settings. */
        HAS,
        /** The tag loses the side and keeps others. */
        LESS,
        /** The tag is taken away: it was its last side, or it was on all of them. */
        REMOVE,
        /** The block has as many tags as it can have. */
        FULL,
        /** A left-click where no tag is. */
        NOTHING
    }

    /**
     * @param tag   the number of the tag it is about; 0 for the tag of a whole block, or a new one
     * @param sides the side or sides it is about
     */
    public record Step(Do what, int tag, int sides) {
    }

    private SideClicks() {
    }

    /**
     * The sides a click is for. What comes out of a furnace or another known machine comes out below, so there a Dump or
     * Supply tag is for the bottom wherever the machine is clicked: the bottom of one that stands on the floor cannot be.
     * And a side where nothing goes in or out stands for the whole block.
     *
     * @param machine a machine that wrights know: fed from above, and emptied below
     * @param open    whether anything goes in or out at the side that is clicked
     */
    public static int sides(ChestRole role, Direction clicked, boolean machine, boolean open) {
        if (machine && (role == ChestRole.DUMP || role == ChestRole.SUPPLY)) {
            return SideTag.bit(Direction.DOWN);
        }
        return open ? SideTag.bit(clicked) : SideTag.ALL;
    }

    /**
     * The side a new rule starts on when the player has not clicked one, so that a rule for ore, one for coal and one for what
     * comes out land where a furnace has them: what puts in starts at the top and goes on around, with the front last, and what
     * takes out starts at the bottom. A side with a rule already is passed over while there is another.
     *
     * @param front the side the block's face is on, or null
     * @param open  whether anything goes in or out at a side
     */
    public static Direction start(List<SideTag> rules, ChestRole role, @Nullable Direction front, java.util.function.Predicate<Direction> open) {
        List<Direction> order = new java.util.ArrayList<>(List.of(Direction.UP));
        Direction.Plane.HORIZONTAL.stream().filter(side -> side != front).forEach(order::add);
        if (front != null) {
            order.add(front);
        }
        order.add(role == ChestRole.DUMP || role == ChestRole.SUPPLY ? 0 : order.size(), Direction.DOWN);
        return order.stream().filter(open).filter(side -> rules.stream().noneMatch(rule -> rule.on(side))).findFirst()
                .orElseGet(() -> order.stream().filter(open).findFirst().orElse(order.getFirst()));
    }

    /** The sides after a click on one of them in a picture of the block: from all sides to only that one, and after that one more or one less. Can be 0. */
    public static int pick(int sides, Direction clicked) {
        return (sides & SideTag.ALL) == SideTag.ALL ? SideTag.bit(clicked) : (sides ^ SideTag.bit(clicked)) & SideTag.ALL;
    }

    /** What a right-click with a role picked does. Not asked for Storage, which is always the whole block. */
    public static Step use(List<SideTag> tags, ChestRole role, Direction clicked, boolean machine, boolean open) {
        int sides = sides(role, clicked, machine, open);
        SideTag own = null;
        for (SideTag tag : tags) {
            if (tag.role() == role) {
                if ((tag.sides() & sides) == sides) {
                    return new Step(Do.HAS, tag.id(), sides);
                }
                // Of several with the same role, the one that was made last.
                own = tag;
            }
        }
        if (own != null) {
            return new Step(Do.MORE, own.id(), sides);
        }
        if (tags.stream().filter(tag -> tag.role() != ChestRole.STORAGE).count() >= SideTag.MOST) {
            return new Step(Do.FULL, 0, 0);
        }
        // A machine is tagged with one click: it knows its sides itself.
        return new Step(Do.NEW, 0, role == ChestRole.MACHINE ? SideTag.ALL : sides);
    }

    /** What a left-click does. {@code role} is null when no role is picked. */
    public static Step attack(List<SideTag> tags, @Nullable ChestRole role, Direction clicked, boolean machine, boolean open) {
        SideTag found = null;
        int sides = role == null ? 0 : sides(role, clicked, machine, open);
        for (SideTag tag : tags) {
            found = tag.role() == role && (tag.sides() & sides) != 0 ? tag : found;
        }
        if (found == null) {
            sides = SideTag.bit(clicked);
            for (SideTag tag : tags) {
                found = tag.on(clicked) ? tag : found;
            }
        }
        if (found == null) {
            return new Step(Do.NOTHING, 0, 0);
        }
        boolean whole = found.everySide() || (found.sides() & ~sides) == 0;
        return new Step(whole ? Do.REMOVE : Do.LESS, found.id(), whole ? found.sides() : sides);
    }
}
