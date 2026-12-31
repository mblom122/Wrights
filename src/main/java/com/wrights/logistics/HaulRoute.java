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
import com.wrights.platform.Nbt;

/**
 * One order the player wrote: carry this from here to there. Both ends are tagged chests, and what their own rules say
 * still holds. {@link HaulRoutes} decides what there is to carry for it.
 *
 * @param sources the blocks it is taken from, tried in this order, or none for any Storage chest, the highest priority first
 * @param targets the blocks it goes to, filled in this order
 * @param what  the items and item tags it carries, or nothing for everything
 * @param count the number for {@link Much#KEEP} and {@link Much#LEAVE}
 * @param most  how many wrights may carry for it at a time, or 0 for as many as there are
 * @param home  the port whose network the ends were in, to list it under when they are gone
 */
public record HaulRoute(UUID id, UUID owner, String name, List<End> sources, List<End> targets, List<ChestFilter.Rule> what, Much much, int count,
        CrewChoice who, int most, boolean paused, GlobalPos home) {
    /**
     * A block a route goes by.
     *
     * @param sides the sides it uses, one bit for each: see {@link SideTag#bit}. With all of them the block's own tags see to what they
     *              name, and for the rest each side is tried: see {@link HaulRoutes#into}
     */
    public record End(GlobalPos pos, int sides) {
        public End {
            sides = (sides & SideTag.ALL) == 0 ? SideTag.ALL : sides & SideTag.ALL;
        }

        public End(GlobalPos pos) {
            this(pos, SideTag.ALL);
        }

        /** The player has chosen some of the sides: things go straight through those. */
        public boolean chosen() {
            return sides != SideTag.ALL;
        }
    }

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
    /** The most blocks on either end. */
    public static final int MAX_ENDS = 8;

    public HaulRoute {
        name = name == null ? "" : name.length() > ChestTag.MAX_NAME ? name.substring(0, ChestTag.MAX_NAME) : name;
        sources = List.copyOf(sources.size() > MAX_ENDS ? sources.subList(0, MAX_ENDS) : sources);
        targets = List.copyOf(targets.size() > MAX_ENDS ? targets.subList(0, MAX_ENDS) : targets);
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("A route goes somewhere");
        }
        what = List.copyOf(what.size() > MAX_WHAT ? what.subList(0, MAX_WHAT) : what);
        count = Math.clamp(count, 1, MAX_COUNT);
        who = who == null ? CrewChoice.EVERYONE : who;
        most = Math.clamp(most, 0, MAX_MOST);
    }

    /** A route from one block, or with null from any Storage chest, to one block, by whatever sides their tags say. */
    public HaulRoute(UUID id, UUID owner, String name, @Nullable GlobalPos from, GlobalPos to, List<ChestFilter.Rule> what, Much much, int count,
            CrewChoice who, int most, boolean paused, GlobalPos home) {
        this(id, owner, name, from == null ? List.of() : List.of(new End(from)), List.of(new End(to)), what, much, count, who, most, paused, home);
    }

    /** The first block it is taken from, or null for any Storage chest. The only one, for one of the {@link #legs}. */
    @Nullable
    public GlobalPos from() {
        return sources.isEmpty() ? null : sources.getFirst().pos();
    }

    /** The first block it goes to. The only one, for one of the {@link #legs}. */
    public GlobalPos to() {
        return targets.getFirst().pos();
    }

    /**
     * The route as routes from one block to one block, in the order they are tried: the first target is filled from every
     * source before the next one is. All of them have the id of the route.
     */
    public List<HaulRoute> legs() {
        if (sources.size() <= 1 && targets.size() == 1) {
            return List.of(this);
        }
        List<HaulRoute> legs = new ArrayList<>();
        for (End target : targets) {
            for (List<End> source : sources.isEmpty() ? List.<List<End>>of(List.of()) : sources.stream().map(List::of).toList()) {
                legs.add(new HaulRoute(id, owner, name, source, List.of(target), what, much, count, who, most, paused, home));
            }
        }
        return legs;
    }

    /** The leg between these two, or null when the route does not go there. {@code from} is any place for a route from any Storage. */
    @Nullable
    HaulRoute leg(GlobalPos from, GlobalPos to) {
        return legs().stream().filter(leg -> leg.to().equals(to) && (leg.from() == null || leg.from().equals(from))).findFirst().orElse(null);
    }

    /** Whether it goes by this block. */
    public boolean uses(GlobalPos block) {
        return sources.stream().anyMatch(end -> end.pos().equals(block)) || targets.stream().anyMatch(end -> end.pos().equals(block));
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
        return new HaulRoute(id, owner, name, sources, targets, what, much, count, who, most, next, home);
    }

    /** The same route when a chest it goes by now stands somewhere else. */
    HaulRoute moved(GlobalPos old, GlobalPos now) {
        return !uses(old) ? this : new HaulRoute(id, owner, name, moved(sources, old, now), moved(targets, old, now), what, much, count, who, most, paused, home);
    }

    private static List<End> moved(List<End> ends, GlobalPos old, GlobalPos now) {
        return ends.stream().map(end -> end.pos().equals(old) ? new End(now, end.sides()) : end).toList();
    }

    private static net.minecraft.nbt.ListTag save(List<End> ends) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (End end : ends) {
            CompoundTag entry = new CompoundTag();
            ChestTag.writePos(entry, "", end.pos());
            entry.putInt("sides", end.sides());
            list.add(entry);
        }
        return list;
    }

    /** The ends in this data. From before a route could have several there is one, with all its sides. */
    private static List<End> load(CompoundTag tag, String many, String one) {
        List<End> ends = new ArrayList<>();
        for (net.minecraft.nbt.Tag each : Nbt.getList(tag, many, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            GlobalPos pos = ChestTag.readPos((CompoundTag) each, "");
            if (pos != null) {
                ends.add(new End(pos, Nbt.getInt(((CompoundTag) each), "sides")));
            }
        }
        GlobalPos single = ends.isEmpty() ? ChestTag.readPos(tag, one) : null;
        return single == null ? ends : List.of(new End(single));
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "id", id);
        Nbt.putUUID(tag, "owner", owner);
        tag.putString("name", name);
        // The first of each as it always was, and all of them only where that does not say everything.
        if (from() != null) {
            ChestTag.writePos(tag, "from", from());
        }
        ChestTag.writePos(tag, "to", to());
        if (sources.size() > 1 || sources.stream().anyMatch(End::chosen)) {
            tag.put("sources", save(sources));
        }
        if (targets.size() > 1 || targets.getFirst().chosen()) {
            tag.put("targets", save(targets));
        }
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
        List<End> targets = load(tag, "targets", "to");
        GlobalPos home = ChestTag.readPos(tag, "home");
        if (!Nbt.hasUUID(tag, "id") || !Nbt.hasUUID(tag, "owner") || targets.isEmpty() || home == null) {
            return null;
        }
        Much much = Much.KEEP;
        for (Much each : Much.values()) {
            much = each.id().equals(Nbt.getString(tag, "much")) ? each : much;
        }
        return new HaulRoute(Nbt.getUUID(tag, "id"), Nbt.getUUID(tag, "owner"), Nbt.getString(tag, "name"), load(tag, "sources", "from"), targets,
                new ArrayList<>(ChestFilter.load(Nbt.getCompound(tag, "what")).rules()), much, Nbt.getInt(tag, "count"), CrewChoice.load(Nbt.getCompound(tag, "who")),
                Nbt.getInt(tag, "most"), Nbt.getBoolean(tag, "paused"), home);
    }
}
