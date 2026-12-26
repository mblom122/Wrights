package com.wrights.logistics;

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
 */
public record ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
        ChestFilter filter, int priority, String name, boolean bound, ChestLabel label, @Nullable ChestFilter restRules, @Nullable ChestFilter restLines,
        @Nullable java.util.List<ResourceLocation> fuel) {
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
        restLines = restLines == null || restLines.wanted().isEmpty() ? null : restLines;
        fuel = fuel == null || fuel.equals(DEFAULT_FUEL) ? null : java.util.List.copyOf(fuel.size() > MAX_FUELS ? fuel.subList(0, MAX_FUELS) : fuel);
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
        return new ChestTag(pos, other, owner, port, role, filter, priority, name, bound, label, restRules, restLines, next);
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
        return new ChestTag(nextPos, nextOther, owner, port, role, filter, priority, name, bound, label, restRules, restLines, fuel);
    }

    /** The same tag in the net of another port, or with null in its owner's personal net. */
    public ChestTag withPort(@Nullable GlobalPos next) {
        return new ChestTag(pos, other, owner, next, role, filter, priority, name, bound, label, restRules, restLines, fuel);
    }

    public ChestTag withFilter(ChestFilter next) {
        return new ChestTag(pos, other, owner, port, role, next, priority, name, bound, label, restRules, restLines, fuel);
    }

    public ChestTag withPriority(int next) {
        return new ChestTag(pos, other, owner, port, role, filter, next, name, bound, label, restRules, restLines, fuel);
    }

    public ChestTag withName(String next) {
        return new ChestTag(pos, other, owner, port, role, filter, priority, next, bound, label, restRules, restLines, fuel);
    }

    public ChestTag withLabel(ChestLabel next) {
        return new ChestTag(pos, other, owner, port, role, filter, priority, name, bound, next, restRules, restLines, fuel);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        writePos(tag, "", pos);
        if (other != null) {
            tag.put("other", NbtUtils.writeBlockPos(other));
        }
        tag.putUUID("owner", owner);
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
        return tag;
    }

    /** Null when the entry is damaged or from a version with a role this one does not know. */
    public static ChestTag load(CompoundTag tag) {
        GlobalPos pos = readPos(tag, "");
        ChestRole role = ChestRole.byId(tag.getString("role"));
        if (pos == null || role == null) {
            return null;
        }
        return new ChestTag(pos,
                tag.contains("other") ? NbtUtils.readBlockPos(tag, "other").orElse(null) : null,
                tag.hasUUID("owner") ? tag.getUUID("owner") : NOBODY,
                readPos(tag, "port"),
                role,
                ChestFilter.load(tag.getCompound("filter")),
                tag.getInt("priority"),
                tag.getString("name"),
                tag.getBoolean("bound"),
                ChestLabel.load(tag),
                tag.contains("rest_rules") ? ChestFilter.load(tag.getCompound("rest_rules")) : null,
                tag.contains("rest_lines") ? ChestFilter.load(tag.getCompound("rest_lines")) : null,
                loadFuel(tag));
    }

    static net.minecraft.nbt.ListTag saveFuel(java.util.List<ResourceLocation> fuel) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        fuel.forEach(item -> list.add(net.minecraft.nbt.StringTag.valueOf(item.toString())));
        return list;
    }

    /** The fuel list in this data, or null when it holds none: then the usual fuels are used. */
    @Nullable
    static java.util.List<ResourceLocation> loadFuel(CompoundTag tag) {
        if (!tag.contains("fuel", net.minecraft.nbt.Tag.TAG_LIST)) {
            return null;
        }
        java.util.List<ResourceLocation> fuel = new java.util.ArrayList<>();
        for (net.minecraft.nbt.Tag entry : tag.getList("fuel", net.minecraft.nbt.Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(entry.getAsString());
            if (id != null && !fuel.contains(id)) {
                fuel.add(id);
            }
        }
        return fuel;
    }

    static void writePos(CompoundTag tag, String prefix, GlobalPos pos) {
        tag.putString(prefix + "dim", pos.dimension().location().toString());
        tag.put(prefix + "pos", NbtUtils.writeBlockPos(pos.pos()));
    }

    static GlobalPos readPos(CompoundTag tag, String prefix) {
        if (!tag.contains(prefix + "pos")) {
            return null;
        }
        BlockPos pos = NbtUtils.readBlockPos(tag, prefix + "pos").orElse(null);
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString(prefix + "dim"));
        if (pos == null || dimension == null) {
            return null;
        }
        return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), pos);
    }
}
