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
import com.wrights.platform.Chunks;

/**
 * One network of Beam Links: all the links that are joined to each other, straight or over other links, and are loaded. It is
 * found once and kept until something about it changes ({@link BeamNets}). Once in a tick, when the first of its links ticks, it
 * asks every Send link what the block it sits on lets go of and every Receive link what its block has room for, works out who
 * gets what ({@link BeamFlow}), and moves it, all the way to the last link in the same tick. It holds no power itself.
 * <p>
 * A Send link that gets power from another link, and sits on a machine or a Wrightport, is asked what that has room for, as a Receive
 * link is: in a row every machine is filled before anything goes on, whichever kind its link is.
 */
final class BeamNet {
    /** Ticks a network that moved nothing waits before it looks again: every tick at first, then less and less often. */
    private static final int SOON = 20;
    private static final int LATER = 200;
    private static final int SLOW = 4;
    private static final int SLOWEST = 10;
    /** Ticks between two looks at the settings it was built with. */
    private static final int LOOK_EVERY = 20;

    /** Links that sit on the same block, and what is used to part its power, or the room in it, between them. */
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
    /** Whether another link beams to it, also one that is not loaded now. */
    private final boolean[] fed;
    /** Whether the block of each link is filled in this pass, and not taken from. */
    private final boolean[] takes;
    /** For each beam: which it is of the beams of the link it comes from. */
    private final int[] beamSlot;
    /** What all the beams from each link carry together in a tick: no more is taken from the block of a Send link. */
    private final int[] most;
    /** What all the beams to each link carry together in a tick: no more goes into its own block. */
    private final int[] into;
    private final IEnergyStorage[] store;
    /** What each Send link has put in the pot in this pass. */
    private final int[] paid;
    /** The links that share a block with another link. */
    private final List<Shared> shared;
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
    /** Whether there is a Receive link that may take power. */
    private final boolean receivers;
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
        this.beamSlot = beamSlot;
        this.away = away;
        this.flow = flow;
        int size = links.length;
        long[] out = new long[size];
        long[] in = new long[size];
        for (int b = 0; b < flow.beams(); b++) {
            out[flow.from(b)] += flow.cap(b);
            in[flow.to(b)] += flow.cap(b);
        }
        most = new int[size];
        into = new int[size];
        fed = new boolean[size];
        takes = new boolean[size];
        hostChunk = new int[size];
        Long2IntLinkedOpenHashMap places = new Long2IntLinkedOpenHashMap();
        for (int i = 0; i < size; i++) {
            most[i] = (int) Math.min(Integer.MAX_VALUE, out[i]);
            into[i] = (int) Math.min(Integer.MAX_VALUE, in[i]);
            fed[i] = into[i] > 0 || source[i] && links[i].fedFromAway();
            places.putIfAbsent(Chunks.key(links[i].getBlockPos()), places.size());
            long host = Chunks.key(links[i].hostPos());
            places.putIfAbsent(host, places.size());
            hostChunk[i] = places.get(host);
        }
        chunks = places.keySet().toLongArray();
        loaded = new boolean[chunks.length];
        runs = new boolean[chunks.length];
        for (int i = 0; i < chunks.length; i++) {
            loaded[i] = isLoaded(chunks[i]);
        }
        shared = shared(links);
        boolean gives = false;
        boolean gets = false;
        boolean receives = false;
        for (int i = 0; i < size; i++) {
            gives |= source[i];
            gets |= into[i] > 0;
            receives |= sink[i];
        }
        receivers = receives;
        inert = !gets || !gives;
        store = new IEnergyStorage[size];
        paid = new int[size];
        through = new long[size];
        onward = new long[size];
        settings = settings();
    }

    /** The links that sit on the same block as another one. */
    private static List<Shared> shared(BeamLinkBlockEntity[] links) {
        Long2ObjectLinkedOpenHashMap<IntArrayList> on = new Long2ObjectLinkedOpenHashMap<>();
        for (int i = 0; i < links.length; i++) {
            on.computeIfAbsent(links[i].hostPos().asLong(), key -> new IntArrayList(1)).add(i);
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
        return has(link) && (asked ? flow.wanted(link.place) : receivers);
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

    /** What the block of each link could give now, or could take. False when there is nothing to do. */
    private boolean ask() {
        int size = links.length;
        long[] supply = flow.supply;
        long[] demand = flow.demand;
        look();
        for (int i = 0; i < size; i++) {
            supply[i] = 0;
            demand[i] = 0;
            IEnergyStorage on = store[i];
            if (on == null) {
                continue;
            }
            if (takes[i]) {
                demand[i] = into[i] <= 0 ? 0 : Math.clamp(on.receiveEnergy(into[i], true), 0, into[i]);
            } else if (source[i] && most[i] > 0) {
                supply[i] = Math.clamp(on.extractEnergy(most[i], true), 0, most[i]);
            }
            if (supply[i] + demand[i] <= 0) {
                store[i] = null;
            }
        }
        for (int k = 0; k < shared.size(); k++) {
            part(shared.get(k));
        }
        boolean gives = false;
        boolean gets = false;
        for (int i = 0; i < size; i++) {
            if (source[i]) {
                supply[i] = takes[i] ? links[i].carry() : Math.min(most[i], supply[i] + links[i].carry());
                gives |= supply[i] > 0;
            }
            gets |= demand[i] > 0;
        }
        flow.look();
        asked = true;
        return gives && gets;
    }

    /**
     * Finds the block of each link, and whether it is to be filled or taken from. A network does not feed a block it takes from: that
     * would only move power round.
     */
    private void look() {
        for (int i = 0; i < links.length; i++) {
            boolean use = runs[hostChunk[i]] && (source[i] ? fed[i] || most[i] > 0 : into[i] > 0);
            IEnergyStorage on = use ? links[i].hostStore() : null;
            store[i] = on;
            takes[i] = on != null && (!source[i] || fed[i] && links[i].fills(on));
        }
        for (int k = 0; k < shared.size(); k++) {
            int[] all = shared.get(k).links;
            boolean emptied = false;
            for (int i : all) {
                emptied |= source[i] && store[i] != null && !takes[i] && !links[i].onMachine(store[i]);
            }
            for (int i : all) {
                if (emptied && takes[i]) {
                    takes[i] = false;
                    store[i] = source[i] ? store[i] : null;
                }
            }
        }
    }

    /**
     * Each of the links on one block was told the same: all that the block has, or all the room in it. It is parted between them,
     * so that it is not counted once for each. A Send link on the way gets the room that the Receive links leave: they are where the
     * power comes in, so the block is full before anything goes on.
     */
    private void part(Shared some) {
        IEnergyStorage block = null;
        for (int i : some.links) {
            block = block == null ? store[i] : block;
        }
        if (block == null) {
            return;
        }
        long wish = wish(some, flow.supply, true);
        if (wish > 0) {
            hand(some, flow.supply, true, block.extractEnergy((int) Math.min(Integer.MAX_VALUE, wish), true));
        }
        long first = wish(some, flow.demand, false);
        long then = wish(some, flow.demand, true);
        if (first + then > 0) {
            long room = Math.max(0, block.receiveEnergy((int) Math.min(Integer.MAX_VALUE, first + then), true));
            hand(some, flow.demand, false, room);
            hand(some, flow.demand, true, Math.max(0, room - first));
        }
    }

    /** What the Send links, or the Receive links, on a block were told, all together. */
    private long wish(Shared some, long[] said, boolean sends) {
        long wish = 0;
        for (int i : some.links) {
            wish += source[i] == sends ? said[i] : 0;
        }
        return wish;
    }

    private void hand(Shared some, long[] said, boolean sends, long amount) {
        for (int k = 0; k < some.links.length; k++) {
            int i = some.links[k];
            some.room[k] = source[i] == sends ? said[i] : 0;
        }
        BeamFlow.fill(amount, some.room, some.weight, some.part, some.links.length, 0);
        for (int k = 0; k < some.links.length; k++) {
            if (source[some.links[k]] == sends) {
                said[some.links[k]] = some.part[k];
            }
        }
    }

    /**
     * Takes what was worked out from the Send links and hands it to the blocks that are filled. What a block takes less of than it said it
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
                if (want > own && store[i] != null && !takes[i]) {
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
