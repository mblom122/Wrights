package com.wrights.logistics;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

/**
 * Which items a tagged chest is meant for. Items are named by id, so a filter can be saved, loaded and
 * compared without the game registries.
 */
public final class ChestFilter {
    public enum Mode {
        /** Takes everything. */
        ANY,
        /** Takes the kinds of item that have been seen in the chest. Put one in to teach it. */
        REMEMBER,
        /** Takes the items and item tags the player picked. */
        PICK;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Mode byId(String id) {
            for (Mode mode : values()) {
                if (mode.id().equals(id)) {
                    return mode;
                }
            }
            return null;
        }
    }

    private static final ChestFilter EVERYTHING = new ChestFilter(Mode.ANY, Set.of(), Set.of(), Map.of());

    private final Mode mode;
    private final Set<ResourceLocation> items;
    private final Set<ResourceLocation> tags;
    /** For a request chest: how many of each item it should hold. */
    private final Map<ResourceLocation, Integer> wanted;

    private ChestFilter(Mode mode, Set<ResourceLocation> items, Set<ResourceLocation> tags, Map<ResourceLocation, Integer> wanted) {
        this.mode = mode;
        this.items = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(items));
        this.tags = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(tags));
        this.wanted = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(wanted));
    }

    public static ChestFilter any() {
        return EVERYTHING;
    }

    public static ChestFilter remember(Collection<ResourceLocation> seen) {
        return new ChestFilter(Mode.REMEMBER, new LinkedHashSet<>(seen), Set.of(), Map.of());
    }

    public static ChestFilter pick(Collection<ResourceLocation> items, Collection<ResourceLocation> tags) {
        return new ChestFilter(Mode.PICK, new LinkedHashSet<>(items), new LinkedHashSet<>(tags), Map.of());
    }

    /** A request chest: each item with the count to keep. Counts below one are left out. */
    public static ChestFilter request(Map<ResourceLocation, Integer> wanted) {
        Map<ResourceLocation, Integer> kept = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, Integer> line : wanted.entrySet()) {
            if (line.getValue() != null && line.getValue() > 0) {
                kept.put(line.getKey(), line.getValue());
            }
        }
        return new ChestFilter(Mode.PICK, kept.keySet(), Set.of(), kept);
    }

    public Mode mode() {
        return mode;
    }

    public Set<ResourceLocation> items() {
        return items;
    }

    public Set<ResourceLocation> tags() {
        return tags;
    }

    public Map<ResourceLocation, Integer> wanted() {
        return wanted;
    }

    /** How many of this item a request chest should hold. 0 when it does not ask for it. */
    public int wanted(ResourceLocation item) {
        return wanted.getOrDefault(item, 0);
    }

    /** True when the chest is set aside for named items, so it comes before a chest that takes anything. */
    public boolean locked() {
        return mode != Mode.ANY;
    }

    /**
     * @param inTag says whether the item is in an item tag, by the tag's id
     */
    public boolean matches(ResourceLocation item, Predicate<ResourceLocation> inTag) {
        if (item == null) {
            return false;
        }
        if (mode == Mode.ANY) {
            return true;
        }
        if (items.contains(item)) {
            return true;
        }
        for (ResourceLocation tag : tags) {
            if (inTag.test(tag)) {
                return true;
            }
        }
        return false;
    }

    public boolean matches(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return matches(BuiltInRegistries.ITEM.getKey(stack.getItem()),
                tag -> stack.is(TagKey.create(Registries.ITEM, tag)));
    }

    /** A remembering filter that has now also seen these items. Other filters come back unchanged. */
    public ChestFilter learn(Collection<ResourceLocation> seen) {
        if (mode != Mode.REMEMBER || items.containsAll(seen)) {
            return this;
        }
        Set<ResourceLocation> grown = new LinkedHashSet<>(items);
        grown.addAll(seen);
        return new ChestFilter(Mode.REMEMBER, grown, Set.of(), Map.of());
    }

    /** The same request with one line set. A count of zero or less removes the line. */
    public ChestFilter want(ResourceLocation item, int count) {
        Map<ResourceLocation, Integer> next = new LinkedHashMap<>(wanted);
        if (count > 0) {
            next.put(item, count);
        } else {
            next.remove(item);
        }
        return request(next);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("mode", mode.id());
        if (!wanted.isEmpty()) {
            CompoundTag lines = new CompoundTag();
            wanted.forEach((item, count) -> lines.putInt(item.toString(), count));
            tag.put("wanted", lines);
            return tag;
        }
        tag.put("items", ids(items));
        tag.put("tags", ids(tags));
        return tag;
    }

    public static ChestFilter load(CompoundTag tag) {
        if (tag.contains("wanted", Tag.TAG_COMPOUND)) {
            Map<ResourceLocation, Integer> wanted = new LinkedHashMap<>();
            CompoundTag lines = tag.getCompound("wanted");
            for (String key : lines.getAllKeys()) {
                ResourceLocation item = ResourceLocation.tryParse(key);
                if (item != null) {
                    wanted.put(item, lines.getInt(key));
                }
            }
            return request(wanted);
        }
        Mode mode = Mode.byId(tag.getString("mode"));
        if (mode == null || mode == Mode.ANY) {
            return EVERYTHING;
        }
        return new ChestFilter(mode, read(tag.getList("items", Tag.TAG_STRING)), read(tag.getList("tags", Tag.TAG_STRING)), Map.of());
    }

    private static ListTag ids(Set<ResourceLocation> ids) {
        ListTag list = new ListTag();
        for (ResourceLocation id : ids) {
            list.add(StringTag.valueOf(id.toString()));
        }
        return list;
    }

    private static Set<ResourceLocation> read(ListTag list) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        for (int i = 0; i < list.size(); i++) {
            // An id that no longer parses is skipped so the rest of the filter still loads.
            ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ChestFilter filter && mode == filter.mode && items.equals(filter.items)
                && tags.equals(filter.tags) && wanted.equals(filter.wanted);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(mode, items, tags, wanted);
    }

    @Override
    public String toString() {
        return wanted.isEmpty() ? mode.id() + items + (tags.isEmpty() ? "" : "#" + tags) : "request" + wanted;
    }
}
