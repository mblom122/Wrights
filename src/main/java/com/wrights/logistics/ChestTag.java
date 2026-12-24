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
 */
public record ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
        ChestFilter filter, int priority, String name, boolean bound, ChestLabel label) {
    public static final UUID NOBODY = new UUID(0L, 0L);
    public static final int MAX_NAME = 32;

    public ChestTag {
        owner = owner == null ? NOBODY : owner;
        filter = filter == null ? ChestFilter.any() : filter;
        name = name == null ? "" : name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name;
        label = label == null ? ChestLabel.DEFAULT : label;
    }

    /** A tag with a plain label. */
    public ChestTag(GlobalPos pos, @Nullable BlockPos other, UUID owner, @Nullable GlobalPos port, ChestRole role,
            ChestFilter filter, int priority, String name, boolean bound) {
        this(pos, other, owner, port, role, filter, priority, name, bound, ChestLabel.DEFAULT);
    }

    public NetKey net() {
        return port != null ? NetKey.placed(port) : NetKey.personal(owner);
    }

    public boolean ownedBy(UUID player) {
        return owner.equals(NOBODY) || owner.equals(player);
    }

    public ChestTag at(GlobalPos nextPos, @Nullable BlockPos nextOther) {
        return new ChestTag(nextPos, nextOther, owner, port, role, filter, priority, name, bound, label);
    }

    public ChestTag withFilter(ChestFilter next) {
        return new ChestTag(pos, other, owner, port, role, next, priority, name, bound, label);
    }

    public ChestTag withPriority(int next) {
        return new ChestTag(pos, other, owner, port, role, filter, next, name, bound, label);
    }

    public ChestTag withName(String next) {
        return new ChestTag(pos, other, owner, port, role, filter, priority, next, bound, label);
    }

    public ChestTag withLabel(ChestLabel next) {
        return new ChestTag(pos, other, owner, port, role, filter, priority, name, bound, next);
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
                ChestLabel.load(tag));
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
