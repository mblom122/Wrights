package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchQueue;

/**
 * What the research map shows of each project and what the player can do with it, from what the server
 * has told about the lab. The server checks every click again.
 *
 * @param mask      the owner's finished projects
 * @param age       the age the owner has reached
 * @param target    the project the lab is on, or null
 * @param mine      whether the player looking is the owner
 * @param sampleAge age of the samples in the lab, 0 without any
 * @param labAge    the last age the lab can do projects of
 */
record ResearchMapRules(long mask, int age, @Nullable ResearchNode target, List<ResearchNode> queue, boolean mine, int sampleAge, int labAge) {
    /** LATER: only its age is missing. UNKNOWN: something it needs is not found, so it stays a "?". */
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

    /** What a lab with a project stands still for. */
    enum Wait {
        NOTHING, SAMPLES, AGE, LAB
    }

    /** The last age this lab can do projects of for its owner now. */
    int reach() {
        return Math.min(age, labAge);
    }

    Look look(ResearchNode node) {
        if (node.done(mask)) {
            return Look.FOUND;
        }
        if (node == target) {
            return Look.RUNNING;
        }
        if (!missing(node).isEmpty()) {
            return Look.UNKNOWN;
        }
        return node.age() > age ? Look.LATER : Look.OPEN;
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

    /** What it needs that is neither found nor on its way in this lab. */
    List<ResearchNode> missing(ResearchNode node) {
        List<ResearchNode> missing = new ArrayList<>();
        for (ResearchNode need : node.needs()) {
            if (!need.done(mask) && need != target && !queue.contains(need)) {
                missing.add(need);
            }
        }
        return missing;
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

    /** Whether a queued project can go one place sooner. The first in line goes into the lab, and the one there waits instead. */
    boolean canUp(ResearchNode node) {
        if (!mine) {
            return false;
        }
        return queue.indexOf(node) == 0 ? ResearchQueue.canPick(node, mask, reach(), target)
                : ResearchQueue.moved(queue, node, true, mask, target) != null;
    }

    boolean canDown(ResearchNode node) {
        return mine && ResearchQueue.moved(queue, node, false, mask, target) != null;
    }

    Wait waits() {
        if (target == null) {
            return Wait.NOTHING;
        }
        if (target.age() > labAge) {
            return Wait.LAB;
        }
        return target.age() > age ? Wait.AGE : sampleAge < target.age() ? Wait.SAMPLES : Wait.NOTHING;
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
    static List<ResearchNode> fresh(long oldMask, int oldAge, long mask, int age) {
        List<ResearchNode> fresh = new ArrayList<>();
        if ((mask & ~oldMask) == 0 && age <= oldAge) {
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
