package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.resources.ResourceLocation;

/**
 * The item tags offered when a rule for one item could cover a whole group instead: "All ingots (14)". Only ids and
 * counts, so that it can be tested without the game.
 */
public final class TagChoices {
    /** No more than this many tags are offered for one item. */
    public static final int MOST = 6;

    /** @param count how many items the tag holds */
    public record Choice(ResourceLocation tag, int count) {
    }

    private TagChoices() {
    }

    /**
     * The tags worth offering, the most useful first: a tag with only the item itself in it is left out, the
     * shared tags that mods agree on ("c:") come before the game's own, which are mostly about how blocks behave,
     * and among those the smaller group first, since it says most exactly what the item is.
     */
    public static List<Choice> offer(List<Choice> tags) {
        List<Choice> kept = new ArrayList<>();
        for (Choice choice : tags) {
            if (choice.count() >= 2) {
                kept.add(choice);
            }
        }
        kept.sort(Comparator.comparingInt((Choice choice) -> rank(choice.tag().getNamespace())).thenComparingInt(Choice::count)
                .thenComparing(choice -> choice.tag().toString()));
        return List.copyOf(kept.subList(0, Math.min(MOST, kept.size())));
    }

    private static int rank(String namespace) {
        return namespace.equals("c") ? 0 : namespace.equals("minecraft") ? 2 : 1;
    }

    /** A name for a tag made from its id, for when the game has no name for it: "c:ingots/iron" is "iron ingots". */
    public static String nameFromId(ResourceLocation tag) {
        String[] parts = tag.getPath().split("/");
        StringBuilder name = new StringBuilder();
        for (int i = parts.length - 1; i >= 0; i--) {
            if (!parts[i].isEmpty()) {
                name.append(name.isEmpty() ? "" : " ").append(parts[i].replace('_', ' '));
            }
        }
        return name.toString().toLowerCase(Locale.ROOT);
    }
}
