package com.wrights.research;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * One player's research: which projects are done and how many levels of them, how many samples have gone into the next level of
 * the others, the age they have reached, and what they have built in it. No game classes, so it can be tested on its own.
 */
public final class ResearchProgress {
    /** Enough for any goal, and it still fits where the lab's screen is told of it. */
    public static final int MOST_BUILT = 999_999_999;

    private ResearchSet done = ResearchSet.EMPTY;
    /** What a newer version saved and this one does not know: finished projects, and samples in others. Kept as they are. */
    private final Set<String> unknownDone = new LinkedHashSet<>();
    private final Map<String, Integer> unknownPoints = new LinkedHashMap<>();
    private int age = Ages.FIRST;
    private int built;
    private boolean flown;
    private int lens;
    private final int[] points = new int[ResearchNode.count()];
    private final ResearchLine line = new ResearchLine();
    private final LabTeam labs = new LabTeam();

    /** What the player's labs research, and what comes after it. */
    public ResearchLine line() {
        return line;
    }

    /** The player's labs that are running. Not saved. */
    public LabTeam labs() {
        return labs;
    }

    /** What the player's labs stand still for with a project, or NOTHING. */
    public LabTeam.Wait waits() {
        ResearchNode target = line.target();
        if (target == null || labs.claimed(target) > 0) {
            return LabTeam.Wait.NOTHING;
        }
        if (target.age() > age) {
            return LabTeam.Wait.AGE;
        }
        LabTeam.Wait power = labs.power(target);
        return power != null ? power : labs.reaches(target.age()) ? LabTeam.Wait.SAMPLES : LabTeam.Wait.LAB;
    }

    public ResearchSet mask() {
        return done;
    }

    /** The age reached, 1 (Scout) to 5 (Apex). */
    public int age() {
        return age;
    }

    /** Blocks this player's wrights have placed in this age. */
    public int built() {
        return built;
    }

    /** Whether a wright with every part of this age or better has placed a block in this age. */
    public boolean flown() {
        return flown;
    }

    /** Wrights placed blocks. {@code lowestPartTier} is the tier of the worst part on the one that did, 0 when none did. */
    public void placed(int count, int lowestPartTier) {
        built = (int) Math.min(MOST_BUILT, (long) built + Math.max(0, count));
        flown |= count > 0 && lowestPartTier >= age;
    }

    /** The ore lenses fitted, 0 to 4: see {@link com.wrights.ore.OreLens}. */
    public int lens() {
        return lens;
    }

    /** Fits a lens for good. False when it, or a later one, is fitted already, or there is no such lens. */
    public boolean fitLens(int level) {
        if (level <= lens || com.wrights.ore.OreLens.at(level) == null) {
            return false;
        }
        lens = level;
        return true;
    }

    void takeLenses() {
        lens = 0;
    }

    /** Goes on to the next age, where building starts from nothing again. False in the last age. */
    public boolean advance() {
        if (age >= Ages.LAST) {
            return false;
        }
        setAge(age + 1);
        return true;
    }

    /** Puts the player in that age. What was built counts for the age it was built in, so it starts again. */
    public void setAge(int age) {
        this.age = Ages.clamp(age);
        built = 0;
        flown = false;
    }

    /** For loading: what was built in the age, as it was saved. */
    public void restoreBuilt(int built, boolean flown) {
        this.built = Math.clamp(built, 0, MOST_BUILT);
        this.flown = flown;
    }

    /** The age a player from before there were ages starts in: that of the best wright part they have researched. */
    public int impliedAge() {
        int best = Ages.FIRST;
        for (int i = 0; i < ResearchNode.count(); i++) {
            ResearchNode node = ResearchNode.at(i);
            if (node.part() && has(node)) {
                best = Math.max(best, node.age());
            }
        }
        return best;
    }

    /** Whether the project is done, with all its levels. */
    public boolean has(ResearchNode node) {
        return done.has(node);
    }

    /** The level the player has of that project, 0 for none. */
    public int level(ResearchNode node) {
        return done.level(node);
    }

    /** Samples already worked into the next level of this project, which costs {@code cost}. A finished one reads as its full cost. */
    public int points(ResearchNode node, int cost) {
        if (node == null) {
            return 0;
        }
        return has(node) ? cost : Math.min(points[node.ordinal()], Math.max(0, cost - 1));
    }

    /**
     * Counts one more sample towards the next level of a project. Nothing is counted for a project that is done,
     * that still waits on another one or that belongs to a later age, so a lab can never skip ahead.
     *
     * @return true when this sample finished the level
     */
    public boolean add(ResearchNode node, int cost) {
        if (node == null || !node.available(done, age)) {
            return false;
        }
        if (points[node.ordinal()] < Math.max(1, cost) - 1) {
            points[node.ordinal()]++;
            return false;
        }
        finish(node, done.level(node) + 1);
        line.settle(done, age);
        return true;
    }

    /** Marks a project done, with all its levels, whatever it builds on, as a command does. True when that changed anything. */
    public boolean finish(ResearchNode node) {
        return node != null && finish(node, node.levels());
    }

    /** The same up to that level. Each level the player gets is taken off what the labs do and what waits. */
    public boolean finish(ResearchNode node, int level) {
        int before = node == null ? 0 : done.level(node);
        if (node == null || before >= Math.min(level, node.levels())) {
            return false;
        }
        done = done.with(node, level);
        points[node.ordinal()] = 0;
        line.gained(node, done.level(node) - before);
        return true;
    }

    /** Takes a project away again, with the samples that went into it. True when that changed anything. */
    public boolean forget(ResearchNode node) {
        return forget(node, 1);
    }

    /** Takes that level of a project and those after it away again, with the samples that went into the next. */
    public boolean forget(ResearchNode node, int level) {
        if (node == null || done.level(node) < level && (points[node.ordinal()] == 0 || done.level(node) + 1 != level)) {
            return false;
        }
        done = done.with(node, Math.min(done.level(node), level - 1));
        points[node.ordinal()] = 0;
        return true;
    }

    /** For loading: the samples saved for a level that was not finished. Those of a later level than the next count for the next. */
    public void restore(ResearchNode node, int level, int saved) {
        if (node != null && done.level(node) < level) {
            points[node.ordinal()] += Math.max(0, saved);
        }
    }

    /** For loading: a finished project this version does not know. */
    void keepDone(String id) {
        unknownDone.add(id);
    }

    /** For loading: the samples in a project this version does not know. */
    void keepPoints(String id, int saved) {
        unknownPoints.put(id, saved);
    }

    Set<String> unknownDone() {
        return unknownDone;
    }

    Map<String, Integer> unknownPoints() {
        return unknownPoints;
    }

    /** Lets go of everything this version does not know. */
    void forgetUnknown() {
        unknownDone.clear();
        unknownPoints.clear();
        line.forgetUnknown();
    }

    /** For saving: the samples in the next level of a project that is not finished. */
    public int saved(ResearchNode node) {
        return node == null || has(node) ? 0 : points[node.ordinal()];
    }

    public boolean empty() {
        if (!done.isEmpty() || !unknownDone.isEmpty() || !unknownPoints.isEmpty() || age != Ages.FIRST || built != 0 || flown || lens != 0 || !line.empty()) {
            return false;
        }
        for (int value : points) {
            if (value != 0) {
                return false;
            }
        }
        return true;
    }
}
