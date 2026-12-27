package com.wrights.research;

import java.util.function.Predicate;

/** What a player has researched, for code that asks about projects without knowing the player. It answers with the level of those that have levels. */
@FunctionalInterface
public interface ResearchLevels extends Predicate<ResearchNode> {
    /** The level the player has, 0 for none. */
    int level(ResearchNode node);

    /** Whether the project is done, with all its levels. */
    @Override
    default boolean test(ResearchNode node) {
        return level(node) >= node.levels();
    }

    /** The level that {@code done} knows of. One that only says yes or no means all levels or none. */
    static int of(Predicate<ResearchNode> done, ResearchNode node) {
        return done instanceof ResearchLevels levels ? levels.level(node) : done.test(node) ? node.levels() : 0;
    }
}
