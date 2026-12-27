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
        return known(link) && world(link.getLevel()).aimedAt.containsKey(link.getBlockPos().asLong());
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

    /** Whether the two are joined already, straight or over other links. */
    static boolean joinedTo(BeamLinkBlockEntity one, BeamLinkBlockEntity other) {
        // The second look may be the one that finds the network, so the first is asked for again.
        of(one);
        return of(other) == of(one);
    }

    /** The Receive link that sends on to {@code link}, or to those it shares its power with. Null when none does. */
    @Nullable
    static BeamLinkBlockEntity feeder(BeamLinkBlockEntity link) {
        return of(link).feeder(link);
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
     * Goes from link to link over the beams, from {@code start}, and makes trees of what it finds ({@link BeamPlan}). The links are
     * put in the order of their places first, so it does not matter which of them ticked first or was loaded first: the trees are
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
        BeamLinkBlockEntity[] links = new BeamLinkBlockEntity[size];
        BeamLinkBlockEntity[] beamOwner = new BeamLinkBlockEntity[size];
        int[] beamSlot = new int[size];
        long[] cap = new long[size];
        boolean[] source = new boolean[size];
        LongOpenHashSet givers = new LongOpenHashSet();
        for (int i = 0; i < size; i++) {
            links[i] = sorted[plan.order[i]];
            source[i] = send[plan.order[i]];
            if (source[i]) {
                givers.add(links[i].hostPos().asLong());
            }
            int beam = plan.beam[i];
            beamSlot[i] = -1;
            if (beam >= 0) {
                beamOwner[i] = sorted[from[beam]];
                beamSlot[i] = slot[beam];
                cap[i] = WrightsConfig.beamLinkPerTick(beamOwner[i].tier());
            }
        }
        boolean[] sink = new boolean[size];
        for (int i = 0; i < size; i++) {
            // A network does not feed the block it takes from: that would only move power round.
            sink[i] = !source[i] && !givers.contains(links[i].hostPos().asLong());
        }
        return new BeamNet(level, links, plan.parent, cap, plan.onward, source, sink, beamOwner, beamSlot, search.away.toArray(new BlockPos[0]));
    }
}
