package com.wrights.power;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.energy.IEnergyStorage;

import com.wrights.WrightsConfig;

/**
 * One network of Beam Links: all the links that are joined to each other, straight or over other links, and are loaded. It is
 * found once and kept until something about it changes ({@link BeamNets}). Once in a tick, when the first of its links ticks, it
 * asks every Send link what the block it sits on lets go of and every Receive link what its block has room for, works out who
 * gets what ({@link BeamFlow}), and moves it, all the way to the last link in the same tick. It holds no power itself.
 */
final class BeamNet {
    /** Ticks a network that moved nothing waits before it looks again: every tick at first, then less and less often. */
    private static final int SOON = 20;
    private static final int LATER = 200;
    private static final int SLOW = 4;
    private static final int SLOWEST = 10;
    /** Ticks between two looks at the settings it was built with. */
    private static final int LOOK_EVERY = 20;

    /** Links of one kind that sit on the same block, and what is used to part its power between them. */
    private static final class Shared {
        final int[] links;
        final long[] room;
        final long[] weight;
        final long[] part;

        Shared(int[] links) {
            this.links = links;
            room = new long[links.length];
            weight = new long[links.length];
            part = new long[links.length];
            Arrays.fill(weight, 1L);
        }
    }

    private final ServerLevel level;
    private final BeamLinkBlockEntity[] links;
    private final BeamFlow flow;
    private final boolean[] source;
    private final boolean[] sink;
    /** For each beam: which it is of the beams of the link it comes from. */
    private final int[] beamSlot;
    /** The most that goes in or out at each link's own block in a tick: what all the beams from a Send link, or to a Receive link, carry together. */
    private final int[] most;
    private final IEnergyStorage[] store;
    /** What each Send link has put in the pot in this pass. */
    private final int[] paid;
    /** The Send links that share a block with another Send link, and the Receive links that do so. */
    private final List<Shared> sharedFrom;
    private final List<Shared> sharedInto;
    /** Each chunk that has a link or a block one sits on, and whether that chunk was loaded when this was found. */
    private final long[] chunks;
    private final boolean[] loaded;
    /**
     * Whether the game runs the machines in each of those chunks now. Where it does not, no block is asked for anything: a machine
     * that is given power says that it must be saved, and that alone keeps its chunk loaded for as long as it goes on.
     */
    private final boolean[] runs;
    /** For each link: which of the chunks the block it sits on is in. It may be in another one than the link. */
    private final int[] hostChunk;
    /** Links that belong to it but were not loaded when it was found. */
    private final BlockPos[] away;
    private final long[] through;
    private final long[] onward;
    private final int sinks;
    /** With nothing that gives or nothing that takes, there is never anything to do. */
    private final boolean inert;
    private final int[] settings;
    private boolean dead;
    /** True while it moves power: what comes back into one of its links then, round a ring of cables, is refused. */
    private boolean busy;
    /** Whether it has asked which Receive links have room. Until it has, a Send link takes in what comes. */
    private boolean asked;
    private long lastPass = Long.MIN_VALUE;
    private long waitUntil = Long.MIN_VALUE;
    private int idle;
    private long looked = Long.MIN_VALUE / 2;

    BeamNet(ServerLevel level, BeamLinkBlockEntity[] links, BeamFlow flow, boolean[] source, boolean[] sink, int[] beamSlot, BlockPos[] away) {
        this.level = level;
        this.links = links;
        this.source = source;
        this.sink = sink;
        this.beamSlot = beamSlot;
        this.away = away;
        this.flow = flow;
        int size = links.length;
        long[] beams = new long[size];
        int takers = 0;
        for (int b = 0; b < flow.beams(); b++) {
            if (source[flow.from(b)]) {
                beams[flow.from(b)] += flow.cap(b);
            }
            if (!source[flow.to(b)]) {
                beams[flow.to(b)] += flow.cap(b);
            }
        }
        for (boolean one : sink) {
            takers += one ? 1 : 0;
        }
        most = new int[size];
        hostChunk = new int[size];
        Long2IntLinkedOpenHashMap places = new Long2IntLinkedOpenHashMap();
        for (int i = 0; i < size; i++) {
            most[i] = (int) Math.min(Integer.MAX_VALUE, beams[i]);
            places.putIfAbsent(ChunkPos.asLong(links[i].getBlockPos()), places.size());
            long host = ChunkPos.asLong(links[i].hostPos());
            places.putIfAbsent(host, places.size());
            hostChunk[i] = places.get(host);
        }
        chunks = places.keySet().toLongArray();
        loaded = new boolean[chunks.length];
        runs = new boolean[chunks.length];
        for (int i = 0; i < chunks.length; i++) {
            loaded[i] = isLoaded(chunks[i]);
        }
        sharedFrom = shared(links, source);
        sharedInto = shared(links, sink);
        sinks = takers;
        boolean gives = false;
        for (boolean one : source) {
            gives |= one;
        }
        inert = takers == 0 || !gives;
        store = new IEnergyStorage[size];
        paid = new int[size];
        through = new long[size];
        onward = new long[size];
        settings = settings();
    }

    /** The links of that kind that sit on the same block as another one of them. */
    private static List<Shared> shared(BeamLinkBlockEntity[] links, boolean[] kind) {
        Long2ObjectLinkedOpenHashMap<IntArrayList> on = new Long2ObjectLinkedOpenHashMap<>();
        for (int i = 0; i < links.length; i++) {
            if (kind[i]) {
                on.computeIfAbsent(links[i].hostPos().asLong(), key -> new IntArrayList(1)).add(i);
            }
        }
        List<Shared> all = new ArrayList<>();
        for (IntArrayList some : on.values()) {
            if (some.size() > 1) {
                all.add(new Shared(some.toIntArray()));
            }
        }
        return all;
    }

    private static int[] settings() {
        return new int[] {WrightsConfig.beamLinkPerTick(1), WrightsConfig.beamLinkPerTick(2), WrightsConfig.beamLinkPerTick(3), WrightsConfig.beamLinkRange(1),
                WrightsConfig.beamLinkRange(2), WrightsConfig.beamLinkRange(3)};
    }

    int size() {
        return links.length;
    }

    BeamLinkBlockEntity link(int index) {
        return links[index];
    }

    /** Whether a Send link should take what a cable or a generator pushes into it: only while somebody it reaches had room for it. */
    boolean wants(BeamLinkBlockEntity link) {
        return sinks > 0 && has(link) && (!asked || flow.wanted(link.place));
    }

    private boolean has(BeamLinkBlockEntity link) {
        return link.place >= 0 && link.place < links.length && links[link.place] == link;
    }

    /** Whether a beam leads on from the link at {@code place}, so that power that waits there can go out again. */
    boolean leadsOn(int place) {
        return source[place] && most[place] > 0;
    }

    /** The most a Send link takes in a tick from what is beside it: what all the beams from it carry together. */
    int most(BeamLinkBlockEntity link) {
        return has(link) ? most[link.place] : 0;
    }

    boolean dead() {
        return dead;
    }

    void kill() {
        dead = true;
    }

    boolean busy() {
        return busy;
    }

    /** Power came into one of its links: it looks again in this tick or the next. */
    void wake() {
        idle = 0;
        waitUntil = Long.MIN_VALUE;
    }

    /** Its one go in a game tick. Later calls in the same tick do nothing. */
    void tick(long now) {
        if (dead || now == lastPass) {
            return;
        }
        lastPass = now;
        if (now - looked >= LOOK_EVERY || now < looked) {
            looked = now;
            if (!Arrays.equals(settings, settings()) || returned()) {
                // The limits or the reach were changed, or a link that was away is back: it is found anew.
                dead = true;
                return;
            }
        }
        if (now < waitUntil) {
            return;
        }
        if (pass(now) > 0) {
            idle = 0;
        } else {
            idle++;
            waitUntil = now + (idle < SOON ? 1 : idle < LATER ? SLOW : SLOWEST);
        }
    }

    /** For tests: one go now, whatever it did before in this tick. */
    void passNow(long now) {
        if (!dead) {
            lastPass = now;
            wake();
            pass(now);
        }
    }

    /** Whether a link that was not loaded is now. Most often it says so itself, but not when the game never quite let go of it. */
    private boolean returned() {
        for (BlockPos at : away) {
            if (level.isLoaded(at)) {
                return true;
            }
        }
        return false;
    }

    private boolean isLoaded(long chunk) {
        return level.getChunkSource().hasChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
    }

    /** Whether a chunk with a part of it has gone or come. A chunk on its way out may still be in memory, but may be saved already. */
    private boolean chunksChanged() {
        for (int i = 0; i < chunks.length; i++) {
            if (isLoaded(chunks[i]) != loaded[i]) {
                return true;
            }
            runs[i] = loaded[i] && level.shouldTickBlocksAt(chunks[i]);
        }
        return false;
    }

    /** The chunk is saved the next time the game saves. The game's own way to say so would also keep the chunk loaded. */
    static void saveLater(ServerLevel level, long chunk) {
        LevelChunk there = level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
        if (there != null) {
            there.setUnsaved(true);
        }
    }

    /**
     * Asks, works out and moves. Returns what was moved. All that time its Send links take nothing in: a cable that a Receive link
     * feeds, and that leads back to one of them, must not say it has room.
     */
    private long pass(long now) {
        if (inert || busy) {
            return 0;
        }
        if (chunksChanged()) {
            dead = true;
            return 0;
        }
        busy = true;
        try {
            return ask() && flow.solve() > 0 ? move(now) : 0;
        } finally {
            busy = false;
        }
    }

    /** What each Send link could give now, and what each Receive link could take. False when there is nothing to do. */
    private boolean ask() {
        int size = links.length;
        long[] supply = flow.supply;
        long[] demand = flow.demand;
        for (int i = 0; i < size; i++) {
            supply[i] = 0;
            demand[i] = 0;
            store[i] = null;
            if (most[i] <= 0 || !runs[hostChunk[i]]) {
                continue;
            }
            BeamLinkBlockEntity link = links[i];
            if (source[i]) {
                IEnergyStorage from = link.hostStore();
                if (from != null) {
                    supply[i] = Math.clamp(from.extractEnergy(most[i], true), 0, most[i]);
                    store[i] = supply[i] > 0 ? from : null;
                }
            } else if (sink[i]) {
                IEnergyStorage into = link.hostStore();
                if (into != null) {
                    demand[i] = Math.clamp(into.receiveEnergy(most[i], true), 0, most[i]);
                    store[i] = demand[i] > 0 ? into : null;
                }
            }
        }
        for (int k = 0; k < sharedFrom.size(); k++) {
            part(sharedFrom.get(k), supply, true);
        }
        for (int k = 0; k < sharedInto.size(); k++) {
            part(sharedInto.get(k), demand, false);
        }
        boolean gives = false;
        boolean takes = false;
        for (int i = 0; i < size; i++) {
            if (source[i]) {
                supply[i] = Math.min(most[i], supply[i] + links[i].carry());
                gives |= supply[i] > 0;
            } else {
                takes |= demand[i] > 0;
            }
        }
        flow.look();
        asked = true;
        return gives && takes;
    }

    /**
     * Each of the links on one block was told the same: all that the block has, or all the room in it. It is parted between them,
     * so that it is not counted once for each.
     */
    private void part(Shared shared, long[] said, boolean out) {
        long wish = 0;
        IEnergyStorage block = null;
        for (int k = 0; k < shared.links.length; k++) {
            int i = shared.links[k];
            shared.room[k] = said[i];
            wish += said[i];
            block = block == null ? store[i] : block;
        }
        if (block == null) {
            return;
        }
        int ask = (int) Math.min(Integer.MAX_VALUE, wish);
        BeamFlow.fill(Math.max(0, out ? block.extractEnergy(ask, true) : block.receiveEnergy(ask, true)), shared.room, shared.weight, shared.part, shared.links.length, 0);
        for (int k = 0; k < shared.links.length; k++) {
            said[shared.links[k]] = shared.part[k];
        }
    }

    /**
     * Takes what was worked out from the Send links and hands it to the Receive links. What a block takes less of than it said it
     * would goes back to the Send links it came from, no more to each than it gave. It waits there and goes out first in the next
     * tick, so it never piles up.
     */
    private long move(long now) {
        int size = links.length;
        long[] taken = flow.taken;
        long[] given = flow.given;
        long pot = 0;
        for (int i = 0; i < size; i++) {
            paid[i] = 0;
            if (taken[i] > 0) {
                int want = (int) taken[i];
                int own = links[i].takeCarry(want);
                if (want > own && store[i] != null) {
                    own += Math.clamp(store[i].extractEnergy(want - own, false), 0, want - own);
                }
                paid[i] = own;
                pot += own;
            }
        }
        boolean touched = pot > 0;
        long moved = 0;
        for (int i = 0; i < size && pot > 0; i++) {
            if (given[i] > 0 && store[i] != null) {
                int give = (int) Math.min(pot, given[i]);
                int took = Math.clamp(store[i].receiveEnergy(give, false), 0, give);
                pot -= took;
                moved += took;
            }
        }
        for (int i = size - 1; i >= 0 && pot > 0; i--) {
            int back = (int) Math.min(pot, paid[i]);
            links[i].addCarry(back);
            pot -= back;
        }
        if (touched) {
            // What gave and what took are saved together, or a chunk that is unloaded now would come back as it was before.
            for (long chunk : chunks) {
                saveLater(level, chunk);
            }
        }
        if (moved <= 0) {
            return 0;
        }
        // What the links and the beams show: each beam that carried power, and what went through each link.
        for (int i = 0; i < size; i++) {
            through[i] = taken[i];
            onward[i] = 0;
        }
        for (int b = 0; b < beamSlot.length; b++) {
            long carried = flow.flow[b];
            if (carried > 0) {
                through[flow.to(b)] += carried;
                onward[flow.from(b)] += carried;
                links[flow.from(b)].beamCarried(beamSlot[b], now);
            }
        }
        for (int i = 0; i < size; i++) {
            if (through[i] > 0) {
                links[i].passed(through[i], onward[i], now);
            }
        }
        return moved;
    }
}
