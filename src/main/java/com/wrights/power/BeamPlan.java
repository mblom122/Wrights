package com.wrights.power;

import java.util.Arrays;

/**
 * Puts the Beam Links of a network in an order where every beam goes to a later link, so that power can never go round. No game
 * classes here, so it can be tested on its own.
 * <p>
 * Joining links by hand never makes a ring, but a part of one may be in a chunk that is not loaded, and older worlds may have rings of
 * Send links. A beam that closes a ring is left out: seen from where power is made, the one that leads back. It carries nothing until
 * another beam of the ring is gone.
 * <p>
 * What comes out depends only on the order the links and the beams are given in. When that order is always the same, so is this.
 */
final class BeamPlan {
    /** The links, each after all that beam to it. */
    final int[] order;
    /** For each beam: whether it is used. One that would close a ring is not. */
    final boolean[] used;

    private final int[] to;
    /** The beams from link i are {@code beams[start[i]]} to {@code beams[start[i + 1] - 1]}. */
    private final int[] start;
    private final int[] beams;
    /** 0 before a link has been come to, 1 while what is behind it is looked through, 2 when that is done. */
    private final byte[] state;
    /** The way from the first link to the one that is looked at, and how far the beams of each have been looked through. */
    private final int[] way;
    private final int[] next;
    /** The order is filled from its end: the links with nothing behind them come first. */
    private int open;

    /**
     * @param gives whether each link is a Send link
     * @param from  the link each beam comes from
     * @param to    the link each beam goes to
     */
    BeamPlan(boolean[] gives, int[] from, int[] to) {
        this.to = to;
        int size = gives.length;
        order = new int[size];
        used = new boolean[from.length];
        state = new byte[size];
        way = new int[size];
        open = size;
        start = new int[size + 1];
        boolean[] fed = new boolean[size];
        for (int b = 0; b < from.length; b++) {
            start[from[b] + 1]++;
            fed[to[b]] = true;
        }
        for (int i = 0; i < size; i++) {
            start[i + 1] += start[i];
        }
        next = Arrays.copyOf(start, size);
        beams = new int[from.length];
        int[] put = Arrays.copyOf(start, size);
        for (int b = 0; b < from.length; b++) {
            beams[put[from[b]]++] = b;
        }
        // First from where power is made and nothing comes in, then from rings that make their own, and last what gets none at all.
        for (int turn = 0; turn < 4; turn++) {
            for (int i = 0; i < size; i++) {
                if (gives[i] == (turn < 2) && (turn % 2 == 1 || !fed[i])) {
                    go(i);
                }
            }
        }
    }

    /** All that is behind {@code first} and has not been come to yet. */
    private void go(int first) {
        if (state[first] != 0) {
            return;
        }
        int deep = 0;
        way[0] = first;
        state[first] = 1;
        while (deep >= 0) {
            int at = way[deep];
            if (next[at] == start[at + 1]) {
                state[at] = 2;
                order[--open] = at;
                deep--;
                continue;
            }
            int b = beams[next[at]++];
            int other = to[b];
            used[b] = state[other] != 1;
            if (state[other] == 0) {
                state[other] = 1;
                way[++deep] = other;
            }
        }
    }
}
