package com.wrights.logistics;

import com.wrights.platform.Nbt;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * One of the tags of a block that has a tag for some of its sides, or several tags: a furnace that is given ore from
 * above and coal from the side, and gives its ingots below. The block itself has one {@link ChestTag}, with these in it.
 *
 * @param id        its number on the block, from 1. It stays the same for as long as the tag is there. 0 stands for the tag of a whole block
 * @param sides     the sides it uses, one bit for each: see {@link #bit}
 * @param role      what is done through those sides. Never {@link ChestRole#STORAGE}: that is always the whole block
 * @param filter    the lines of a Request tag, the rules of a Machine tag, or what a Dump or Supply tag gives: see {@link ChestFilter#everything}
 * @param restRules the rules it had as a Dump or Supply tag, kept while its role is another; null when it had none
 * @param restLines the lines it had as a Request tag, kept while its role is another; null when it had none
 * @param fuel      as {@link ChestTag#fuel}
 */
public record SideTag(int id, int sides, ChestRole role, ChestFilter filter, @Nullable ChestFilter restRules, @Nullable ChestFilter restLines,
        @Nullable List<ResourceLocation> fuel) {
    /** The most tags one block has. */
    public static final int MOST = 8;
    public static final int ALL = 63;
    /** The four sides between the top and the bottom. */
    public static final int AROUND = bit(Direction.NORTH) | bit(Direction.SOUTH) | bit(Direction.WEST) | bit(Direction.EAST);

    public SideTag {
        sides &= ALL;
        filter = filter == null ? fresh(role) : filter;
        restRules = restRules == null || restRules.blank() ? null : restRules;
        restLines = restLines == null || restLines.blank() ? null : restLines;
        fuel = role != ChestRole.MACHINE || fuel == null || fuel.equals(ChestTag.DEFAULT_FUEL) ? null
                : List.copyOf(fuel.size() > ChestTag.MAX_FUELS ? fuel.subList(0, ChestTag.MAX_FUELS) : fuel);
    }

    /** A new tag with nothing told yet. */
    public SideTag(int id, int sides, ChestRole role) {
        this(id, sides, role, null, null, null, null);
    }

    /** The number a player knows one of a block's tags by: its place among them, from 1. 0 when it is not there. */
    public static int number(List<SideTag> tags, int id) {
        for (int i = 0; i < tags.size(); i++) {
            if (tags.get(i).id() == id) {
                return i + 1;
            }
        }
        return 0;
    }

    public static int bit(Direction side) {
        return 1 << side.get3DDataValue();
    }

    public boolean on(Direction side) {
        return (sides & bit(side)) != 0;
    }

    public boolean everySide() {
        return sides == ALL;
    }

    /** Whether things are put into the block through its sides; else they are taken out. A Machine tag does both. */
    public boolean brings() {
        return role == ChestRole.REQUEST || role == ChestRole.MACHINE;
    }

    private static ChestFilter fresh(ChestRole role) {
        return role == ChestRole.REQUEST ? ChestFilter.request(java.util.Map.of()) : ChestFilter.rules(List.of());
    }

    /** The tag of a whole block as one of several, on all its sides. */
    static SideTag of(ChestTag whole, int id) {
        // A whole Supply chest can have kept the rules it had as a Storage chest. They are about what goes in, and only a tag
        // for its sides, which nothing is put into, makes them what it gives.
        ChestFilter filter = !whole.gives() ? whole.filter() : whole.out() != null ? whole.out() : id != 0 && whole.filter().locked() ? whole.filter() : null;
        return new SideTag(id, ALL, whole.role(), filter, whole.restRules(), whole.restLines(), whole.fuel());
    }

    public SideTag withSides(int next) {
        return new SideTag(id, next, role, filter, restRules, restLines, fuel);
    }

    /** The same tag with another role. What it was told as another one is kept, and in use again when that role comes back. */
    public SideTag withRole(ChestRole next) {
        if (next == role) {
            return this;
        }
        ChestFilter lines = role == ChestRole.REQUEST ? filter : restLines;
        ChestFilter rules = role == ChestRole.DUMP || role == ChestRole.SUPPLY ? filter : restRules;
        return switch (next) {
            case REQUEST -> new SideTag(id, sides, next, lines, rules, null, null);
            // What a machine is fed is a list of its own, and starts empty.
            case MACHINE -> new SideTag(id, sides, next, null, rules, lines, null);
            default -> new SideTag(id, sides, next, rules, null, lines, null);
        };
    }

    /** Whether a Dump or Supply tag gives this: see {@link ChestFilter#gives}. */
    public boolean gives(ItemStack stack) {
        return filter.gives(stack);
    }

    /** How many of what this stack is a Dump or Supply tag leaves where they are, and by which of its rules: null when it leaves none. */
    @Nullable
    SideAccess.Leave leaves(ItemStack stack) {
        if (filter.everything()) {
            // So many of each kind, for no line names them together.
            return filter.taking().leave() <= 0 ? null : new SideAccess.Leave(stack.getItem(), filter.taking().leave());
        }
        ChestFilter.Rule rule = filter.amounts().isEmpty() ? null : filter.rule(stack);
        int count = rule == null ? 0 : filter.amount(rule.tag(), rule.id());
        return count <= 0 ? null : new SideAccess.Leave(rule, count);
    }

    /** Whether the player has told it anything that would be lost with it. */
    public boolean told() {
        return !filter.blank() || restRules != null || restLines != null || fuel != null;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", id);
        tag.putInt("sides", sides);
        tag.putString("role", role.id());
        tag.put("filter", filter.save());
        if (restRules != null) {
            tag.put("rest_rules", restRules.save());
        }
        if (restLines != null) {
            tag.put("rest_lines", restLines.save());
        }
        if (fuel != null) {
            tag.put("fuel", ChestTag.saveFuel(fuel));
        }
        return tag;
    }

    /** Null when the entry is damaged or has a role that is not for sides. */
    @Nullable
    static SideTag load(CompoundTag tag) {
        ChestRole role = ChestRole.byId(Nbt.getString(tag, "role"));
        int sides = Nbt.getInt(tag, "sides") & ALL;
        if (role == null || role == ChestRole.STORAGE || sides == 0 || Nbt.getInt(tag, "id") <= 0) {
            return null;
        }
        // An empty list of lines is saved as an empty picked filter, which is what it is.
        return new SideTag(Nbt.getInt(tag, "id"), sides, role, ChestFilter.load(Nbt.getCompound(tag, "filter")), tag.contains("rest_rules") ? ChestFilter.load(Nbt.getCompound(tag, "rest_rules")) : null,
                tag.contains("rest_lines") ? ChestFilter.load(Nbt.getCompound(tag, "rest_lines")) : null, ChestTag.loadFuel(tag));
    }
}
