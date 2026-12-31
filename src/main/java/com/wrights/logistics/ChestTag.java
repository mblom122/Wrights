package com.wrights.logistics;

import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * A chest's tag. It is kept with the world and not on the chest, so any block that holds items can have one.
 *
 * @param pos      where the chest is. For a double chest this is always the same half, see {@link ChestSpots}
 * @param other    the second half of a double chest, as last seen
 * @param owner    the player who tagged it. {@link #NOBODY} for a chest taken over from a port without an owner
 * @param port     the placed port whose net the chest is in, or null for the owner's personal net
 * @param priority higher is filled first among chests that are otherwise equal
 * @param bound    this tag was made from the old bound chest and follows that binding
 * @param label    how the name is shown on the plate on the chest's front
 * @param restRules the filter the chest had as a Storage or Supply chest, kept while its role is another; null when it had none
 * @param fuel     the items a machine is given as fuel, in the order they are tried; null for the usual ones, {@link #DEFAULT_FUEL}
 * @param restLines the lines the chest had as a Request chest, kept while its role is another; null when it had none
 * @param parts    the block's tags when they are for some of its sides, or several: then the role is {@link ChestRole#MACHINE} with nothing named
 *                 to feed, so that whatever only knows chests leaves the block alone. Empty for a block with one tag for all of it
 * @param out      what a whole Dump or Supply chest gives, as {@link SideTag#filter} says it for some sides, kept while its role is another.
 *                 Null for all of it, right away. Apart from {@code filter}, which in a Supply chest is about what a route may put in
 */
public record ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
        ChestFilter filter, int priority, String name, boolean bound, ChestLabel label, @Nullable ChestFilter restRules, @Nullable ChestFilter restLines,
        @Nullable java.util.List<ResourceLocation> fuel, java.util.List<SideTag> parts, @Nullable ChestFilter out) {
    /** What a machine burns when the player has marked nothing else. */
    public static final java.util.List<ResourceLocation> DEFAULT_FUEL = java.util.List.of(ResourceLocation.parse("minecraft:coal"), ResourceLocation.parse("minecraft:charcoal"));
    public static final int MAX_FUELS = 16;
    public static final UUID NOBODY = new UUID(0L, 0L);
    public static final int MAX_NAME = 32;

    public ChestTag {
        owner = owner == null ? NOBODY : owner;
        filter = filter == null ? ChestFilter.any() : filter;
        name = name == null ? "" : name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name;
        label = label == null ? ChestLabel.DEFAULT : label;
        // Nothing worth keeping is kept as nothing, so that two tags that act the same are the same.
        restRules = restRules == null || !restRules.locked() || !restRules.wanted().isEmpty() ? null : restRules;
        restLines = restLines == null || restLines.blank() ? null : restLines;
        fuel = fuel == null || fuel.equals(DEFAULT_FUEL) ? null : java.util.List.copyOf(fuel.size() > MAX_FUELS ? fuel.subList(0, MAX_FUELS) : fuel);
        parts = java.util.List.copyOf(parts.size() > SideTag.MOST ? parts.subList(0, SideTag.MOST) : parts);
        out = out == null || out.blank() ? null : out;
    }

    /** A tag of a block that gives all it has, if it gives anything. */
    public ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
            ChestFilter filter, int priority, String name, boolean bound, ChestLabel label, @Nullable ChestFilter restRules, @Nullable ChestFilter restLines,
            @Nullable java.util.List<ResourceLocation> fuel, java.util.List<SideTag> parts) {
        this(pos, other, owner, port, role, filter, priority, name, bound, label, restRules, restLines, fuel, parts, null);
    }

    /** Whether things are only taken out of the whole block. */
    public boolean gives() {
        return !sided() && (role == ChestRole.DUMP || role == ChestRole.SUPPLY);
    }

    public ChestTag withOut(@Nullable ChestFilter next) {
        return new ChestTag(pos, other, owner, port, role, filter, priority, name, bound, label, restRules, restLines, fuel, parts, next);
    }

    /** A tag for a whole block. */
    public ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
            ChestFilter filter, int priority, String name, boolean bound, ChestLabel label, @Nullable ChestFilter restRules, @Nullable ChestFilter restLines,
            @Nullable java.util.List<ResourceLocation> fuel) {
        this(pos, other, owner, port, role, filter, priority, name, bound, label, restRules, restLines, fuel, java.util.List.of());
    }

    /** Whether the block has tags for its sides, and not one for all of it. */
    public boolean sided() {
        return !parts.isEmpty();
    }

    /** The tags of the block: those for its sides, or the one for all of it with the number 0. */
    public java.util.List<SideTag> tags() {
        return sided() ? parts : java.util.List.of(SideTag.of(this, 0));
    }

    @Nullable
    public SideTag part(int id) {
        return parts.stream().filter(part -> part.id() == id).findFirst().orElse(null);
    }

    /** One of the block's tags as a tag of its own, for what works with one role at a time. Its filter is what the tag is told: of a whole Dump or Supply chest what it gives. */
    public ChestTag view(SideTag part) {
        return part.id() == 0 ? gives() ? withFilter(part.filter()) : this : new ChestTag(pos, other, owner, port, part.role(), part.filter(), priority, name, bound, label, part.restRules(), part.restLines(), part.fuel());
    }

    /**
     * The block with these tags for its sides. One Machine tag on every side is the tag of a whole machine, as it always was.
     *
     * @param next never empty: a block without tags has no {@link ChestTag}
     */
    public ChestTag withParts(java.util.List<SideTag> next) {
        SideTag only = next.size() == 1 ? next.getFirst() : null;
        if (only != null && only.role() == ChestRole.MACHINE && only.everySide()) {
            return new ChestTag(pos, other, owner, port, ChestRole.MACHINE, only.filter(), priority, name, bound, label, only.restRules(), only.restLines(), only.fuel());
        }
        return new ChestTag(pos, other, owner, port, ChestRole.MACHINE, ChestFilter.rules(java.util.List.of()), priority, name, bound, label, null, null, null, next);
    }

    /** Changes what one of the block's tags was told, or the tag of the whole block for the number 0. Null when there is no such tag. */
    @Nullable
    public ChestTag edit(int id, java.util.function.UnaryOperator<ChestTag> change) {
        if (id == 0) {
            return sided() ? null : gives() ? withOut(change.apply(view(tags().getFirst())).filter()) : change.apply(this);
        }
        SideTag part = part(id);
        if (part == null) {
            return null;
        }
        ChestTag next = change.apply(view(part));
        SideTag told = new SideTag(id, part.sides(), part.role(), next.filter(), next.restRules(), next.restLines(), next.fuel());
        return withParts(parts.stream().map(each -> each.id() == id ? told : each).toList());
    }

    /** A tag of a chest: nothing marked as fuel. */
    public ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
            ChestFilter filter, int priority, String name, boolean bound, ChestLabel label, @Nullable ChestFilter restRules, @Nullable ChestFilter restLines) {
        this(pos, other, owner, port, role, filter, priority, name, bound, label, restRules, restLines, null);
    }

    /** The items a machine is given as fuel, in the order they are tried. */
    public java.util.List<ResourceLocation> fuels() {
        return fuel == null ? DEFAULT_FUEL : fuel;
    }

    public ChestTag withFuel(@Nullable java.util.List<ResourceLocation> next) {
        return new ChestTag(pos, other, owner, port, role, filter, priority, name, bound, label, restRules, restLines, next, parts, out);
    }

    /** Whether a machine with this tag is fed anything: the player has named what goes in. */
    public boolean feeds() {
        return role == ChestRole.MACHINE && filter.ruled() && !filter.rules().isEmpty();
    }

    /** A tag with nothing kept from other roles. */
    public ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
            ChestFilter filter, int priority, String name, boolean bound, ChestLabel label) {
        this(pos, other, owner, port, role, filter, priority, name, bound, label, null, null, null);
    }

    /**
     * What a chest is told under a role: the filter in use, and what is kept unused for the roles it is not.
     */
    public record Settings(ChestFilter filter, @Nullable ChestFilter restRules, @Nullable ChestFilter restLines) {
    }

    /**
     * What a chest is told once its role is {@code role}. A change of role never destroys anything: the rules of a
     * Storage or Supply chest and the lines of a Request chest stay with the tag while the role has no use for
     * them, and are in use again when the role comes back. Only taking the tag away drops them.
     *
     * @param old   the tag the chest has now, or null when it has none
     * @param given a filter to use from now on, or null to keep what the chest has. Lines for a Request chest, a
     *              filter for a Storage or Supply chest; one of the other kind is not for this role and changes nothing
     */
    public static Settings settings(@Nullable ChestTag old, ChestRole role, @Nullable ChestFilter given) {
        ChestFilter rules = old == null ? null : old.role() == ChestRole.STORAGE || old.role() == ChestRole.SUPPLY ? old.filter() : old.restRules();
        ChestFilter lines = old == null ? null : old.role() == ChestRole.REQUEST ? old.filter() : old.restLines();
        if (given != null && role == ChestRole.REQUEST) {
            lines = ChestFilter.request(given.wanted());
        } else if (given != null && (role == ChestRole.STORAGE || role == ChestRole.SUPPLY) && given.wanted().isEmpty()) {
            rules = given;
        }
        return switch (role) {
            case REQUEST -> new Settings(lines == null ? ChestFilter.request(java.util.Map.of()) : ChestFilter.request(lines.wanted()), rules, null);
            // What a machine is fed is its own list, apart from what the block would keep as a chest: it starts
            // empty, so that a machine is fed nothing before the player has named something.
            case MACHINE -> new Settings(given != null && given.ruled() ? given
                    : old != null && old.role() == ChestRole.MACHINE && old.filter().ruled() ? old.filter() : ChestFilter.rules(java.util.List.of()), rules, lines);
            case STORAGE, SUPPLY -> new Settings(rules == null || !rules.wanted().isEmpty() ? ChestFilter.any() : rules, null, lines);
            case DUMP -> new Settings(ChestFilter.any(), rules, lines);
        };
    }

    /** A tag with a plain label. */
    public ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
            ChestFilter filter, int priority, String name, boolean bound) {
        this(pos, other, owner, port, role, filter, priority, name, bound, ChestLabel.DEFAULT);
    }

    public NetKey net() {
        return port != null ? NetKey.placed(port) : NetKey.personal(owner);
    }

    /** Whether the chest stands there, by either half of a double chest. */
    public boolean standsAt(GlobalPos at) {
        return at.dimension().equals(pos.dimension()) && (at.pos().equals(pos.pos()) || at.pos().equals(other));
    }

    public boolean ownedBy(UUID player) {
        return owner.equals(NOBODY) || owner.equals(player);
    }

    public ChestTag at(GlobalPos nextPos, @Nullable BlockPos nextOther) {
        return new ChestTag(nextPos, nextOther, owner, port, role, filter, priority, name, bound, label, restRules, restLines, fuel, parts, out);
    }

    /** The same tag in the net of another port, or with null in its owner's personal net. */
    public ChestTag withPort(@Nullable GlobalPos next) {
        return new ChestTag(pos, other, owner, next, role, filter, priority, name, bound, label, restRules, restLines, fuel, parts, out);
    }

    public ChestTag withFilter(ChestFilter next) {
        return new ChestTag(pos, other, owner, port, role, next, priority, name, bound, label, restRules, restLines, fuel, parts, out);
    }

    public ChestTag withPriority(int next) {
        return new ChestTag(pos, other, owner, port, role, filter, next, name, bound, label, restRules, restLines, fuel, parts, out);
    }

    public ChestTag withName(String next) {
        return new ChestTag(pos, other, owner, port, role, filter, priority, next, bound, label, restRules, restLines, fuel, parts, out);
    }

    public ChestTag withLabel(ChestLabel next) {
        return new ChestTag(pos, other, owner, port, role, filter, priority, name, bound, next, restRules, restLines, fuel, parts, out);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        writePos(tag, "", pos);
        if (other != null) {
            tag.put("other", Nbt.writeBlockPos(other));
        }
        Nbt.putUUID(tag, "owner", owner);
        if (port != null) {
            writePos(tag, "port", port);
        }
        tag.putString("role", role.id());
        tag.put("filter", filter.save());
        tag.putInt("priority", priority);
        if (!name.isEmpty()) {
            tag.putString("name", name);
        }
        if (bound) {
            tag.putBoolean("bound", true);
        }
        label.save(tag);
        // Written only when there is something kept, so that a tag without reads as it always did.
        if (restRules != null) {
            tag.put("rest_rules", restRules.save());
        }
        if (restLines != null) {
            tag.put("rest_lines", restLines.save());
        }
        if (fuel != null) {
            tag.put("fuel", saveFuel(fuel));
        }
        if (sided()) {
            tag.put("parts", saveParts(parts));
        }
        if (out != null) {
            tag.put("out", out.save());
        }
        return tag;
    }

    /** Null when the entry is damaged or from a version with a role this one does not know. */
    public static ChestTag load(CompoundTag tag) {
        GlobalPos pos = readPos(tag, "");
        ChestRole role = ChestRole.byId(Nbt.getString(tag, "role"));
        if (pos == null || role == null) {
            return null;
        }
        return new ChestTag(pos,
                tag.contains("other") ? Nbt.readBlockPos(tag, "other").orElse(null) : null,
                Nbt.hasUUID(tag, "owner") ? Nbt.getUUID(tag, "owner") : NOBODY,
                readPos(tag, "port"),
                role,
                ChestFilter.load(Nbt.getCompound(tag, "filter")),
                Nbt.getInt(tag, "priority"),
                Nbt.getString(tag, "name"),
                Nbt.getBoolean(tag, "bound"),
                ChestLabel.load(tag),
                tag.contains("rest_rules") ? ChestFilter.load(Nbt.getCompound(tag, "rest_rules")) : null,
                tag.contains("rest_lines") ? ChestFilter.load(Nbt.getCompound(tag, "rest_lines")) : null,
                loadFuel(tag), loadParts(tag), loadOut(tag));
    }

    /** What a whole Dump or Supply chest gives, or null in data from before it could be chosen: then all of it. */
    @Nullable
    static ChestFilter loadOut(CompoundTag tag) {
        return Nbt.contains(tag, "out", net.minecraft.nbt.Tag.TAG_COMPOUND) ? ChestFilter.load(Nbt.getCompound(tag, "out")) : null;
    }

    static net.minecraft.nbt.ListTag saveParts(java.util.List<SideTag> parts) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        parts.forEach(part -> list.add(part.save()));
        return list;
    }

    /** The tags for the block's sides in this data. None in data from before there were any. */
    static java.util.List<SideTag> loadParts(CompoundTag tag) {
        java.util.List<SideTag> parts = new java.util.ArrayList<>();
        for (net.minecraft.nbt.Tag entry : Nbt.getList(tag, "parts", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            SideTag part = SideTag.load((CompoundTag) entry);
            if (part != null && parts.stream().noneMatch(other -> other.id() == part.id())) {
                parts.add(part);
            }
        }
        return parts;
    }

    static net.minecraft.nbt.ListTag saveFuel(java.util.List<ResourceLocation> fuel) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        fuel.forEach(item -> list.add(net.minecraft.nbt.StringTag.valueOf(item.toString())));
        return list;
    }

    /** The fuel list in this data, or null when it holds none: then the usual fuels are used. */
    @Nullable
    static java.util.List<ResourceLocation> loadFuel(CompoundTag tag) {
        if (!Nbt.contains(tag, "fuel", net.minecraft.nbt.Tag.TAG_LIST)) {
            return null;
        }
        java.util.List<ResourceLocation> fuel = new java.util.ArrayList<>();
        for (net.minecraft.nbt.Tag entry : Nbt.getList(tag, "fuel", net.minecraft.nbt.Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(entry.getAsString());
            if (id != null && !fuel.contains(id)) {
                fuel.add(id);
            }
        }
        return fuel;
    }

    static void writePos(CompoundTag tag, String prefix, GlobalPos pos) {
        tag.putString(prefix + "dim", Ids.of(pos.dimension()).toString());
        tag.put(prefix + "pos", Nbt.writeBlockPos(pos.pos()));
    }

    static GlobalPos readPos(CompoundTag tag, String prefix) {
        if (!tag.contains(prefix + "pos")) {
            return null;
        }
        BlockPos pos = Nbt.readBlockPos(tag, prefix + "pos").orElse(null);
        ResourceLocation dimension = ResourceLocation.tryParse(Nbt.getString(tag, prefix + "dim"));
        if (pos == null || dimension == null) {
            return null;
        }
        return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), pos);
    }
}
