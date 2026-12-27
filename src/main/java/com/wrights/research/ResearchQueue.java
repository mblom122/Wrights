package com.wrights.research;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules of a lab's queue: which project may join it, and which ones still can be reached in
 * the order they wait. Every project can wait, one with levels once for each of them, so the queue has no other end. No game classes, so they can be tested on their own.
 */
public final class ResearchQueue {
    private ResearchQueue() {
    }

    /** The project a lab is on can always be stopped. Switching puts it back in line, first. */
    public static boolean canPick(ResearchNode node, ResearchSet mask, int age, ResearchNode target) {
        return node != null && (node == target || node.available(mask, age));
    }

    /** What the player will have when the project the labs are on and those in {@code waiting} are done: one level more for each time one is there. */
    public static ResearchSet coming(ResearchSet mask, ResearchNode target, List<ResearchNode> waiting) {
        ResearchSet coming = plus(mask, target);
        for (ResearchNode node : waiting) {
            coming = plus(coming, node);
        }
        return coming;
    }

    private static ResearchSet plus(ResearchSet mask, ResearchNode node) {
        return node == null ? mask : mask.with(node, mask.level(node) + 1);
    }

    /** True when {@code node} may join the end of {@code waiting}: its age is reached, it has a level left, and each project that level needs is done, being worked on, or ahead of it. */
    public static boolean canQueue(ResearchNode node, ResearchSet mask, int age, ResearchNode target, List<ResearchNode> waiting) {
        return node != null && node.age() <= age && node.available(coming(mask, target, waiting));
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
        ResearchSet coming = plus(mask, target);
        for (ResearchNode node : waiting) {
            if (node != null && node.available(coming)) {
                keep.add(node);
                coming = plus(coming, node);
            }
        }
        return keep;
    }

    /** {@code waiting} with the project at place {@code at} moved one place up or down; null when it cannot move or the move would put one before something it needs. */
    public static List<ResearchNode> moved(List<ResearchNode> waiting, int at, boolean up, ResearchSet mask, ResearchNode target) {
        int to = up ? at - 1 : at + 1;
        // Two levels of the same project come in their order anyway.
        if (at < 0 || at >= waiting.size() || to < 0 || to >= waiting.size() || waiting.get(at) == waiting.get(to)) {
            return null;
        }
        List<ResearchNode> moved = new ArrayList<>(waiting);
        moved.set(at, waiting.get(to));
        moved.set(to, waiting.get(at));
        return kept(moved, mask, target).size() == moved.size() ? moved : null;
    }
}
