package com.wrights.logistics;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

import com.wrights.crew.CrewChoice;

/**
 * What the player has said about carrying: which kinds of it are paused and who does them, for each network of ports,
 * and the routes they wrote themselves. A part of the {@link StorageLedger}, saved with it.
 */
public final class RouteBook {
    /** The most routes one network of ports has. */
    public static final int MOST = 32;
    private static final long DAY = 24_000L;

    /** How one kind of carrying goes. */
    public record Rule(boolean paused, CrewChoice who) {
        public static final Rule OPEN = new Rule(false, CrewChoice.EVERYONE);
    }

    /** Trips made on one day of the world. */
    private record Tally(long day, int trips) {
    }

    private final Runnable dirty;
    /** The same for every port of a network. It is kept with each of them, so it stays when one is taken away. */
    private final Map<GlobalPos, EnumMap<HaulKind, Rule>> rules = new LinkedHashMap<>();
    private final Map<UUID, LinkedHashMap<UUID, HaulRoute>> routes = new LinkedHashMap<>();
    /** By the id of a route, or by the port and the kind. */
    private final Map<Object, Tally> tallies = new HashMap<>();

    private record Work(GlobalPos port, HaulKind kind) {
    }

    RouteBook(Runnable dirty) {
        this.dirty = () -> {
            brought = null;
            dirty.run();
        };
    }

    /** By block, the routes that put things in through sides the player chose. Made anew after every change. */
    @Nullable
    private Map<GlobalPos, List<HaulRoute>> brought;

    /**
     * The routes that bring something to this block straight through some of its sides. What they bring is not taken out of it
     * again by its tags or by another route, so that nothing goes round and round.
     */
    List<HaulRoute> bringing(GlobalPos block) {
        if (routes.isEmpty()) {
            return List.of();
        }
        if (brought == null) {
            Map<GlobalPos, List<HaulRoute>> found = new HashMap<>();
            for (LinkedHashMap<UUID, HaulRoute> own : routes.values()) {
                for (HaulRoute route : own.values()) {
                    if (!route.paused() && route.targets().stream().anyMatch(HaulRoute.End::chosen)) {
                        route.legs().stream().filter(leg -> leg.targets().getFirst().chosen()).forEach(leg -> found.computeIfAbsent(leg.to(), key -> new ArrayList<>()).add(leg));
                    }
                }
            }
            brought = found;
        }
        return brought.getOrDefault(block, List.of());
    }

    // ------------------------------------------------------------------ what goes on by itself

    private static List<GlobalPos> network(MinecraftServer server, GlobalPos port) {
        List<BlockPos> with = SharedNets.with(server, port);
        return with.isEmpty() ? List.of(port) : with.stream().map(pos -> GlobalPos.of(port.dimension(), pos)).toList();
    }

    /** How that kind of carrying goes in the network of that port. Paused when it is for one of its ports, as when two networks have become one. */
    public Rule rule(MinecraftServer server, @Nullable GlobalPos port, HaulKind kind) {
        if (port == null || rules.isEmpty()) {
            return Rule.OPEN;
        }
        boolean paused = false;
        CrewChoice who = CrewChoice.EVERYONE;
        for (GlobalPos at : network(server, port)) {
            EnumMap<HaulKind, Rule> here = rules.get(at);
            Rule rule = here == null ? null : here.get(kind);
            if (rule != null) {
                paused |= rule.paused();
                who = who.equals(CrewChoice.EVERYONE) ? rule.who() : who;
            }
        }
        return new Rule(paused, who);
    }

    public boolean paused(MinecraftServer server, @Nullable GlobalPos port, HaulKind kind) {
        return rule(server, port, kind).paused();
    }

    /** Sets it for the whole network of that port. */
    public void setRule(MinecraftServer server, GlobalPos port, HaulKind kind, Rule rule) {
        for (GlobalPos at : network(server, port)) {
            EnumMap<HaulKind, Rule> here = rules.computeIfAbsent(at, key -> new EnumMap<>(HaulKind.class));
            if (rule.equals(Rule.OPEN)) {
                here.remove(kind);
            } else {
                here.put(kind, rule);
            }
            if (here.isEmpty()) {
                rules.remove(at);
            }
        }
        dirty.run();
    }

    void portGone(GlobalPos port) {
        if (rules.remove(port) != null) {
            dirty.run();
        }
    }

    // ------------------------------------------------------------------ the player's own routes

    /** That player's routes in the order they are tried. */
    public List<HaulRoute> routes(@Nullable UUID owner) {
        LinkedHashMap<UUID, HaulRoute> own = owner == null || routes.isEmpty() ? null : routes.get(owner);
        return own == null ? List.of() : List.copyOf(own.values());
    }

    @Nullable
    public HaulRoute route(@Nullable UUID owner, UUID id) {
        LinkedHashMap<UUID, HaulRoute> own = owner == null ? null : routes.get(owner);
        return own == null ? null : own.get(id);
    }

    /** Adds a route at the bottom, or changes the one with the same id where it is. */
    public void put(HaulRoute route) {
        routes.computeIfAbsent(route.owner(), key -> new LinkedHashMap<>()).put(route.id(), route);
        dirty.run();
    }

    public void remove(UUID owner, UUID id) {
        LinkedHashMap<UUID, HaulRoute> own = routes.get(owner);
        if (own != null && own.remove(id) != null) {
            tallies.remove(id);
            if (own.isEmpty()) {
                routes.remove(owner);
            }
            dirty.run();
        }
    }

    /** Moves a route so that it stands right before another one of the same player, and so is tried before it. */
    public void before(UUID owner, UUID id, UUID other) {
        LinkedHashMap<UUID, HaulRoute> own = routes.get(owner);
        if (own == null || id.equals(other) || !own.containsKey(id) || !own.containsKey(other)) {
            return;
        }
        List<HaulRoute> order = new ArrayList<>(own.values());
        HaulRoute moved = own.get(id);
        order.remove(moved);
        order.add(order.indexOf(own.get(other)), moved);
        own.clear();
        order.forEach(route -> own.put(route.id(), route));
        dirty.run();
    }

    /** Whether a route goes from this chest or to it. */
    boolean uses(GlobalPos chest) {
        return routes.values().stream().anyMatch(own -> own.values().stream().anyMatch(route -> route.uses(chest)));
    }

    /** The tag of a chest went over to the other half of it. */
    void chestMoved(GlobalPos old, GlobalPos now) {
        routes.keySet().forEach(owner -> chestMoved(owner, old, now));
    }

    /** A tagged chest of that player now stands somewhere else. */
    void chestMoved(UUID owner, GlobalPos old, GlobalPos now) {
        LinkedHashMap<UUID, HaulRoute> own = routes.get(owner);
        if (own != null && !old.equals(now)) {
            own.replaceAll((id, route) -> {
                HaulRoute next = route.moved(old, now);
                if (next != route) {
                    dirty.run();
                }
                return next;
            });
        }
    }

    // ------------------------------------------------------------------ trips today

    private static long day(MinecraftServer server) {
        return server.overworld().getDayTime() / DAY;
    }

    private static Object key(HaulTrip trip, HaulKind kind) {
        return trip.route() != null ? trip.route() : new Work(trip.port(), kind);
    }

    /** A wright has brought something. */
    void count(MinecraftServer server, HaulTrip trip, HaulKind kind) {
        long day = day(server);
        tallies.merge(key(trip, kind), new Tally(day, 1), (old, one) -> old.day() == day ? new Tally(day, old.trips() + 1) : one);
        dirty.run();
    }

    private int trips(MinecraftServer server, Object key) {
        Tally tally = tallies.get(key);
        return tally == null || tally.day() != day(server) ? 0 : tally.trips();
    }

    public int trips(MinecraftServer server, UUID route) {
        return trips(server, (Object) route);
    }

    /** In the whole network of that port. */
    public int trips(MinecraftServer server, GlobalPos port, HaulKind kind) {
        return network(server, port).stream().mapToInt(at -> trips(server, new Work(at, kind))).sum();
    }

    // ------------------------------------------------------------------ saving

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag ports = new ListTag();
        rules.forEach((port, kinds) -> kinds.forEach((kind, rule) -> {
            CompoundTag entry = new CompoundTag();
            ChestTag.writePos(entry, "port", port);
            entry.putString("kind", kind.id());
            entry.putBoolean("paused", rule.paused());
            entry.put("who", rule.who().save());
            ports.add(entry);
        }));
        tag.put("rules", ports);
        ListTag list = new ListTag();
        routes.values().forEach(own -> own.values().forEach(route -> list.add(route.save())));
        tag.put("routes", list);
        ListTag counts = new ListTag();
        tallies.forEach((key, tally) -> {
            CompoundTag entry = new CompoundTag();
            if (key instanceof Work work) {
                ChestTag.writePos(entry, "port", work.port());
                entry.putString("kind", work.kind().id());
            } else {
                entry.putUUID("route", (UUID) key);
            }
            entry.putLong("day", tally.day());
            entry.putInt("trips", tally.trips());
            counts.add(entry);
        });
        tag.put("trips", counts);
        return tag;
    }

    void load(CompoundTag tag) {
        brought = null;
        for (Tag each : tag.getList("rules", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            GlobalPos port = ChestTag.readPos(entry, "port");
            HaulKind kind = kind(entry);
            if (port != null && kind != null) {
                rules.computeIfAbsent(port, key -> new EnumMap<>(HaulKind.class)).put(kind, new Rule(entry.getBoolean("paused"), CrewChoice.load(entry.getCompound("who"))));
            }
        }
        for (Tag each : tag.getList("routes", Tag.TAG_COMPOUND)) {
            HaulRoute route = HaulRoute.load((CompoundTag) each);
            if (route != null) {
                routes.computeIfAbsent(route.owner(), key -> new LinkedHashMap<>()).put(route.id(), route);
            }
        }
        for (Tag each : tag.getList("trips", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            GlobalPos port = ChestTag.readPos(entry, "port");
            HaulKind kind = kind(entry);
            Object key = entry.hasUUID("route") ? entry.getUUID("route") : port != null && kind != null ? new Work(port, kind) : null;
            if (key != null) {
                tallies.put(key, new Tally(entry.getLong("day"), entry.getInt("trips")));
            }
        }
    }

    @Nullable
    private static HaulKind kind(CompoundTag entry) {
        for (HaulKind kind : HaulKind.values()) {
            if (kind.id().equals(entry.getString("kind"))) {
                return kind;
            }
        }
        return null;
    }
}
