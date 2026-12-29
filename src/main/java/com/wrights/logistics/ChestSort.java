package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * The ways a chest's contents can be put in order, and the order itself. The planning knows nothing of the game:
 * a kind of thing is whatever key the caller gives it, so it can be tested with plain names.
 */
public enum ChestSort {
    /** By kind of item, in the order of the creative menu. */
    TYPE,
    /** By name, A to Z. */
    NAME,
    /** The kind there is most of first. */
    COUNT;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public ChestSort next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static ChestSort byId(String id) {
        for (ChestSort sort : values()) {
            if (sort.id().equals(id)) {
                return sort;
            }
        }
        return TYPE;
    }

    public static ChestSort byIndex(int index) {
        return index >= 0 && index < values().length ? values()[index] : TYPE;
    }

    /** Some of one kind of thing: what lies in a slot before, or goes into one after. */
    public record Pile<K>(K kind, int count) {
    }

    /**
     * The piles of a chest merged and put in order: every kind's piles become full stacks and at most one part
     * stack, the kinds stand in the order of this way of sorting, and nothing is added or lost. Two runs give the
     * same order: kinds that are equal by every measure keep the order they were found in.
     *
     * @param piles what lies in the slots, in slot order; empty slots left out
     * @param name  the name a kind is sorted by
     * @param type  where a kind stands among all kinds of item; lower first
     * @param stack how many of a kind fit in one slot
     */
    public <K> List<Pile<K>> plan(List<Pile<K>> piles, Function<K, String> name, ToIntFunction<K> type, ToIntFunction<K> stack) {
        return plan(piles, name, type, stack, Integer.MAX_VALUE).orElseThrow();
    }

    /** Reject oversized plans before expanding a bulk storage slot into individual stacks. */
    <K> Optional<List<Pile<K>>> plan(List<Pile<K>> piles, Function<K, String> name, ToIntFunction<K> type,
            ToIntFunction<K> stack, int slots) {
        Map<K, Long> totals = new LinkedHashMap<>();
        for (Pile<K> pile : piles) {
            if (pile.count() > 0) {
                totals.merge(pile.kind(), (long) pile.count(), Long::sum);
            }
        }
        List<K> kinds = new ArrayList<>(totals.keySet());
        Comparator<K> byName = Comparator.comparing((K kind) -> name.apply(kind).toLowerCase(Locale.ROOT)).thenComparing(name);
        Comparator<K> byType = Comparator.comparingInt(type);
        Comparator<K> order = switch (this) {
            case TYPE -> byType.thenComparing(byName);
            case NAME -> byName.thenComparing(byType);
            case COUNT -> Comparator.comparingLong((K kind) -> -totals.get(kind)).thenComparing(byName).thenComparing(byType);
        };
        // A stable sort: kinds no measure can tell apart, such as two tools that differ only in wear, stay as they were.
        kinds.sort(order);
        List<Pile<K>> planned = new ArrayList<>();
        for (K kind : kinds) {
            long left = totals.get(kind);
            int most = Math.max(1, stack.applyAsInt(kind));
            if (left > (long) (slots - planned.size()) * most) {
                return Optional.empty();
            }
            while (left > 0) {
                int count = (int) Math.min(most, left);
                planned.add(new Pile<>(kind, count));
                left -= count;
            }
        }
        return Optional.of(planned);
    }
}
