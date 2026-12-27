package com.wrights.power;

/**
 * The sums of a group of Beam Links that are joined by the beams of Send links, for one tick: who gives how much, who gets how much,
 * and what each beam carries. A network where Receive links send on has several such groups: {@link BeamTree} puts them together. No
 * game classes here, so it can be tested on its own.
 * <p>
 * The links form a tree: link 0 is its root, and every other link has one beam towards the root, to a link with a lower number.
 * (A beam that would close a ring is left out by whoever builds the tree, so power can never go round.) Each beam carries at most
 * its own limit in a tick, counted as what goes one way less what goes the other.
 * <p>
 * It moves as much as can be moved. Power is matched as near to where it is made as it can be, so a generator and a machine on the
 * same side of a narrow beam are not held back by it. Those that take get even shares: one with less room than its share gets
 * what it has room for and the others share the rest. Where a beam's limit holds a branch back, that branch shares what gets
 * through. Those that give are asked for even shares too. Nothing is made and nothing is lost: what is taken is what is given. What
 * does not divide goes round: the next time others get the odd ones.
 * <p>
 * Nothing is allocated in {@link #solve()}.
 */
public final class BeamFlow {
    private final int size;
    private final int[] parent;
    private final long[] cap;
    /** The children of link i are {@code child[childStart[i]]} to {@code child[childStart[i + 1] - 1]}. */
    private final int[] childStart;
    private final int[] child;
    /** How many links that give, and that take, there are in the part of the tree that hangs under each link, itself counted. */
    private final int[] sources;
    private final int[] sinks;
    /** The links that give, and the links that take. */
    private final int[] givers;
    private final int[] takers;

    /** Set before {@link #solve()}: what each link could give in this tick, and what it could take. */
    public final long[] supply;
    public final long[] demand;
    /** Read after {@link #solve()}: what each link gives and gets, and what its beam carries: over 0 from the root's side to it. */
    public final long[] taken;
    public final long[] given;
    public final long[] flow;

    private final long[] avail;
    private final long[] need;
    private final long[] matched;
    private final long[] up;
    private final long[] down;
    /** What is matched inside the part of the tree under each link, itself counted. */
    private final long[] inside;
    /** The even share of each link that takes, and of all that take under it; and the same for those that give. */
    private final long[] wantIn;
    private final long[] fairIn;
    private final long[] wantOut;
    private final long[] fairOut;
    // For sharing between a link and its children.
    private final long[] room;
    private final long[] target;
    private final long[] weight;
    private final long[] out;
    private final long[] extra;
    /** Whose turn it is to get, or to be asked for, the odd ones: in all, and where the links behind a narrow beam share. */
    private int turnIn;
    private int turnOut;
    private final int[] turnsIn;
    private final int[] turnsOut;

    /**
     * @param parent the link each link's beam goes to; -1 for link 0, and lower than the link's own number for all others
     * @param cap    the most each link's beam to its parent carries in a tick
     * @param source whether each link gives power
     * @param sink   whether each link takes power
     */
    public BeamFlow(int[] parent, long[] cap, boolean[] source, boolean[] sink) {
        size = parent.length;
        this.parent = parent.clone();
        this.cap = new long[size];
        childStart = new int[size + 1];
        child = new int[Math.max(0, size - 1)];
        sources = new int[size];
        sinks = new int[size];
        for (int i = 0; i < size; i++) {
            if (i == 0 ? parent[i] != -1 : parent[i] < 0 || parent[i] >= i) {
                throw new IllegalArgumentException("link " + i + " hangs on " + parent[i]);
            }
            this.cap[i] = Math.max(0L, cap[i]);
            sources[i] = source[i] ? 1 : 0;
            sinks[i] = sink[i] ? 1 : 0;
            if (i > 0) {
                childStart[parent[i] + 1]++;
            }
        }
        givers = listed(source);
        takers = listed(sink);
        int most = 0;
        for (int i = 0; i < size; i++) {
            most = Math.max(most, childStart[i + 1]);
            childStart[i + 1] += childStart[i];
        }
        int[] next = new int[size];
        for (int i = 1; i < size; i++) {
            child[childStart[parent[i]] + next[parent[i]]++] = i;
        }
        for (int i = size - 1; i > 0; i--) {
            sources[parent[i]] += sources[i];
            sinks[parent[i]] += sinks[i];
        }
        supply = new long[size];
        demand = new long[size];
        taken = new long[size];
        given = new long[size];
        flow = new long[size];
        avail = new long[size];
        need = new long[size];
        matched = new long[size];
        up = new long[size];
        down = new long[size];
        inside = new long[size];
        wantIn = new long[size];
        fairIn = new long[size];
        wantOut = new long[size];
        fairOut = new long[size];
        room = new long[most + 1];
        target = new long[most + 1];
        weight = new long[most + 1];
        out = new long[most + 1];
        extra = new long[most + 1];
        turnsIn = new int[size];
        turnsOut = new int[size];
    }

    private static int[] listed(boolean[] is) {
        int count = 0;
        for (boolean one : is) {
            if (one) {
                count++;
            }
        }
        int[] list = new int[count];
        count = 0;
        for (int i = 0; i < is.length; i++) {
            if (is[i]) {
                list[count++] = i;
            }
        }
        return list;
    }

    public int size() {
        return size;
    }

    public int parent(int link) {
        return parent[link];
    }

    public long cap(int link) {
        return cap[link];
    }

    /** What link 0 could take in from outside, over all that the links here can give themselves. Read from {@link #supply} and {@link #demand}. */
    long wanted() {
        for (int i = 0; i < size; i++) {
            avail[i] = sources[i] > 0 ? Math.max(0L, supply[i]) : 0L;
            need[i] = sinks[i] > 0 ? Math.max(0L, demand[i]) : 0L;
        }
        meet();
        return need[0] - matched[0];
    }

    /** From the ends in: what meets at each link, and what is left over to go through its beam, one way or the other. Returns all that meets. */
    private long meet() {
        long total = 0;
        for (int i = 0; i < size; i++) {
            inside[i] = 0;
        }
        for (int i = size - 1; i >= 0; i--) {
            long m = Math.min(avail[i], need[i]);
            matched[i] = m;
            inside[i] += m;
            total += m;
            if (i > 0) {
                up[i] = Math.min(cap[i], avail[i] - m);
                down[i] = Math.min(cap[i], need[i] - m);
                avail[parent[i]] += up[i];
                need[parent[i]] += down[i];
                inside[parent[i]] += inside[i];
            }
        }
        return total;
    }

    /** Works out {@link #taken}, {@link #given} and {@link #flow} from {@link #supply} and {@link #demand}. Returns all that moves. */
    public long solve() {
        long allSupply = 0;
        long allDemand = 0;
        for (int i = 0; i < size; i++) {
            long s = sources[i] > 0 ? Math.max(0L, supply[i]) : 0L;
            long d = sinks[i] > 0 ? Math.max(0L, demand[i]) : 0L;
            supply[i] = s;
            demand[i] = d;
            avail[i] = s;
            need[i] = d;
            taken[i] = 0;
            given[i] = 0;
            flow[i] = 0;
            allSupply += s;
            allDemand += d;
        }
        if (allSupply <= 0 || allDemand <= 0) {
            return 0;
        }
        long total = meet();
        if (total <= 0) {
            return 0;
        }
        // The even shares, were no beam too narrow: of each link, and of each part of the tree.
        // Only for the side that has more than moves: the other gives or gets all it can, and no shares are asked for.
        if (total < allDemand) {
            turnIn = after(turnIn, shares(total, demand, takers, wantIn, fairIn, turnIn));
        }
        if (total < allSupply) {
            turnOut = after(turnOut, shares(total, supply, givers, wantOut, fairOut, turnOut));
        }
        // From the root out: each link shares what goes through it between itself and its children.
        for (int i = 0; i < size; i++) {
            long through = flow[i];
            long giving = matched[i] + Math.max(0L, -through);
            long getting = matched[i] + Math.max(0L, through);
            int from = childStart[i];
            int count = childStart[i + 1] - from;
            if (count == 0) {
                // The end of a branch has nobody to share with.
                taken[i] = giving;
                given[i] = getting;
                continue;
            }
            if (giving >= avail[i]) {
                taken[i] = supply[i];
                for (int k = 0; k < count; k++) {
                    flow[child[from + k]] = -up[child[from + k]];
                }
            } else if (giving > 0) {
                room[0] = supply[i];
                target[0] = wantOut[i];
                weight[0] = 1;
                for (int k = 0; k < count; k++) {
                    int c = child[from + k];
                    room[k + 1] = up[c];
                    target[k + 1] = Math.max(0L, fairOut[c] - inside[c]);
                    weight[k + 1] = Math.max(1, sources[c]);
                }
                turnsOut[i] = after(turnsOut[i], spread(giving, count + 1, turnsOut[i]));
                taken[i] = out[0];
                for (int k = 0; k < count; k++) {
                    flow[child[from + k]] = -out[k + 1];
                }
            } else {
                for (int k = 0; k < count; k++) {
                    flow[child[from + k]] = 0;
                }
            }
            if (getting >= need[i]) {
                given[i] = demand[i];
                for (int k = 0; k < count; k++) {
                    flow[child[from + k]] += down[child[from + k]];
                }
            } else if (getting > 0) {
                room[0] = demand[i];
                target[0] = wantIn[i];
                weight[0] = 1;
                for (int k = 0; k < count; k++) {
                    int c = child[from + k];
                    room[k + 1] = down[c];
                    target[k + 1] = Math.max(0L, fairIn[c] - inside[c]);
                    weight[k + 1] = Math.max(1, sinks[c]);
                }
                turnsIn[i] = after(turnsIn[i], spread(getting, count + 1, turnsIn[i]));
                given[i] = out[0];
                for (int k = 0; k < count; k++) {
                    flow[child[from + k]] += out[k + 1];
                }
            }
        }
        return total;
    }

    /** Where the odd ones start the next time: after the last that got one now. */
    static int after(int turn, long odd) {
        return (int) ((turn + odd) & Integer.MAX_VALUE);
    }

    /**
     * Shares {@code total}, which is less than all there is in {@code most}, evenly between the links in {@code list}, none getting
     * more than it has there: one with less than its share gets what it has, and the others share the rest. The shares add up to
     * {@code total} exactly. {@code own} gets each link's share, and {@code under} the shares of the part of the tree under it.
     * Returns how many odd ones there were; they go to the links from number {@code turn} on, of those that have room.
     */
    private long shares(long total, long[] most, int[] list, long[] own, long[] under, int turn) {
        long left = total;
        int count = 0;
        for (int i : list) {
            if (most[i] > 0) {
                count++;
                own[i] = -1;
            } else {
                own[i] = 0;
            }
        }
        long level = 0;
        boolean less = true;
        while (less && count > 0) {
            level = left / count;
            less = false;
            for (int i : list) {
                if (own[i] < 0 && most[i] <= level) {
                    own[i] = most[i];
                    left -= most[i];
                    count--;
                    less = true;
                }
            }
        }
        // Those that are left all have room for one more.
        long odd = count > 0 ? left - level * count : 0;
        int at = count > 0 ? count - turn % count : 0;
        for (int i : list) {
            if (own[i] < 0) {
                own[i] = at++ % count < odd ? level + 1 : level;
            }
        }
        System.arraycopy(own, 0, under, 0, size);
        for (int i = size - 1; i > 0; i--) {
            under[parent[i]] += under[i];
        }
        return odd;
    }

    /**
     * Shares {@code amount} between the first {@code count} of {@link #room} into {@link #out}: first what each would get of the
     * even share, as far as it has room; then, when that is too much, less of it, and when it is too little, more. Returns how many odd
     * ones were handed out, from number {@code turn} on.
     */
    private long spread(long amount, int count, int turn) {
        long sum = 0;
        for (int k = 0; k < count; k++) {
            target[k] = Math.min(room[k], target[k]);
            sum += target[k];
        }
        if (sum > amount) {
            return fill(amount, target, weight, out, count, turn);
        } else if (sum == amount) {
            System.arraycopy(target, 0, out, 0, count);
            return 0;
        } else {
            for (int k = 0; k < count; k++) {
                room[k] -= target[k];
            }
            long odd = fill(amount - sum, room, weight, extra, count, turn);
            for (int k = 0; k < count; k++) {
                out[k] = target[k] + extra[k];
            }
            return odd;
        }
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
