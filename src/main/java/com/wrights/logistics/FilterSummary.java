package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import net.minecraft.resources.ResourceLocation;

/**
 * The few words under a chest's tag that say what it is for: "Iron Ingot, Gold Ingot +2", "Anything",
 * "Coal 64". Works on ids, so it needs no game registries; the caller supplies the names.
 */
public final class FilterSummary {
    /** How many names are written out before the rest becomes "+2". */
    public static final int SHOWN = 2;

    /** What the words are about, for a caller that words the fixed ones itself. */
    public enum Kind {
        /** No second line: a dump chest, or a supply chest. */
        NONE,
        ANYTHING,
        /** A filter that names nothing yet, or a request with no lines. */
        NOTHING,
        /** Named items, tags or request lines. */
        LIST
    }

    /**
     * @param parts the names written out, already with a count for a request line
     * @param more  how many further ones there are
     */
    public record Summary(Kind kind, List<String> parts, int more) {
        public String text(String anything, String nothing) {
            return switch (kind) {
                case NONE -> "";
                case ANYTHING -> anything;
                case NOTHING -> nothing;
                case LIST -> String.join(", ", parts) + (more > 0 ? " +" + more : "");
            };
        }
    }

    private FilterSummary() {
    }

    /**
     * @param itemName the name of an item by its id
     * @param tagName  the name of an item tag by its id
     */
    public static Summary of(ChestRole role, ChestFilter filter, Function<ResourceLocation, String> itemName,
            Function<ResourceLocation, String> tagName) {
        List<String> all = new ArrayList<>();
        switch (role) {
            case DUMP, SUPPLY -> {
                return new Summary(Kind.NONE, List.of(), 0);
            }
            case REQUEST -> {
                for (Map.Entry<ResourceLocation, Integer> line : filter.wanted().entrySet()) {
                    all.add(itemName.apply(line.getKey()) + " " + line.getValue());
                }
            }
            case STORAGE -> {
                if (filter.mode() == ChestFilter.Mode.ANY) {
                    return new Summary(Kind.ANYTHING, List.of(), 0);
                }
                filter.items().forEach(item -> all.add(itemName.apply(item)));
                filter.tags().forEach(tag -> all.add(tagName.apply(tag)));
            }
        }
        if (all.isEmpty()) {
            return new Summary(Kind.NOTHING, List.of(), 0);
        }
        int shown = Math.min(SHOWN, all.size());
        return new Summary(Kind.LIST, List.copyOf(all.subList(0, shown)), all.size() - shown);
    }
}
