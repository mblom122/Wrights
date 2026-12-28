package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;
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
        /** No second line: a dump chest or a supply chest that gives everything. */
        NONE,
        ANYTHING,
        /** A filter that names nothing yet, or a request with no lines. */
        NOTHING,
        /** Named items, tags or request lines. */
        LIST,
        /** Everything but the named items and tags: a list of only "Not" rules. */
        ALL_BUT
    }

    /** How the lists of a rule are sorted, on its page and on the sign over the block, so that both have the same thing first. */
    public static final java.util.Comparator<String> BY_NAME = String.CASE_INSENSITIVE_ORDER.thenComparing(java.util.Comparator.naturalOrder());

    /** Stands before the name of something a chest does not take. */
    public static final String NOT = "-";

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
                case ALL_BUT -> anything + ", " + String.join(", ", parts) + (more > 0 ? " +" + more : "");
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
                // The numbers of these say what is left behind, and are not said here: "Coal 8" would look like what is taken.
                boolean everything = filter.everything();
                filter.rules().stream().filter(rule -> rule.take() && !everything).map(rule -> (rule.tag() ? tagName : itemName).apply(rule.id())).sorted(BY_NAME).forEach(all::add);
                boolean none = all.isEmpty();
                filter.rules().stream().filter(rule -> !rule.take() && (everything || !none)).map(rule -> NOT + (rule.tag() ? tagName : itemName).apply(rule.id())).sorted(BY_NAME).forEach(all::add);
                if (everything) {
                    int shown = Math.min(SHOWN, all.size());
                    return all.isEmpty() ? new Summary(Kind.NONE, List.of(), 0) : new Summary(Kind.ALL_BUT, List.copyOf(all.subList(0, shown)), all.size() - shown);
                }
            }
            case REQUEST -> {
                List<String[]> lines = new ArrayList<>();
                filter.wanted().forEach((item, count) -> lines.add(new String[] {itemName.apply(item), " " + count}));
                filter.amounts().forEach((thing, count) -> lines.add(new String[] {(thing.tag() ? tagName : itemName).apply(thing.id()), " " + count}));
                lines.stream().sorted(java.util.Comparator.comparing(line -> line[0], BY_NAME)).forEach(line -> all.add(line[0] + line[1]));
            }
            case STORAGE, MACHINE -> {
                if (filter.mode() == ChestFilter.Mode.ANY) {
                    return new Summary(Kind.ANYTHING, List.of(), 0);
                }
                if (filter.ruled()) {
                    // What it takes in the order of its rules, then what it leaves out. A "Not" that changes nothing is not said.
                    FilterRules.Summary rules = FilterRules.summary(filter.rules(), tag -> java.util.Set.of());
                    // Only a Storage chest has an order of the player's.
                    var takes = role == ChestRole.STORAGE ? rules.takes().stream()
                            : rules.takes().stream().sorted(java.util.Comparator.comparing(rule -> (rule.tag() ? tagName : itemName).apply(rule.id()), BY_NAME));
                    takes.forEach(rule -> all.add((rule.tag() ? tagName : itemName).apply(rule.id())
                            + (filter.amount(rule.tag(), rule.id()) > 0 ? " " + filter.amount(rule.tag(), rule.id()) : "")));
                    rules.nots().forEach(rule -> all.add(NOT + (rule.tag() ? tagName : itemName).apply(rule.id())));
                    if (rules.kind() == FilterRules.Kind.ALL_BUT) {
                        int shown = Math.min(SHOWN, all.size());
                        return new Summary(Kind.ALL_BUT, List.copyOf(all.subList(0, shown)), all.size() - shown);
                    }
                } else {
                    filter.items().forEach(item -> all.add(itemName.apply(item)));
                }
            }
        }
        if (all.isEmpty()) {
            return new Summary(Kind.NOTHING, List.of(), 0);
        }
        int shown = Math.min(SHOWN, all.size());
        return new Summary(Kind.LIST, List.copyOf(all.subList(0, shown)), all.size() - shown);
    }
}
