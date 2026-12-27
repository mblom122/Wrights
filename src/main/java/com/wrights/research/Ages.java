package com.wrights.research;

import java.util.List;

import com.wrights.drone.WrightTier;

/**
 * The five ages of research, one per wright tier. A project belongs to one age and can be researched
 * once its age is reached. No game classes, so the rules can be tested on their own.
 */
public final class Ages {
    public static final int FIRST = WrightTier.SCOUT;
    public static final int LAST = WrightTier.APEX;
    /** The last age a Basic Research Lab can do projects of. */
    public static final int BASIC_LAB = WrightTier.RANGER;
    private static final String[] NAMES = {"scout", "ranger", "vector", "tempest", "apex"};
    private static final int[] COLORS = {0xFFF08A3C, 0xFFCFD8E0, 0xFFFFC83D, 0xFFB46CFF, 0xFF22E0F2};

    private Ages() {
    }

    public static int clamp(int age) {
        return Math.clamp(age, FIRST, LAST);
    }

    /** "Ranger age". */
    public static String nameKey(int age) {
        return "research.wrights.age." + id(age);
    }

    /** "scout" to "apex". */
    public static String id(int age) {
        return NAMES[clamp(age) - 1];
    }

    public static int color(int age) {
        return COLORS[clamp(age) - 1];
    }

    /** The project an age cannot be left without, or null: the next age needs the Research Lab. */
    public static ResearchNode key(int age) {
        return age == BASIC_LAB ? ResearchNode.RESEARCH_LAB : null;
    }

    /** The projects of an age that count towards the next one: those that can be researched. */
    private static List<ResearchNode> counted(int age) {
        return ResearchNode.ofAge(age).stream().filter(ResearchNode::researchable).toList();
    }

    /** How many of an age's projects have to be found before the next age opens, rounded up. Each level of a project counts as one. */
    public static int needed(int age, int percent) {
        int size = counted(age).stream().mapToInt(ResearchNode::levels).sum();
        return (size * Math.clamp(percent, 0, 100) + 99) / 100;
    }

    /** How many of an age's projects are found, each level of one counted by itself. */
    public static int found(int age, ResearchSet mask) {
        int found = 0;
        for (ResearchNode node : counted(age)) {
            found += mask.level(node);
        }
        return found;
    }

    /** What a player has to do in an age before the next one opens, and how far they are. {@code key}: its {@link #key} project is found, or it has none. */
    public record Goals(int blocks, int blocksGoal, boolean flown, int found, int foundGoal, boolean key) {
        public boolean met() {
            return blocks >= blocksGoal && flown && found >= foundGoal && key;
        }
    }
}
