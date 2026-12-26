package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.crew.CrewChoice;

/**
 * One order the player wrote: carry this from here to there. Both ends are tagged chests, and what their own rules say
 * still holds. {@link HaulRoutes} decides what there is to carry for it.
 *
 * @param from  the chest it is taken from, or null for any Storage chest, the highest priority first
 * @param what  the items and item tags it carries, or nothing for everything
 * @param count the number for {@link Much#KEEP} and {@link Much#LEAVE}
 * @param most  how many wrights may carry for it at a time, or 0 for as many as there are
 * @param home  the port whose network the ends were in, to list it under when they are gone
 */
public record HaulRoute(UUID id, UUID owner, String name, @Nullable GlobalPos from, GlobalPos to, List<ChestFilter.Rule> what, Much much, int count,
        CrewChoice who, int most, boolean paused, GlobalPos home) {
    /** How much is carried. */
    public enum Much {
        /** Until so many are there. */
        KEEP,
        /** All there is. */
        ALL,
        /** While more than half the slots of the chest it comes from are in use. */
        HALF,
        /** All but so many. */
        LEAVE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether it goes by {@link HaulRoute#count}. */
        public boolean counts() {
            return this == KEEP || this == LEAVE;
        }

        public static Much at(int index) {
            return index >= 0 && index < values().length ? values()[index] : KEEP;
        }
    }

    public static final int MAX_WHAT = 9;
    public static final int MAX_COUNT = 1_000_000;
    public static final int MAX_MOST = 64;

    public HaulRoute {
        name = name == null ? "" : name.length() > ChestTag.MAX_NAME ? name.substring(0, ChestTag.MAX_NAME) : name;
        what = List.copyOf(what.size() > MAX_WHAT ? what.subList(0, MAX_WHAT) : what);
        count = Math.clamp(count, 1, MAX_COUNT);
        who = who == null ? CrewChoice.EVERYONE : who;
        most = Math.clamp(most, 0, MAX_MOST);
    }

    public boolean everything() {
        return what.isEmpty();
    }

    /** Whether it carries this item. */
    public boolean carries(Item item) {
        if (what.isEmpty()) {
            return true;
        }
        for (ChestFilter.Rule rule : what) {
            if (names(rule, item)) {
                return true;
            }
        }
        return false;
    }

    /** Whether that line names the item, itself or by an item tag. */
    static boolean names(ChestFilter.Rule rule, Item item) {
        return rule.tag() ? new ItemStack(item).is(TagKey.create(Registries.ITEM, rule.id())) : BuiltInRegistries.ITEM.getKey(item).equals(rule.id());
    }

    public HaulRoute withPaused(boolean next) {
        return new HaulRoute(id, owner, name, from, to, what, much, count, who, most, next, home);
    }

    /** The same route when a chest it goes by now stands somewhere else. */
    HaulRoute moved(GlobalPos old, GlobalPos now) {
        return !old.equals(from) && !old.equals(to) ? this
                : new HaulRoute(id, owner, name, old.equals(from) ? now : from, old.equals(to) ? now : to, what, much, count, who, most, paused, home);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putUUID("owner", owner);
        tag.putString("name", name);
        if (from != null) {
            ChestTag.writePos(tag, "from", from);
        }
        ChestTag.writePos(tag, "to", to);
        ChestTag.writePos(tag, "home", home);
        tag.put("what", ChestFilter.rules(what).save());
        tag.putString("much", much.id());
        tag.putInt("count", count);
        tag.put("who", who.save());
        tag.putInt("most", most);
        tag.putBoolean("paused", paused);
        return tag;
    }

    /** Null when the entry is damaged. */
    @Nullable
    static HaulRoute load(CompoundTag tag) {
        GlobalPos to = ChestTag.readPos(tag, "to");
        GlobalPos home = ChestTag.readPos(tag, "home");
        if (!tag.hasUUID("id") || !tag.hasUUID("owner") || to == null || home == null) {
            return null;
        }
        Much much = Much.KEEP;
        for (Much each : Much.values()) {
            much = each.id().equals(tag.getString("much")) ? each : much;
        }
        return new HaulRoute(tag.getUUID("id"), tag.getUUID("owner"), tag.getString("name"), ChestTag.readPos(tag, "from"), to,
                new ArrayList<>(ChestFilter.load(tag.getCompound("what")).rules()), much, tag.getInt("count"), CrewChoice.load(tag.getCompound("who")),
                tag.getInt("most"), tag.getBoolean("paused"), home);
    }
}
