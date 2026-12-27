package com.wrights.power;

import java.util.Arrays;

/**
 * The sums of one network of Beam Links for one tick: who gives how much, who gets how much, and what each beam carries. No game
 * classes here, so it can be tested on its own.
 * <p>
 * Every beam goes one way: from the link that was clicked first to the other one. The links come in an order where each beam goes to
 * a higher number, so power can never go round. ({@link BeamPlan} makes that order, and leaves out a beam that would close a ring.)
 * Any number of beams may meet in one link.
 * <p>
 * All links follow the same rule, Send or Receive. What comes to a link, over all beams to it and from its own block together, goes to
 * its own block first as far as that takes power, and the rest goes in even shares over the beams from it. A beam that can use less
 * than its share leaves the rest to the others. A link that needs less than all it could get asks its own block and each beam to it for
 * even shares. No beam carries more than its limit in a tick.
 * <p>
 * It moves as much as can be moved: when the even shares leave a block with too little while there is power that could reach it, beams
 * that help somebody who has another way are used for that one instead. No block gets less by it. Nothing is made and
 * nothing is lost: what is taken is what is given. What does not divide goes round: the next time others get the odd ones.
 * <p>
 * Nothing is allocated in {@link #solve()}.
 */
public final class BeamFlow {
    /** How often the shares are worked out again with what is left. Where no beams meet, the first time is nearly always enough. */
    private static final int ROUNDS = 6;
    /** How many ways round are looked for in a tick at most, so that a huge network cannot hold up the game. */
    private static final int WAYS = 64;

    private final int size;
    private final int[] from;
    private final int[] to;
    private final long[] cap;
    /** The beams from link i are {@code outs[outStart[i]]} to {@code outs[outStart[i + 1] - 1]}, and the same for those to it. */
    private final int[] outStart;
    private final int[] outs;
    private final int[] inStart;
    private final int[] ins;

    /** Set before {@link #solve()}: what the block of each link could give in this tick, and what it could take. */
    public final long[] supply;
    public final long[] demand;
    /** Read after {@link #solve()}: what the block of each link gives and gets, and what each beam carries. */
    public final long[] taken;
    public final long[] given;
    public final long[] flow;

    /** What each link could still give and take, and what each beam could still carry. */
    private final long[] left;
    private final long[] need;
    private final long[] free;
    /** The most that could come over each beam, what the link it goes to asks for over it, and what each link asks its own block for. */
    private final long[] could;
    private final long[] asked;
    private final long[] own;
    private final boolean[] wants;
    // For sharing at one link.
    private final long[] room;
    private final long[] weight;
    private final long[] out;
    /** For each link: whose turn it is to get, and to be asked for, the odd ones. */
    private final int[] turnsOut;
    private final int[] turnsIn;
    // For looking for a way round: how each link was come to (a beam, or -1 - beam against its way, or START), and the queue.
    private static final int START = Integer.MAX_VALUE;
    private static final int UNSEEN = Integer.MIN_VALUE;
    private final int[] via;
    private final int[] queue;

    /**
     * @param size how many links there are
     * @param from the link each beam comes from
     * @param to   the link each beam goes to, with a higher number
     * @param cap  the most each beam carries in a tick
     */
    public BeamFlow(int size, int[] from, int[] to, long[] cap) {
        this.size = size;
        this.from = from.clone();
        this.to = to.clone();
        this.cap = cap.clone();
        int beams = from.length;
        for (int b = 0; b < beams; b++) {
            if (from[b] < 0 || from[b] >= to[b] || to[b] >= size) {
                throw new IllegalArgumentException("a beam from link " + from[b] + " to " + to[b] + " of " + size);
            }
            this.cap[b] = Math.max(0L, cap[b]);
        }
        outStart = new int[size + 1];
        outs = listed(this.from, outStart);
        inStart = new int[size + 1];
        ins = listed(this.to, inStart);
        int most = 0;
        for (int i = 0; i < size; i++) {
            most = Math.max(most, Math.max(outStart[i + 1] - outStart[i], inStart[i + 1] - inStart[i]));
        }
        supply = new long[size];
        demand = new long[size];
        taken = new long[size];
        given = new long[size];
        flow = new long[beams];
        left = new long[size];
        need = new long[size];
        free = new long[beams];
        could = new long[beams];
        asked = new long[beams];
        own = new long[size];
        wants = new boolean[size];
        room = new long[most + 1];
        weight = new long[most + 1];
        Arrays.fill(weight, 1L);
        out = new long[most + 1];
        turnsOut = new int[size];
        turnsIn = new int[size];
        via = new int[size];
        queue = new int[size];
    }

    /** The beams at each link, by one of their ends, in the order they were given. Fills {@code start}. */
    private static int[] listed(int[] end, int[] start) {
        for (int link : end) {
            start[link + 1]++;
        }
        for (int i = 1; i < start.length; i++) {
            start[i] += start[i - 1];
        }
        int[] next = start.clone();
        int[] list = new int[end.length];
        for (int b = 0; b < end.length; b++) {
            list[next[end[b]]++] = b;
        }
        return list;
    }

    public int size() {
        return size;
    }

    public int beams() {
        return from.length;
    }

    public int from(int beam) {
        return from[beam];
    }

    public int to(int beam) {
        return to[beam];
    }

    public long cap(int beam) {
        return cap[beam];
    }

    /** Looks through {@link #demand}: after this, {@link #wanted} knows which links have use for power. */
    void look() {
        for (int i = size - 1; i >= 0; i--) {
            boolean use = demand[i] > 0;
            for (int k = outStart[i]; k < outStart[i + 1] && !use; k++) {
                use = wants[to[outs[k]]] && cap[outs[k]] > 0;
            }
            wants[i] = use;
        }
    }

    /** Whether a block that power from {@code link} comes to had room when it was last looked at. */
    boolean wanted(int link) {
        return wants[link];
    }

    /** Works out {@link #taken}, {@link #given} and {@link #flow} from {@link #supply} and {@link #demand}. Returns all that moves. */
    public long solve() {
        long allSupply = 0;
        long allDemand = 0;
        for (int i = 0; i < size; i++) {
            left[i] = Math.max(0L, supply[i]);
            need[i] = Math.max(0L, demand[i]);
            allSupply += left[i];
            allDemand += need[i];
            taken[i] = 0;
            given[i] = 0;
        }
        System.arraycopy(cap, 0, free, 0, cap.length);
        Arrays.fill(flow, 0L);
        long most = Math.min(allSupply, allDemand);
        long total = 0;
        for (int round = 0; round < ROUNDS && total < most; round++) {
            long moved = share();
            if (moved <= 0) {
                break;
            }
            total += moved;
        }
        for (int way = 0; way < WAYS && total < most; way++) {
            long moved = wayRound();
            if (moved <= 0) {
                break;
            }
            total += moved;
        }
        return total;
    }

    /** Shares out what is left of the power among those that still need some. Returns what was moved. */
    private long share() {
        // From where it is made out: the most that could come over each beam, past the blocks on the way that take their part first.
        for (int i = 0; i < size; i++) {
            long comes = left[i];
            for (int k = inStart[i]; k < inStart[i + 1]; k++) {
                comes += could[ins[k]];
            }
            long on = Math.max(0L, comes - need[i]);
            for (int k = outStart[i]; k < outStart[i + 1]; k++) {
                could[outs[k]] = Math.min(free[outs[k]], on);
            }
        }
        // From the ends in: what each link has use for, there and further on, and whom it asks for it. Never more in all than it can use.
        for (int i = size - 1; i >= 0; i--) {
            long use = need[i];
            for (int k = outStart[i]; k < outStart[i + 1]; k++) {
                use += asked[outs[k]];
            }
            int first = inStart[i];
            int count = inStart[i + 1] - first;
            if (count == 0) {
                own[i] = Math.min(use, left[i]);
                continue;
            }
            if (count == 1 && left[i] == 0) {
                own[i] = 0;
                asked[ins[first]] = Math.min(use, could[ins[first]]);
                continue;
            }
            room[0] = left[i];
            for (int k = 0; k < count; k++) {
                room[k + 1] = could[ins[first + k]];
            }
            turnsIn[i] = after(turnsIn[i], fill(use, room, weight, out, count + 1, turnsIn[i]));
            own[i] = out[0];
            for (int k = 0; k < count; k++) {
                asked[ins[first + k]] = out[k + 1];
            }
        }
        // And out again: its own block first, and the rest in even shares over its beams. All that comes was asked for, so none is left over.
        long total = 0;
        for (int i = 0; i < size; i++) {
            long here = own[i];
            left[i] -= here;
            taken[i] += here;
            for (int k = inStart[i]; k < inStart[i + 1]; k++) {
                // What came over that beam in this round.
                here += could[ins[k]];
            }
            long uses = Math.min(here, need[i]);
            need[i] -= uses;
            given[i] += uses;
            total += uses;
            long on = here - uses;
            int first = outStart[i];
            int count = outStart[i + 1] - first;
            if (count == 1) {
                out[0] = on;
            } else if (count > 1) {
                for (int k = 0; k < count; k++) {
                    room[k] = asked[outs[first + k]];
                }
                turnsOut[i] = after(turnsOut[i], fill(on, room, weight, out, count, turnsOut[i]));
            }
            for (int k = 0; k < count; k++) {
                int b = outs[first + k];
                could[b] = out[k];
                flow[b] += out[k];
                free[b] -= out[k];
            }
        }
        return total;
    }

    /**
     * Looks for a way from a block that still has power to one that needs some, also against a beam that carries power: that beam then
     * carries less, and the link it went to gets as much from the block with power to spare. Returns what was moved.
     */
    private long wayRound() {
        int end = 0;
        for (int i = 0; i < size; i++) {
            via[i] = UNSEEN;
            if (left[i] > 0) {
                via[i] = START;
                queue[end++] = i;
            }
        }
        for (int head = 0; head < end; head++) {
            int at = queue[head];
            if (need[at] > 0) {
                return over(at);
            }
            for (int k = outStart[at]; k < outStart[at + 1]; k++) {
                int b = outs[k];
                if (free[b] > 0 && via[to[b]] == UNSEEN) {
                    via[to[b]] = b;
                    queue[end++] = to[b];
                }
            }
            for (int k = inStart[at]; k < inStart[at + 1]; k++) {
                int b = ins[k];
                if (flow[b] > 0 && via[from[b]] == UNSEEN) {
                    via[from[b]] = -1 - b;
                    queue[end++] = from[b];
                }
            }
        }
        return 0;
    }

    /** Moves all that goes over the way that was found to {@code last}. */
    private long over(int last) {
        long amount = need[last];
        int at = last;
        while (via[at] != START) {
            int b = via[at];
            if (b >= 0) {
                amount = Math.min(amount, free[b]);
                at = from[b];
            } else {
                amount = Math.min(amount, flow[-1 - b]);
                at = to[-1 - b];
            }
        }
        amount = Math.min(amount, left[at]);
        left[at] -= amount;
        taken[at] += amount;
        at = last;
        while (via[at] != START) {
            int b = via[at];
            if (b >= 0) {
                flow[b] += amount;
                free[b] -= amount;
                at = from[b];
            } else {
                flow[-1 - b] -= amount;
                free[-1 - b] += amount;
                at = to[-1 - b];
            }
        }
        need[last] -= amount;
        given[last] += amount;
        return amount;
    }

    /** Where the odd ones start the next time: after the last that got one now. */
    static int after(int turn, long odd) {
        return (int) ((turn + odd) & Integer.MAX_VALUE);
    }

    /**
     * Shares {@code amount} between the first {@code count} places by their weights, none getting more than its room. What one has
     * no room for goes to the others. The shares add up to {@code amount}, or to all the room when that is less. Returns how many odd ones
     * there were; they go to the places from number {@code turn} on, of those with room left.
     */
    static long fill(long amount, long[] room, long[] weight, long[] out, int count, int turn) {
        long left = Math.max(0L, amount);
        long weights = 0;
        for (int k = 0; k < count; k++) {
            if (room[k] > 0) {
                out[k] = -1;
                weights += weight[k];
            } else {
                out[k] = 0;
            }
        }
        if (weights <= 0) {
            return 0;
        }
        // Most often all have room for their share, and that is seen in one go.
        boolean less = false;
        for (int k = 0; k < count && !less; k++) {
            less = out[k] < 0 && room[k] * weights <= left * weight[k];
        }
        // Else those with less room than their share get their room, until the rest all have room for theirs.
        while (less && weights > 0) {
            less = false;
            for (int k = 0; k < count; k++) {
                if (out[k] < 0 && room[k] * weights <= left * weight[k]) {
                    out[k] = room[k];
                    left -= room[k];
                    weights -= weight[k];
                    less = true;
                    if (weights <= 0) {
                        break;
                    }
                }
            }
        }
        if (weights <= 0) {
            return 0;
        }
        long handed = 0;
        int open = 0;
        // One division for all of them: it is the slow part of this.
        double each = (double) left / weights;
        for (int k = 0; k < count; k++) {
            if (out[k] < 0) {
                // Kept as a negative number until the odd ones are handed out, so that it is known to be one of these.
                long share = (long) (each * weight[k]);
                if (share * weights > left * weight[k]) {
                    share--;
                }
                handed += share;
                open++;
                out[k] = -share - 1;
            }
        }
        // The odd ones: one more to each that has room for it, until none are left.
        long all = left - handed;
        long odd = all;
        int at = open - turn % open;
        for (int k = 0; k < count && all > 0; k++) {
            if (out[k] < 0 && at++ % open < all && -out[k] - 1 < room[k]) {
                out[k]--;
                odd--;
            }
        }
        while (odd > 0) {
            long before = odd;
            for (int k = 0; k < count && odd > 0; k++) {
                if (out[k] < 0 && -out[k] - 1 < room[k]) {
                    out[k]--;
                    odd--;
                }
            }
            if (odd == before) {
                break;
            }
        }
        for (int k = 0; k < count; k++) {
            if (out[k] < 0) {
                out[k] = -out[k] - 1;
            }
        }
        return all;
    }
}
