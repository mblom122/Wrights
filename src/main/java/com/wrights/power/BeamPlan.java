package com.wrights.power;

import java.util.Arrays;

/**
 * Makes trees of the Beam Links that are joined and the beams between them, so that no beam is ever part of a ring. No game classes
 * here, so it can be tested on its own.
 * <p>
 * Links that are joined by the beams of Send links are a group, in which power goes any way it is needed. The beam of a Receive link
 * goes one way only, from that link on, and a group is fed over at most one such beam: the first that is found from where the power is
 * made. A beam that would close a ring, or feed a group a second time, is left out. It carries nothing until another one is gone.
 * <p>
 * What comes out depends only on the order the links and the beams are given in. When that order is always the same, so are the trees.
 */
final class BeamPlan {
    /** The links in the order of the trees: each after the one it hangs on, and each group after the link that feeds it. */
    final int[] order;
    /** For each place in {@link #order}: the place of the link it hangs on, or -1 where a tree starts. */
    final int[] parent;
    /** For each place in {@link #order}: the beam to the link it hangs on, or -1. */
    final int[] beam;
    /** For each place in {@link #order}: whether that beam is a Receive link's, which goes only from the parent to this link. */
    final boolean[] onward;

    private final boolean[] send;
    private final int[] from;
    private final int[] to;
    /** The beams at link i are {@code beams[start[i]]} to {@code beams[start[i + 1] - 1]}. */
    private final int[] start;
    private final int[] beams;
    /** The group each link is in, by number. */
    private final int[] group;
    private final int[] placeOf;
    private int placed;
    /** How far the links that are placed have been looked through for beams that go on to another group. */
    private int looked;

    /**
     * @param send whether each link is a Send link
     * @param from the link each beam belongs to
     * @param to   the link each beam goes to
     */
    BeamPlan(boolean[] send, int[] from, int[] to) {
        this.send = send;
        this.from = from;
        this.to = to;
        int size = send.length;
        order = new int[size];
        parent = new int[size];
        beam = new int[size];
        onward = new boolean[size];
        placeOf = new int[size];
        Arrays.fill(placeOf, -1);
        start = new int[size + 1];
        for (int b = 0; b < from.length; b++) {
            start[from[b] + 1]++;
            start[to[b] + 1]++;
        }
        for (int i = 0; i < size; i++) {
            start[i + 1] += start[i];
        }
        beams = new int[2 * from.length];
        int[] next = start.clone();
        for (int b = 0; b < from.length; b++) {
            beams[next[from[b]]++] = b;
            beams[next[to[b]]++] = b;
        }
        group = new int[size];
        int groups = groups();
        plant(groups);
    }

    private int groups() {
        int size = send.length;
        Arrays.fill(group, -1);
        int[] open = new int[size];
        int count = 0;
        for (int first = 0; first < size; first++) {
            if (group[first] >= 0) {
                continue;
            }
            int end = 0;
            open[end++] = first;
            group[first] = count;
            for (int head = 0; head < end; head++) {
                int at = open[head];
                for (int k = start[at]; k < start[at + 1]; k++) {
                    int other = across(beams[k], at);
                    if (send[from[beams[k]]] && group[other] < 0) {
                        group[other] = count;
                        open[end++] = other;
                    }
                }
            }
            count++;
        }
        return count;
    }

    private int across(int beam, int at) {
        return from[beam] == at ? to[beam] : from[beam];
    }

    private void plant(int groups) {
        int size = send.length;
        // The link a tree would start from in each group: its first Send link, or its first link when it has none.
        int[] first = new int[groups];
        boolean[] gives = new boolean[groups];
        Arrays.fill(first, -1);
        for (int i = 0; i < size; i++) {
            int g = group[i];
            if (first[g] < 0 || send[i] && !gives[g]) {
                first[g] = i;
            }
            gives[g] |= send[i];
        }
        boolean[] powered = powered(groups, gives);
        boolean[] fed = new boolean[groups];
        for (int b = 0; b < from.length; b++) {
            fed[group[to[b]]] |= group[from[b]] != group[to[b]] && powered[group[from[b]]];
        }
        // First from where power is made, then from the rings that make their own, and last what gets none at all.
        for (int g = 0; g < groups; g++) {
            if (gives[g] && !fed[g]) {
                tree(first[g]);
            }
        }
        for (int g = 0; g < groups; g++) {
            if (gives[g]) {
                tree(first[g]);
            }
        }
        boolean[] behind = new boolean[groups];
        for (int b = 0; b < from.length; b++) {
            behind[group[to[b]]] |= group[from[b]] != group[to[b]];
        }
        for (int g = 0; g < groups; g++) {
            if (!behind[g]) {
                tree(first[g]);
            }
        }
        for (int g = 0; g < groups; g++) {
            tree(first[g]);
        }
    }

    /** Which groups have a Send link, or are behind one that has. */
    private boolean[] powered(int groups, boolean[] gives) {
        boolean[] powered = gives.clone();
        int size = send.length;
        int[] open = new int[size];
        int end = 0;
        boolean[] seen = new boolean[size];
        for (int i = 0; i < size; i++) {
            if (gives[group[i]]) {
                seen[i] = true;
                open[end++] = i;
            }
        }
        for (int head = 0; head < end; head++) {
            int at = open[head];
            for (int k = start[at]; k < start[at + 1]; k++) {
                int b = beams[k];
                int other = across(b, at);
                if (!seen[other] && (send[from[b]] || from[b] == at)) {
                    seen[other] = true;
                    powered[group[other]] = true;
                    open[end++] = other;
                }
            }
        }
        return powered;
    }

    /** A tree from {@code first} on, and over the beams of Receive links to all the groups behind that are in no tree yet. */
    private void tree(int first) {
        if (placeOf[first] >= 0) {
            return;
        }
        placeGroup(first, -1, -1);
        for (; looked < placed; looked++) {
            int at = order[looked];
            if (send[at]) {
                continue;
            }
            for (int k = start[at]; k < start[at + 1]; k++) {
                int b = beams[k];
                if (from[b] == at && placeOf[to[b]] < 0) {
                    onward[placed] = true;
                    placeGroup(to[b], looked, b);
                }
            }
        }
    }

    /** Places all the links of one group, from the one that power comes in at. */
    private void placeGroup(int entry, int under, int over) {
        int head = placed;
        place(entry, under, over);
        for (; head < placed; head++) {
            int at = order[head];
            for (int k = start[at]; k < start[at + 1]; k++) {
                int b = beams[k];
                int other = across(b, at);
                if (send[from[b]] && placeOf[other] < 0) {
                    place(other, head, b);
                }
            }
        }
    }

    private void place(int link, int under, int over) {
        order[placed] = link;
        parent[placed] = under;
        beam[placed] = over;
        placeOf[link] = placed++;
    }
}
