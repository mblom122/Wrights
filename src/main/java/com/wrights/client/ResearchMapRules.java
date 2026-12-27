package com.wrights.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.wrights.research.LabTeam.Wait;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchQueue;
import com.wrights.research.ResearchSet;

/**
 * What the research map shows of each project and what the player can do with it, from what the server
 * has told about the lab. The server checks every click again.
 *
 * @param mask      the owner's finished projects, and the levels of those that have levels
 * @param age       the age the owner has reached
 * @param target    the project the lab is on, or null
 * @param mine      whether the player looking is the owner
 * @param stopped   what all of the owner's labs stand still for
 * @param labAge    the last age the lab can do projects of
 * @param dark      whether this lab stands still because it has no power
 */
record ResearchMapRules(ResearchSet mask, int age, @Nullable ResearchNode target, List<ResearchNode> queue, boolean mine, Wait stopped, int labAge, boolean dark) {
    ResearchMapRules(ResearchSet mask, int age, @Nullable ResearchNode target, List<ResearchNode> queue, boolean mine, Wait stopped, int labAge) {
        this(mask, age, target, queue, mine, stopped, labAge, false);
    }

    /** LATER: only its age is missing. UNKNOWN: something it needs is not found, so it stays a "?". One that has a level never goes back to that. */
    enum Look {
        FOUND, RUNNING, OPEN, LATER, UNKNOWN
    }

    /** What the one button for a project does. */
    enum Act {
        RESEARCH, QUEUE, STOP, REMOVE, NONE
    }

    /** Why a project has no button. */
    enum Why {
        NONE, FOUND, NOT_YOURS, LAB, LATER, NEEDS
    }

    /** The last age this lab can do projects of for its owner now. */
    int reach() {
        return Math.min(age, labAge);
    }

    /** Whether it is on the map: one that nobody can start any more is only there for those who have it. */
    boolean shown(ResearchNode node) {
        return node.researchable() || node.done(mask);
    }

    Look look(ResearchNode node) {
        if (node.done(mask)) {
            return Look.FOUND;
        }
        if (node == target) {
            return Look.RUNNING;
        }
        if (level(node) == 0 && !missing(node).isEmpty()) {
            return Look.UNKNOWN;
        }
        return node.age() > age ? Look.LATER : Look.OPEN;
    }

    /** The level the owner has of it. */
    int level(ResearchNode node) {
        return mask.level(node);
    }

    /** The level that is next, or that the labs are on. */
    int next(ResearchNode node) {
        return node.next(mask);
    }

    /** The level that waits at that place in the queue. */
    int levelAt(int place) {
        return queue.get(place).next(ResearchQueue.coming(mask, target, queue.subList(0, place)));
    }

    /** Which time its project is there at that place in the queue, 0 for the first. */
    int nth(int place) {
        return Collections.frequency(queue.subList(0, place), queue.get(place));
    }

    /** Whether it can be started in this lab at once. */
    boolean ready(ResearchNode node) {
        return node != target && node.available(mask, reach());
    }

    int ready(ResearchNode.Branch branch) {
        int ready = 0;
        for (ResearchNode node : ResearchNode.values()) {
            ready += node.branch() == branch && ready(node) ? 1 : 0;
        }
        return ready;
    }

    /** What its next level needs that is neither found nor on its way in this lab. */
    List<ResearchNode> missing(ResearchNode node) {
        ResearchSet coming = ResearchQueue.coming(mask, target, queue);
        return node.needs(next(node)).stream().filter(need -> !node.met(need, coming)).toList();
    }

    Act act(ResearchNode node) {
        if (!mine || node.done(mask)) {
            return Act.NONE;
        }
        if (node == target) {
            return Act.STOP;
        }
        if (queue.contains(node)) {
            return Act.REMOVE;
        }
        if (target == null && ResearchQueue.canPick(node, mask, reach(), null)) {
            return Act.RESEARCH;
        }
        return canQueue(node) ? Act.QUEUE : Act.NONE;
    }

    Why why(ResearchNode node) {
        if (node.done(mask)) {
            return Why.FOUND;
        }
        if (!mine) {
            return Why.NOT_YOURS;
        }
        if (act(node) != Act.NONE) {
            return Why.NONE;
        }
        if (node.age() > labAge) {
            return Why.LAB;
        }
        if (!missing(node).isEmpty()) {
            return Why.NEEDS;
        }
        return Why.LATER;
    }

    boolean canQueue(ResearchNode node) {
        return mine && ResearchQueue.canQueue(node, mask, reach(), target, queue);
    }

    /** Whether one more level can wait behind the one the labs are on or those in the queue. */
    boolean more(ResearchNode node) {
        return node.levels() > 1 && (node == target || queue.contains(node)) && canQueue(node);
    }

    /** The level {@link #more} would add. */
    int moreLevel(ResearchNode node) {
        return node.next(ResearchQueue.coming(mask, target, queue));
    }

    /** Whether the project at that place in the queue can go one place sooner. The first in line goes into the lab, and the one there waits instead. */
    boolean canUp(int place) {
        if (!mine) {
            return false;
        }
        return place == 0 ? queue.getFirst() != target && ResearchQueue.canPick(queue.getFirst(), mask, reach(), target)
                : ResearchQueue.moved(queue, place, true, mask, target) != null;
    }

    boolean canDown(int place) {
        return mine && ResearchQueue.moved(queue, place, false, mask, target) != null;
    }

    /**
     * What to tell in this lab. One that cannot do the project itself says so, whatever the better ones miss. When another lab
     * lacks only power and this one does not, this one has no samples.
     */
    Wait waits() {
        if (target == null || stopped == Wait.NOTHING) {
            return Wait.NOTHING;
        }
        return target.age() > labAge ? Wait.LAB : stopped == Wait.POWER && !dark ? Wait.SAMPLES : stopped;
    }

    /** The project to show first: the one being worked on, or else one that can be started. Null when there is none. */
    @Nullable
    ResearchNode start() {
        if (target != null) {
            return target;
        }
        for (ResearchNode node : ResearchNode.values()) {
            if (node.available(mask, reach())) {
                return node;
            }
        }
        return null;
    }

    /** What can be researched now and could not before something was found or an age was opened. */
    static List<ResearchNode> fresh(ResearchSet oldMask, int oldAge, ResearchSet mask, int age) {
        List<ResearchNode> fresh = new ArrayList<>();
        if (!mask.addsTo(oldMask) && age <= oldAge) {
            return fresh;
        }
        for (ResearchNode node : ResearchNode.values()) {
            if (node.available(mask, age) && !node.available(oldMask, oldAge) && !node.done(oldMask)) {
                fresh.add(node);
            }
        }
        return fresh;
    }
}
