package com.wrights.research;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The rules of a lab's queue: which project may join it, and which ones still can be reached in
 * the order they wait. Every project can wait, each once, so the queue has no other end. No game classes, so they can be tested on their own.
 */
public final class ResearchQueue {
    private ResearchQueue() {
    }

    /** The project a lab is on can always be stopped. Switching puts it back in line, first. */
    public static boolean canPick(ResearchNode node, ResearchSet mask, int age, ResearchNode target) {
        return node != null && (node == target || node.available(mask, age));
    }

    /** True when {@code node} may join the end of {@code waiting}: its age is reached, and each project it needs is done, being worked on, or ahead of it. */
    public static boolean canQueue(ResearchNode node, ResearchSet mask, int age, ResearchNode target, List<ResearchNode> waiting) {
        if (node == null || !node.researchable() || node.age() > age || node.done(mask) || node == target || waiting.contains(node)) {
            return false;
        }
        Set<ResearchNode> coming = new HashSet<>(waiting);
        if (target != null) {
            coming.add(target);
        }
        for (ResearchNode need : node.needs()) {
            if (!need.done(mask) && !coming.contains(need)) {
                return false;
            }
        }
        return true;
    }

    /** The first queued project a free lab can start on, or null when none can. */
    public static ResearchNode next(List<ResearchNode> waiting, ResearchSet mask, int age) {
        for (ResearchNode node : waiting) {
            if (node != null && node.available(mask, age)) {
                return node;
            }
        }
        return null;
    }

    /**
     * The queued projects that can still be reached in this order, the others dropped. One of an age
     * not reached stays: worlds from before there were ages have them queued, and they wait for their age.
     */
    public static List<ResearchNode> kept(List<ResearchNode> waiting, ResearchSet mask, ResearchNode target) {
        List<ResearchNode> keep = new ArrayList<>();
        Set<ResearchNode> coming = new HashSet<>();
        if (target != null) {
            coming.add(target);
        }
        for (ResearchNode node : waiting) {
            if (node == null || !node.researchable() || node.done(mask) || coming.contains(node)) {
                continue;
            }
            boolean reachable = true;
            for (ResearchNode need : node.needs()) {
                if (!need.done(mask) && !coming.contains(need)) {
                    reachable = false;
                    break;
                }
            }
            if (reachable) {
                keep.add(node);
                coming.add(node);
            }
        }
        return keep;
    }

    /** {@code waiting} with {@code node} moved one place up or down; null when it cannot move or the move would put it before something it needs. */
    public static List<ResearchNode> moved(List<ResearchNode> waiting, ResearchNode node, boolean up, ResearchSet mask, ResearchNode target) {
        int at = waiting.indexOf(node);
        int to = up ? at - 1 : at + 1;
        if (at < 0 || to < 0 || to >= waiting.size()) {
            return null;
        }
        List<ResearchNode> moved = new ArrayList<>(waiting);
        moved.set(at, waiting.get(to));
        moved.set(to, node);
        return kept(moved, mask, target).size() == moved.size() ? moved : null;
    }
}
