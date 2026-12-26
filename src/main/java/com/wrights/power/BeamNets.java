package com.wrights.power;

import java.util.ArrayList;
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
        /** For each place a beam goes to, loaded or not: the loaded Send links that beam there. */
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

    /**
     * Goes from link to link over the beams, from {@code start}, and makes a tree of what it finds: each link hangs on the one it
     * was first reached from. A beam between two links that are both in the tree already closes a ring and is left out, so power
     * never goes round. A beam that is longer than its owner reaches, or whose other end is not loaded, is left out and kept.
     * A beam to a place where no link is any more is forgotten.
     */
    private static BeamNet build(ServerLevel level, World world, BeamLinkBlockEntity start, boolean again) {
        List<BeamLinkBlockEntity> found = new ArrayList<>();
        Long2IntOpenHashMap index = new Long2IntOpenHashMap();
        index.defaultReturnValue(-1);
        IntArrayList parents = new IntArrayList();
        List<BeamLinkBlockEntity> owners = new ArrayList<>();
        IntArrayList slots = new IntArrayList();
        found.add(start);
        index.put(start.getBlockPos().asLong(), 0);
        parents.add(-1);
        owners.add(null);
        slots.add(-1);
        List<BlockPos> away = new ArrayList<>();
        List<BeamLinkBlockEntity> lostOwner = null;
        List<BlockPos> lostTarget = null;
        for (int head = 0; head < found.size(); head++) {
            BeamLinkBlockEntity at = found.get(head);
            if (at.mode() == BeamMode.SEND) {
                List<BlockPos> targets = at.targets();
                for (int slot = 0; slot < targets.size(); slot++) {
                    BlockPos target = targets.get(slot);
                    long place = target.asLong();
                    if (index.get(place) >= 0) {
                        continue;
                    }
                    if (!level.isLoaded(target)) {
                        away.add(target);
                        continue;
                    }
                    BeamLinkBlockEntity other = world.links.get(place);
                    if (other == null || other.isRemoved()) {
                        if (level.getBlockEntity(target) instanceof BeamLinkBlockEntity there) {
                            other = there;
                            if (!there.registered) {
                                add(there);
                            }
                        } else {
                            if (lostOwner == null) {
                                lostOwner = new ArrayList<>();
                                lostTarget = new ArrayList<>();
                            }
                            lostOwner.add(at);
                            lostTarget.add(target);
                            continue;
                        }
                    }
                    if (reaches(at, target)) {
                        index.put(place, found.size());
                        found.add(other);
                        parents.add(head);
                        owners.add(at);
                        slots.add(slot);
                    }
                }
            }
            LongArrayList aimed = world.aimedAt.get(at.getBlockPos().asLong());
            if (aimed == null) {
                continue;
            }
            for (int i = 0; i < aimed.size(); i++) {
                long place = aimed.getLong(i);
                BeamLinkBlockEntity owner = world.links.get(place);
                if (owner == null || owner.isRemoved() || owner.mode() != BeamMode.SEND || index.get(place) >= 0) {
                    continue;
                }
                if (!level.isLoaded(owner.getBlockPos())) {
                    away.add(owner.getBlockPos());
                    continue;
                }
                int slot = owner.targets().indexOf(at.getBlockPos());
                if (slot >= 0 && reaches(owner, at.getBlockPos())) {
                    index.put(place, found.size());
                    found.add(owner);
                    parents.add(head);
                    owners.add(owner);
                    slots.add(slot);
                }
            }
        }
        if (lostOwner != null && again) {
            // Forgetting a beam moves the others of that link, so the tree is made once more without it.
            for (int i = 0; i < lostOwner.size(); i++) {
                lostOwner.get(i).disconnect(lostTarget.get(i));
            }
            return build(level, world, start, false);
        }
        int size = found.size();
        BeamLinkBlockEntity[] links = found.toArray(new BeamLinkBlockEntity[0]);
        long[] cap = new long[size];
        boolean[] source = new boolean[size];
        boolean[] sink = new boolean[size];
        LongOpenHashSet givers = new LongOpenHashSet();
        for (int i = 0; i < size; i++) {
            source[i] = links[i].mode() == BeamMode.SEND;
            if (source[i]) {
                givers.add(links[i].hostPos().asLong());
            }
            if (i > 0) {
                cap[i] = WrightsConfig.beamLinkPerTick(owners.get(i).tier());
            }
        }
        for (int i = 0; i < size; i++) {
            // A network does not feed the block it takes from: that would only move power round.
            sink[i] = !source[i] && !givers.contains(links[i].hostPos().asLong());
        }
        BeamNet net = new BeamNet(level, links, parents.toIntArray(), cap, source, sink, owners.toArray(new BeamLinkBlockEntity[0]), slots.toIntArray(),
                away.toArray(new BlockPos[0]));
        for (int i = 0; i < size; i++) {
            BeamLinkBlockEntity link = links[i];
            if (link.net != null) {
                link.net.kill();
            }
            link.net = net;
            link.place = i;
        }
        built++;
        return net;
    }
}
