package com.wrights.power;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import com.wrights.WrightsConfig;

/**
 * The Beam Link networks of every world. It knows every loaded link and which links beam to it, so the links that hang together
 * are found without looking through the world. A network is found when one of its links first ticks, and thrown away only when
 * something about it changes: a link is placed, broken, loaded or unloaded, two links are joined or parted, a link changes
 * between Send and Receive, or its owner's research changes its level. No chunk is ever loaded for it: a link in a chunk that
 * is not loaded is simply not part of the network until it is.
 */
public final class BeamNets {
    /** What is known of one world. */
    private static final class World {
        final Long2ObjectOpenHashMap<BeamLinkBlockEntity> links = new Long2ObjectOpenHashMap<>();
        /** For each place a beam goes to, loaded or not: the loaded links that beam there. */
        final Long2ObjectOpenHashMap<LongArrayList> aimedAt = new Long2ObjectOpenHashMap<>();
    }

    private static final Map<Level, World> WORLDS = new WeakHashMap<>();
    /** How many networks have been found since the game started, for tests and measurements. */
    private static long built;

    /** For measuring only: while it is held, the links do not tick by themselves. */
    private static boolean held;

    private BeamNets() {
    }

    public static boolean held() {
        return held;
    }

    public static void hold(boolean hold) {
        held = hold;
    }

    /** For tests and measuring: the tick of one link, as if the game time were {@code now}. */
    public static void tick(BeamLinkBlockEntity link, long now) {
        link.tick(link.getLevel(), link.getBlockPos(), link.getBlockState(), now);
    }

    /** For tests: lets the network of {@code link} move its power now, also when it has done so in this tick already. */
    public static void pass(BeamLinkBlockEntity link) {
        if (link.getLevel() instanceof ServerLevel level) {
            of(link).passNow(level.getGameTime());
        }
    }

    public static long built() {
        return built;
    }

    public static void reset() {
        WORLDS.clear();
        held = false;
    }

    private static World world(Level level) {
        return WORLDS.computeIfAbsent(level, key -> new World());
    }

    /** A link is in the world now: placed, or its chunk was loaded. */
    static void add(BeamLinkBlockEntity link) {
        if (!(link.getLevel() instanceof ServerLevel level)) {
            return;
        }
        World world = world(level);
        long at = link.getBlockPos().asLong();
        BeamLinkBlockEntity before = world.links.get(at);
        if (before == link && link.registered) {
            return;
        }
        if (before != null && before != link) {
            // Another one stood here, as when a chunk is loaded over what was there. Its beams go first, so that this one's stay.
            forget(world, before);
        }
        world.links.put(at, link);
        link.registered = true;
        List<BlockPos> targets = link.targets();
        for (int i = 0; i < targets.size(); i++) {
            aim(world, at, targets.get(i).asLong());
        }
        around(world, link);
    }

    /** A link is gone: broken, or its chunk was unloaded. */
    static void remove(BeamLinkBlockEntity link) {
        if (!link.registered || link.getLevel() == null) {
            return;
        }
        World world = WORLDS.get(link.getLevel());
        if (world == null) {
            link.registered = false;
            return;
        }
        long at = link.getBlockPos().asLong();
        if (world.links.get(at) == link) {
            world.links.remove(at);
        }
        forget(world, link);
        // Those that beam to it lose it too, also the ones a too short reach kept out of its network.
        around(world, link);
    }

    private static void forget(World world, BeamLinkBlockEntity link) {
        long at = link.getBlockPos().asLong();
        List<BlockPos> targets = link.targets();
        for (int i = 0; i < targets.size(); i++) {
            unaim(world, at, targets.get(i).asLong());
        }
        kill(link);
        link.registered = false;
    }

    /** {@code owner} beams to {@code target} now. */
    static void joined(BeamLinkBlockEntity owner, BlockPos target) {
        if (!known(owner)) {
            return;
        }
        World world = world(owner.getLevel());
        aim(world, owner.getBlockPos().asLong(), target.asLong());
        kill(owner);
        kill(world.links.get(target.asLong()));
    }

    /** {@code owner} no longer beams to {@code target}. */
    static void parted(BeamLinkBlockEntity owner, BlockPos target) {
        if (!known(owner)) {
            return;
        }
        World world = world(owner.getLevel());
        unaim(world, owner.getBlockPos().asLong(), target.asLong());
        kill(owner);
        kill(world.links.get(target.asLong()));
    }

    /** A link changed between Send and Receive, or its level changed. */
    static void changed(BeamLinkBlockEntity link) {
        if (known(link)) {
            around(world(link.getLevel()), link);
        }
    }

    /** Whether a link is in a world on the server. One that was placed in this tick is made known now. */
    private static boolean known(BeamLinkBlockEntity link) {
        if (!link.registered && link.getLevel() instanceof ServerLevel && !link.isRemoved()) {
            add(link);
        }
        return link.registered;
    }

    /** Throws away the network of a link, of the links it beams to and of the links that beam to it. */
    private static void around(World world, BeamLinkBlockEntity link) {
        kill(link);
        List<BlockPos> targets = link.targets();
        for (int i = 0; i < targets.size(); i++) {
            kill(world.links.get(targets.get(i).asLong()));
        }
        LongArrayList owners = world.aimedAt.get(link.getBlockPos().asLong());
        if (owners != null) {
            for (int i = 0; i < owners.size(); i++) {
                kill(world.links.get(owners.getLong(i)));
            }
        }
    }

    private static void kill(@Nullable BeamLinkBlockEntity link) {
        if (link != null && link.net != null) {
            link.net.kill();
            link.net = null;
        }
    }

    private static void aim(World world, long owner, long target) {
        LongArrayList owners = world.aimedAt.get(target);
        if (owners == null) {
            owners = new LongArrayList(2);
            world.aimedAt.put(target, owners);
        }
        if (!owners.contains(owner)) {
            owners.add(owner);
        }
    }

    private static void unaim(World world, long owner, long target) {
        LongArrayList owners = world.aimedAt.get(target);
        if (owners != null) {
            owners.rem(owner);
            if (owners.isEmpty()) {
                world.aimedAt.remove(target);
            }
        }
    }

    /** The network {@code link} is in, found now when it is not known. */
    static BeamNet of(BeamLinkBlockEntity link) {
        if (!link.registered) {
            add(link);
        }
        BeamNet net = link.net;
        if (net == null || net.dead()) {
            net = build((ServerLevel) link.getLevel(), world(link.getLevel()), link, true);
        }
        return net;
    }

    /** How many links there are in the network of {@code link}. */
    public static int size(BeamLinkBlockEntity link) {
        return link.getLevel() instanceof ServerLevel ? of(link).size() : 1;
    }

    private static boolean reaches(BeamLinkBlockEntity owner, BlockPos target) {
        BlockPos from = owner.getBlockPos();
        owner.settleTier();
        return BeamMath.inRange(target.getX() - from.getX(), target.getY() - from.getY(), target.getZ() - from.getZ(), WrightsConfig.beamLinkRange(owner.tier()));
    }

    /** Whether a link that is loaded beams to {@code link}. */
    static boolean aimedAt(BeamLinkBlockEntity link) {
        return aims(link) > 0;
    }

    /** How many loaded links beam to {@code link}. */
    public static int aims(BeamLinkBlockEntity link) {
        LongArrayList owners = known(link) ? world(link.getLevel()).aimedAt.get(link.getBlockPos().asLong()) : null;
        return owners == null ? 0 : owners.size();
    }

    /** The links that beam to {@code link}, as far as they are loaded. */
    static List<BeamLinkBlockEntity> owners(BeamLinkBlockEntity link) {
        List<BeamLinkBlockEntity> owners = new ArrayList<>();
        if (known(link)) {
            World world = world(link.getLevel());
            LongArrayList aimed = world.aimedAt.get(link.getBlockPos().asLong());
            for (int i = 0; aimed != null && i < aimed.size(); i++) {
                BeamLinkBlockEntity owner = world.links.get(aimed.getLong(i));
                if (owner != null) {
                    owners.add(owner);
                }
            }
        }
        return owners;
    }

    /**
     * Whether power that comes to {@code from} can go on to {@code to}, over any number of links that are loaded. A beam straight from
     * the one to the other does not count: that one is about to be turned round.
     */
    static boolean leads(BeamLinkBlockEntity from, BeamLinkBlockEntity to) {
        if (!known(from) || !known(to)) {
            return false;
        }
        World world = world(from.getLevel());
        long goal = to.getBlockPos().asLong();
        LongOpenHashSet seen = new LongOpenHashSet();
        List<BeamLinkBlockEntity> open = new ArrayList<>();
        open.add(from);
        seen.add(from.getBlockPos().asLong());
        for (int head = 0; head < open.size(); head++) {
            BeamLinkBlockEntity at = open.get(head);
            for (BlockPos target : at.targets()) {
                long next = target.asLong();
                if (next == goal && at != from) {
                    return true;
                }
                BeamLinkBlockEntity link = next == goal ? null : world.links.get(next);
                if (link != null && seen.add(next)) {
                    open.add(link);
                }
            }
        }
        return false;
    }

    /** The links that are being found, each with a number, and those that belong to them but are not loaded. */
    private static final class Search {
        final List<BeamLinkBlockEntity> found = new ArrayList<>();
        final Long2IntOpenHashMap index = new Long2IntOpenHashMap();
        final List<BlockPos> away = new ArrayList<>();

        Search() {
            index.defaultReturnValue(-1);
        }

        void add(BeamLinkBlockEntity link) {
            if (index.putIfAbsent(link.getBlockPos().asLong(), found.size()) < 0) {
                found.add(link);
            }
        }
    }

    /**
     * Goes from link to link over the beams, from {@code start}, and puts what it finds in order ({@link BeamPlan}). The links are
     * put in the order of their places first, so it does not matter which of them ticked first or was loaded first: what comes out is
     * always the same. A beam that would close a ring is left out, so power never goes round. A beam that is longer than its owner
     * reaches, or whose other end is not loaded, is left out and kept. A beam to a place where no link is any more is forgotten.
     */
    private static BeamNet build(ServerLevel level, World world, BeamLinkBlockEntity start, boolean again) {
        Search search = new Search();
        List<BeamLinkBlockEntity> found = search.found;
        search.add(start);
        // Every beam that carries: the link it belongs to, which of its beams it is, and the link it goes to.
        IntArrayList owners = new IntArrayList();
        IntArrayList slots = new IntArrayList();
        IntArrayList ends = new IntArrayList();
        List<BeamLinkBlockEntity> lostOwner = new ArrayList<>();
        List<BlockPos> lostTarget = new ArrayList<>();
        for (int head = 0; head < found.size(); head++) {
            BeamLinkBlockEntity at = found.get(head);
            List<BlockPos> targets = at.targets();
            for (int slot = 0; slot < targets.size(); slot++) {
                BlockPos target = targets.get(slot);
                if (!level.isLoaded(target)) {
                    search.away.add(target);
                    continue;
                }
                BeamLinkBlockEntity other = world.links.get(target.asLong());
                if (other == null || other.isRemoved()) {
                    if (!(level.getBlockEntity(target) instanceof BeamLinkBlockEntity there)) {
                        lostOwner.add(at);
                        lostTarget.add(target);
                        continue;
                    }
                    other = there;
                    if (!there.registered) {
                        add(there);
                    }
                }
                if (reaches(at, target)) {
                    search.add(other);
                    owners.add(head);
                    slots.add(slot);
                    ends.add(search.index.get(target.asLong()));
                }
            }
            LongArrayList aimed = world.aimedAt.get(at.getBlockPos().asLong());
            for (int i = 0; aimed != null && i < aimed.size(); i++) {
                BeamLinkBlockEntity owner = world.links.get(aimed.getLong(i));
                if (owner == null || owner.isRemoved() || search.index.get(aimed.getLong(i)) >= 0) {
                    continue;
                }
                if (!level.isLoaded(owner.getBlockPos())) {
                    search.away.add(owner.getBlockPos());
                } else if (owner.targets().contains(at.getBlockPos()) && reaches(owner, at.getBlockPos())) {
                    search.add(owner);
                }
            }
        }
        if (!lostOwner.isEmpty() && again) {
            // Forgetting a beam moves the others of that link, so it is done once more without it.
            for (int i = 0; i < lostOwner.size(); i++) {
                lostOwner.get(i).disconnect(lostTarget.get(i));
            }
            return build(level, world, start, false);
        }
        if (search.away.isEmpty() && turnOld(found, owners, ends)) {
            return build(level, world, start, again);
        }
        for (BeamLinkBlockEntity link : found) {
            if (link.mode() == BeamMode.SEND) {
                link.learnFrom(world.aimedAt.get(link.getBlockPos().asLong()));
            }
        }
        BeamNet net = plant(level, search, owners.toIntArray(), slots.toIntArray(), ends.toIntArray());
        for (int i = 0; i < net.size(); i++) {
            BeamLinkBlockEntity link = net.link(i);
            if (link.net != null) {
                link.net.kill();
            }
            link.net = net;
            link.place = i;
        }
        built++;
        return net;
    }

    /** Makes the network of the links that were found and the beams between them. */
    private static BeamNet plant(ServerLevel level, Search search, int[] owners, int[] slots, int[] ends) {
        int size = search.found.size();
        BeamLinkBlockEntity[] sorted = search.found.toArray(new BeamLinkBlockEntity[0]);
        Arrays.sort(sorted, Comparator.comparingLong(link -> link.getBlockPos().asLong()));
        // The number each link has now, for the one it was found with.
        int[] now = new int[size];
        boolean[] send = new boolean[size];
        for (int i = 0; i < size; i++) {
            now[search.index.get(sorted[i].getBlockPos().asLong())] = i;
            send[i] = sorted[i].mode() == BeamMode.SEND;
        }
        // The beams of each link follow each other in the order they were joined. Only the links have to be put in order.
        int beams = owners.length;
        int[] next = new int[size + 1];
        for (int owner : owners) {
            next[now[owner] + 1]++;
        }
        for (int i = 0; i < size; i++) {
            next[i + 1] += next[i];
        }
        int[] from = new int[beams];
        int[] to = new int[beams];
        int[] slot = new int[beams];
        for (int b = 0; b < beams; b++) {
            int at = next[now[owners[b]]]++;
            from[at] = now[owners[b]];
            to[at] = now[ends[b]];
            slot[at] = slots[b];
        }
        BeamPlan plan = new BeamPlan(send, from, to);
        int[] place = new int[size];
        BeamLinkBlockEntity[] links = new BeamLinkBlockEntity[size];
        boolean[] source = new boolean[size];
        LongOpenHashSet givers = new LongOpenHashSet();
        for (int i = 0; i < size; i++) {
            place[plan.order[i]] = i;
            links[i] = sorted[plan.order[i]];
            source[i] = send[plan.order[i]];
            if (source[i]) {
                givers.add(links[i].hostPos().asLong());
            }
        }
        boolean[] sink = new boolean[size];
        for (int i = 0; i < size; i++) {
            // Those that are sure to take what comes. Whether a block is filled or taken from is looked at in each pass: see BeamNet.
            sink[i] = !source[i] && !givers.contains(links[i].hostPos().asLong());
        }
        int used = 0;
        long[] cap = new long[beams];
        for (int b = 0; b < beams; b++) {
            if (plan.used[b]) {
                cap[used] = WrightsConfig.beamLinkPerTick(sorted[from[b]].tier());
                from[used] = place[from[b]];
                to[used] = place[to[b]];
                slot[used++] = slot[b];
            }
        }
        BeamFlow flow = new BeamFlow(size, Arrays.copyOf(from, used), Arrays.copyOf(to, used), Arrays.copyOf(cap, used));
        return new BeamNet(level, links, flow, source, sink, Arrays.copyOf(slot, used), search.away.toArray(new BlockPos[0]));
    }

    /**
     * Beams of a Send link from before beams had one way: power went over them wherever it was needed. They keep the way they were
     * joined, except one that comes from a link with no power at all to a link that has some, when somebody behind the first gets none
     * otherwise: that one always carried power the other way, and is turned round. Done once, when all of the network is loaded.
     * Returns whether any was turned.
     */
    private static boolean turnOld(List<BeamLinkBlockEntity> found, IntArrayList owners, IntArrayList ends) {
        boolean old = false;
        for (BeamLinkBlockEntity link : found) {
            old |= link.hasOld();
        }
        if (!old) {
            return false;
        }
        int[] from = owners.toIntArray();
        int[] to = ends.toIntArray();
        boolean[] powered = new boolean[found.size()];
        for (int i = 0; i < powered.length; i++) {
            powered[i] = found.get(i).mode() == BeamMode.SEND && found.get(i).mayGive();
        }
        spread(powered, from, to);
        boolean[] turned = new boolean[from.length];
        boolean any = false;
        for (int b = 0; b < from.length; b++) {
            BeamLinkBlockEntity owner = found.get(from[b]);
            BeamLinkBlockEntity target = found.get(to[b]);
            if (turned[b] || powered[from[b]] || !powered[to[b]] || !owner.old(target.getBlockPos()) || !reaches(target, owner.getBlockPos()) || !darkBehind(found, from, to, powered, b)) {
                continue;
            }
            int first = from[b];
            from[b] = to[b];
            to[b] = first;
            turned[b] = true;
            any = true;
            spread(powered, from, to);
            // One that was looked at before may be next to power now.
            b = -1;
        }
        for (int b = 0; b < from.length; b++) {
            if (turned[b]) {
                BeamLinkBlockEntity owner = found.get(to[b]);
                BeamLinkBlockEntity target = found.get(from[b]);
                owner.disconnect(target.getBlockPos());
                target.connect(owner.getBlockPos());
            }
        }
        for (BeamLinkBlockEntity link : found) {
            link.settleOld();
        }
        return any;
    }

    /** All that is behind one with power has power too. */
    private static void spread(boolean[] powered, int[] from, int[] to) {
        boolean more = true;
        while (more) {
            more = false;
            for (int b = 0; b < from.length; b++) {
                if (powered[from[b]] && !powered[to[b]]) {
                    powered[to[b]] = true;
                    more = true;
                }
            }
        }
    }

    /** Whether a Receive link that gets no power is joined to the link that beam {@code but} comes from, in any way but over that beam. */
    private static boolean darkBehind(List<BeamLinkBlockEntity> found, int[] from, int[] to, boolean[] powered, int but) {
        boolean[] seen = new boolean[powered.length];
        seen[from[but]] = true;
        boolean more = true;
        while (more) {
            more = false;
            for (int b = 0; b < from.length; b++) {
                if (b != but && seen[from[b]] != seen[to[b]]) {
                    seen[from[b]] = true;
                    seen[to[b]] = true;
                    more = true;
                }
            }
        }
        for (int i = 0; i < seen.length; i++) {
            if (seen[i] && !powered[i] && found.get(i).mode() == BeamMode.RECEIVE) {
                return true;
            }
        }
        return false;
    }
}
