package com.wrights.research;

/**
 * One player's research: which projects are done, and how many samples have gone into each
 * of the others. No game classes, so it can be tested on its own.
 */
public final class ResearchProgress {
    private long done;
    private final int[] points = new int[ResearchNode.count()];

    public long mask() {
        return done;
    }

    public boolean has(ResearchNode node) {
        return node != null && node.done(done);
    }

    /** Samples already worked into this project. A finished one reads as its full cost. */
    public int points(ResearchNode node, int cost) {
        if (node == null) {
            return 0;
        }
        return has(node) ? cost : Math.min(points[node.ordinal()], Math.max(0, cost - 1));
    }

    /**
     * Counts one more sample towards a project. Nothing is counted for a project that is done
     * or that still waits on another one, so a lab can never skip ahead in the tree.
     *
     * @return true when this sample finished the project
     */
    public boolean add(ResearchNode node, int cost) {
        if (node == null || !node.available(done)) {
            return false;
        }
        if (points[node.ordinal()] < Math.max(1, cost) - 1) {
            points[node.ordinal()]++;
            return false;
        }
        finish(node);
        return true;
    }

    /** Marks a project done whatever it builds on, as a command does. True when that changed anything. */
    public boolean finish(ResearchNode node) {
        if (node == null || has(node)) {
            return false;
        }
        done |= node.bit();
        points[node.ordinal()] = 0;
        return true;
    }

    /** Takes a project away again, with the samples that went into it. True when that changed anything. */
    public boolean forget(ResearchNode node) {
        if (node == null || (!has(node) && points[node.ordinal()] == 0)) {
            return false;
        }
        done &= ~node.bit();
        points[node.ordinal()] = 0;
        return true;
    }

    /** For loading: the samples saved for a project that was not finished. */
    public void restore(ResearchNode node, int saved) {
        if (node != null && !has(node)) {
            points[node.ordinal()] = Math.max(0, saved);
        }
    }

    /** For saving: the samples in a project that is not finished. */
    public int saved(ResearchNode node) {
        return node == null || has(node) ? 0 : points[node.ordinal()];
    }

    public boolean empty() {
        if (done != 0) {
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
