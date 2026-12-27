package com.wrights.power;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The sums of one Beam Link network for one tick. No game classes here, so it can be tested on its own.
 * <p>
 * The links that are joined by the beams of Send links are a group, and share as {@link BeamFlow} says. A Receive link can send on:
 * its own machine is filled first, and what is left goes over its beams in even shares, each to a group of its own behind it. There
 * it is the same again. So in a line the first machine is filled before the second, and where the line parts, the parts get even
 * shares. A beam that can use less than its share leaves the rest to the others, all the way down: each group is asked only for what
 * it and all behind it have room for, so nothing comes to a place where it cannot be used.
 * <p>
 * The beam of a Receive link carries power only onward. All of it is worked out at once, however long the line is.
 * <p>
 * Nothing is allocated in {@link #solve()}.
 */
public final class BeamTree {
    /** The links that share as one, the one that power comes in at first. */
    private static final class Group {
        int[] links;
        /** Null for a Receive link alone. */
        BeamFlow flow;
        /** The most the beams in the group, and the one that feeds it, bring to each link in a tick. */
        long[] most;
        /** What it could take from the beam that feeds it, and what it gets. */
        long open;
        long in;
        boolean wants;
    }

    private final int size;
    private final int[] parent;
    private final long[] cap;
    private final boolean[] sink;
    /** Each after the one that feeds it. */
    private final Group[] groups;
    private final int[] groupOf;
    /** The groups that link i feeds are {@code fed[fedStart[i]]} to {@code fed[fedStart[i + 1] - 1]}. */
    private final int[] fedStart;
    private final int[] fed;
    private final long[] room;
    private final long[] weight;
    private final long[] out;
    /** For each link that sends on: whose turn it is to get the odd ones. */
    private final int[] turns;

    /** Set before {@link #solve()}: what each link could give in this tick, and what the block it sits on could take. */
    public final long[] supply;
    public final long[] demand;
    /** Read after {@link #solve()}: what each link gives and gets, and what its beam carries: over 0 from its parent to it. */
    public final long[] taken;
    public final long[] given;
    public final long[] flow;

    /**
     * @param parent the link each link's beam goes to, lower than the link's own number; -1 where a tree starts
     * @param cap    the most each link's beam to its parent carries in a tick
     * @param onward whether that beam is the parent's, a Receive link, and carries power only from it
     * @param source whether each link gives power
     * @param sink   whether each link takes power
     */
    public BeamTree(int[] parent, long[] cap, boolean[] onward, boolean[] source, boolean[] sink) {
        size = parent.length;
        this.parent = parent.clone();
        this.cap = cap.clone();
        this.sink = sink.clone();
        groupOf = new int[size];
        fedStart = new int[size + 1];
        int count = 0;
        for (int i = 0; i < size; i++) {
            if (parent[i] >= i) {
                throw new IllegalArgumentException("link " + i + " hangs on " + parent[i]);
            }
            boolean first = parent[i] < 0 || onward[i];
            groupOf[i] = first ? count++ : groupOf[parent[i]];
            if (first && parent[i] >= 0) {
                fedStart[parent[i] + 1]++;
            }
        }
        int most = 0;
        for (int i = 0; i < size; i++) {
            most = Math.max(most, fedStart[i + 1]);
            fedStart[i + 1] += fedStart[i];
        }
        fed = new int[fedStart[size]];
        int[] next = fedStart.clone();
        List<List<Integer>> members = new ArrayList<>(count);
        int[] inGroup = new int[size];
        for (int i = 0; i < size; i++) {
            if (groupOf[i] == members.size()) {
                members.add(new ArrayList<>(1));
                if (parent[i] >= 0) {
                    fed[next[parent[i]]++] = groupOf[i];
                }
            }
            inGroup[i] = members.get(groupOf[i]).size();
            members.get(groupOf[i]).add(i);
        }
        groups = new Group[count];
        for (int g = 0; g < count; g++) {
            groups[g] = group(members.get(g), inGroup, source, sink);
        }
        room = new long[most];
        weight = new long[most];
        Arrays.fill(weight, 1L);
        out = new long[most];
        turns = new int[size];
        if (count == 1 && groups[0].flow != null) {
            // Nobody sends on: there is only the one group, and its sums are the sums.
            BeamFlow all = groups[0].flow;
            supply = all.supply;
            demand = all.demand;
            taken = all.taken;
            given = all.given;
            flow = all.flow;
        } else {
            supply = new long[size];
            demand = new long[size];
            taken = new long[size];
            given = new long[size];
            flow = new long[size];
        }
    }

    private Group group(List<Integer> members, int[] inGroup, boolean[] source, boolean[] sink) {
        Group group = new Group();
        int count = members.size();
        group.links = members.stream().mapToInt(Integer::intValue).toArray();
        int entry = group.links[0];
        boolean isFed = parent[entry] >= 0;
        group.most = new long[count];
        group.most[0] = isFed ? Math.max(0L, cap[entry]) : 0L;
        int[] parents = new int[count];
        long[] caps = new long[count];
        boolean[] sources = new boolean[count];
        boolean[] sinks = new boolean[count];
        for (int k = 0; k < count; k++) {
            int i = group.links[k];
            parents[k] = k == 0 ? -1 : inGroup[parent[i]];
            caps[k] = k == 0 ? 0L : Math.max(0L, cap[i]);
            if (k > 0) {
                group.most[k] += caps[k];
                group.most[parents[k]] += caps[k];
            }
            // What comes in from outside is given by the first link.
            sources[k] = source[i] || k == 0 && isFed;
            // One that sends on takes for those behind it, also when its own block takes nothing.
            sinks[k] = sink[i] || fedStart[i + 1] > fedStart[i];
        }
        if (count > 1 || source[entry]) {
            group.flow = new BeamFlow(parents, caps, sources, sinks);
        }
        return group;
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

    /** The Receive link that sends on to the group {@code link} is in, or -1. */
    int feeder(int link) {
        return parent[groups[groupOf[link]].links[0]];
    }

    /** Looks through {@link #demand}: after this, {@link #wanted} knows which groups have use for power. */
    void look() {
        for (Group group : groups) {
            group.wants = false;
        }
        for (int i = 0; i < size; i++) {
            if (demand[i] > 0 && sink[i]) {
                groups[groupOf[i]].wants = true;
            }
        }
        for (int g = groups.length - 1; g > 0; g--) {
            int entry = groups[g].links[0];
            if (groups[g].wants && parent[entry] >= 0) {
                groups[groupOf[parent[entry]]].wants = true;
            }
        }
    }

    /** Whether a block in reach of what {@code link} gives had room when it was last looked at. */
    boolean wanted(int link) {
        return groups[groupOf[link]].wants;
    }

    /** Works out {@link #taken}, {@link #given} and {@link #flow} from {@link #supply} and {@link #demand}. Returns all that moves. */
    public long solve() {
        if (groups.length == 1 && groups[0].flow != null) {
            return groups[0].flow.solve();
        }
        // From the ends in: what each group could take from the beam that feeds it.
        for (int g = groups.length - 1; g >= 0; g--) {
            Group group = groups[g];
            int entry = group.links[0];
            group.in = 0;
            long wants;
            if (group.flow == null) {
                wants = use(entry);
            } else {
                for (int k = 0; k < group.links.length; k++) {
                    int i = group.links[k];
                    group.flow.supply[k] = supply[i];
                    group.flow.demand[k] = Math.min(group.most[k], use(i));
                }
                wants = parent[entry] >= 0 ? group.flow.wanted() : 0;
            }
            group.open = parent[entry] >= 0 ? Math.min(Math.max(0L, cap[entry]), wants) : 0;
        }
        // And from where it is made out to the ends.
        long total = 0;
        for (Group group : groups) {
            int entry = group.links[0];
            flow[entry] = group.in;
            if (group.flow == null) {
                taken[entry] = 0;
                total += hand(entry, group.in);
                continue;
            }
            // All that comes in is used here or further on: no more was asked for.
            group.flow.supply[0] = Math.max(0L, supply[entry]) + group.in;
            group.flow.solve();
            for (int k = 0; k < group.links.length; k++) {
                int i = group.links[k];
                taken[i] = group.flow.taken[k];
                if (k > 0) {
                    flow[i] = group.flow.flow[k];
                }
                total += hand(i, group.flow.given[k]);
            }
            taken[entry] -= group.in;
        }
        return total;
    }

    /** What a link has use for: its own block, and all that hang on the beams it sends on over. */
    private long use(int link) {
        long use = sink[link] ? Math.max(0L, demand[link]) : 0L;
        for (int k = fedStart[link]; k < fedStart[link + 1]; k++) {
            use += groups[fed[k]].open;
        }
        return use;
    }

    /** Its own block first, and what is left in even shares over its beams. Returns what its own block gets. */
    private long hand(int link, long amount) {
        long own = sink[link] ? Math.min(amount, Math.max(0L, demand[link])) : 0L;
        given[link] = own;
        int from = fedStart[link];
        int count = fedStart[link + 1] - from;
        if (count > 0 && amount > own) {
            for (int k = 0; k < count; k++) {
                room[k] = groups[fed[from + k]].open;
            }
            turns[link] = BeamFlow.after(turns[link], BeamFlow.fill(amount - own, room, weight, out, count, turns[link]));
            for (int k = 0; k < count; k++) {
                groups[fed[from + k]].in = out[k];
            }
        }
        return own;
    }
}
