package com.wrights.logistics;

import com.wrights.platform.Nbt;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;

/**
 * A placed port's digital storage network as a member of its storage net: it takes part as one more Storage chest.
 * The network itself is the one the port's owner bound with the controller; this only says whether hauling uses it.
 *
 * @param owner    the player who switched it on. A port that changes hands starts switched off again
 * @param on       off until the owner switches it on
 * @param filter   what it takes from dump chests
 * @param priority higher is filled first among storage that is otherwise equal. The lowest by default, so chests come first
 */
public record DigitalMember(@Nullable UUID owner, boolean on, ChestFilter filter, int priority) {
    public static final int LOWEST = -99;
    public static final int HIGHEST = 99;
    public static final DigitalMember OFF = new DigitalMember(null, false, ChestFilter.any(), LOWEST);

    public DigitalMember {
        filter = filter == null ? ChestFilter.any() : filter;
        priority = Math.clamp(priority, LOWEST, HIGHEST);
    }

    /** True when {@code player} has it switched on. */
    public boolean onFor(@Nullable UUID player) {
        return on && owner != null && owner.equals(player);
    }

    /** As {@code player} sees it: their own setting, or the one a new owner starts with. */
    public DigitalMember of(UUID player) {
        return player.equals(owner) ? this : OFF;
    }

    public DigitalMember switched(UUID player, boolean next) {
        DigitalMember mine = of(player);
        return new DigitalMember(player, next, mine.filter, mine.priority);
    }

    public DigitalMember withPriority(UUID player, int next) {
        DigitalMember mine = of(player);
        return new DigitalMember(player, mine.on, mine.filter, next);
    }

    public DigitalMember withFilter(UUID player, ChestFilter next) {
        DigitalMember mine = of(player);
        return new DigitalMember(player, mine.on, next, mine.priority);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (owner != null) {
            Nbt.putUUID(tag, "owner", owner);
        }
        tag.putBoolean("on", on);
        tag.put("filter", filter.save());
        tag.putInt("priority", priority);
        return tag;
    }

    public static DigitalMember load(CompoundTag tag) {
        return new DigitalMember(Nbt.hasUUID(tag, "owner") ? Nbt.getUUID(tag, "owner") : null, Nbt.getBoolean(tag, "on"),
                ChestFilter.load(Nbt.getCompound(tag, "filter")), tag.contains("priority") ? Nbt.getInt(tag, "priority") : LOWEST);
    }
}
