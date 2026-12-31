package com.wrights.drone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.platform.Chunks;

/**
 * Loads the one chunk with a wrightport or a chest that something waits for, for a short time. The chunk does not tick: things in
 * it can be looked at and changed, but nothing in it runs and no other chunk is woken with it.
 *
 * <p>Who wants a chunk asks again and again until it is there. One that is no longer asked for is let go. There may only be a few at
 * a time, for each player and in all, and the others wait in line. Each has a ticket of its own with its own number, and only that
 * ticket is taken back, so a chunk that somebody else keeps loaded stays loaded.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class PortWake {
    public enum Answer {
        /** It is loaded, and may be used in this tick. */
        READY,
        /** It is on its way. Ask again. */
        LOADING,
        /** Too many others are woken now. Ask again. */
        IN_LINE,
        /** The server does not wake chunks, the player is not in the game, or it did not load. */
        NO
    }

    private static final TicketType<Long> TICKET = TicketType.create("wrights:port_wake", Long::compareTo);
    /** Kept so long after somebody last asked for it. */
    static final int KEEP_TICKS = 200;
    /** One that is only waited for is forgotten sooner. */
    private static final int FORGET_TICKS = 60;
    /** Used longer than this it goes to the end of the line when others wait. */
    static final int TURN_TICKS = 600;
    /** One that has not loaded by then is given up. Both in ticks and in time: a chunk is read beside the ticks, however fast or slow they go. */
    private static final int LOAD_TICKS = 200;
    /** So long one that was given up is left alone. */
    static final int REST_TICKS = 1200;
    private static final int LEFT_TICKS = 2;

    private record Place(ResourceKey<Level> dimension, long chunk) {
        static Place of(ServerLevel level, BlockPos pos) {
            return new Place(level.dimension(), Chunks.key(pos));
        }
    }

    private static final class Ask {
        private final UUID owner;
        private final int since;
        private int asked;
        /** The number of its ticket, or 0 while it waits in line. */
        private long ticket;
        private int granted;
        private final long sinceNanos = System.nanoTime();
        private long grantedNanos;

        private Ask(UUID owner, int now) {
            this.owner = owner;
            this.since = now;
            this.asked = now;
        }
    }

    /** In the order they asked. */
    private static final Map<Place, Ask> ASKS = new LinkedHashMap<>();
    private static final Map<Place, Integer> RESTS = new HashMap<>();
    /** The wrights of ports in chunks that are not loaded, as they were when the chunk went. After a restart none is known. */
    private static final Map<GlobalPos, Swarm> SLEEPING = new HashMap<>();
    /** When each was let go. The chunk itself goes a moment later. */
    private static final Map<Place, Integer> LEFT = new HashMap<>();
    private static long numbers;

    private PortWake() {
    }

    /** Whether that player's ports and chests may be woken now. */
    public static boolean may(MinecraftServer server, @Nullable UUID owner) {
        return owner != null && WrightsConfig.wakePorts() && server.getPlayerList().getPlayer(owner) != null;
    }

    /** The same for one place, that may have been given up a short while ago. */
    public static boolean may(ServerLevel level, @Nullable UUID owner, BlockPos pos) {
        return may(level.getServer(), owner) && !rests(Place.of(level, pos), level.getServer().getTickCount());
    }

    private static boolean rests(Place place, int now) {
        Integer until = RESTS.get(place);
        if (until != null && (now >= until || until > now + REST_TICKS)) {
            RESTS.remove(place);
            return false;
        }
        return until != null;
    }

    /** Whether the chunk is there without loading it. {@link Level#isLoaded} also says so while it is only on its way. */
    public static boolean here(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    /** Asks for the chunk of that place on behalf of that player. */
    public static Answer ask(ServerLevel level, UUID owner, BlockPos pos) {
        Place place = Place.of(level, pos);
        int now = level.getServer().getTickCount();
        Ask ask = ASKS.get(place);
        if (ask != null) {
            ask.asked = now;
        }
        if (here(level, pos)) {
            return Answer.READY;
        }
        if (!may(level, owner, pos)) {
            return Answer.NO;
        }
        if (ask == null) {
            ask = new Ask(owner, now);
            ASKS.put(place, ask);
        }
        // It gets its ticket at the end of the tick, if there is room.
        return ask.ticket == 0 && now - ask.since > 1 ? Answer.IN_LINE : Answer.LOADING;
    }

    /** How long that place has been asked for, in ticks. When the server hurries through its ticks, those that fit in the time. */
    public static int waited(ServerLevel level, BlockPos pos) {
        Ask ask = ASKS.get(Place.of(level, pos));
        return ask == null ? 0 : ticks(ask.since, ask.sinceNanos, level.getServer().getTickCount());
    }

    private static int ticks(int since, long nanos, int now) {
        return (int) Math.min(now - since, (System.nanoTime() - nanos) / 50_000_000L);
    }

    /** Still in use: keeps it if it is one that was woken. Returns whether it is. */
    public static boolean use(ServerLevel level, BlockPos pos) {
        Ask ask = ASKS.isEmpty() ? null : ASKS.get(Place.of(level, pos));
        if (ask != null) {
            ask.asked = level.getServer().getTickCount();
        }
        return ask != null;
    }

    /** Whether that chunk is held here, or was until just now, so that being loaded does not mean that anybody is near. */
    static boolean woken(ServerLevel level, BlockPos pos) {
        if (ASKS.isEmpty() && LEFT.isEmpty()) {
            return false;
        }
        Place place = Place.of(level, pos);
        Ask ask = ASKS.get(place);
        Integer left = LEFT.get(place);
        return ask != null && ask.ticket != 0 || left != null && Math.abs(level.getServer().getTickCount() - left) <= LEFT_TICKS;
    }

    /** No longer needed. */
    public static void done(ServerLevel level, BlockPos pos) {
        Place place = Place.of(level, pos);
        release(level.getServer(), place, ASKS.remove(place));
    }

    /** It takes too long. It is left alone for a while, so that nobody waits for it again at once. */
    public static void giveUp(ServerLevel level, BlockPos pos) {
        done(level, pos);
        RESTS.put(Place.of(level, pos), level.getServer().getTickCount() + REST_TICKS);
    }

    /** How many chunks are kept loaded now. @param owner for that player, or null for all */
    public static int held(@Nullable UUID owner) {
        return (int) ASKS.values().stream().filter(ask -> ask.ticket != 0 && (owner == null || owner.equals(ask.owner))).count();
    }

    /** Takes back what was woken for that player, who has left. */
    public static void leave(MinecraftServer server, UUID owner) {
        releaseAll(server, owner);
    }

    /** Takes back everything, before the server stops. */
    public static void stop(MinecraftServer server) {
        releaseAll(server, null);
    }

    public static void reset() {
        ASKS.clear();
        RESTS.clear();
        LEFT.clear();
        SLEEPING.clear();
    }

    private static void releaseAll(MinecraftServer server, @Nullable UUID owner) {
        for (Iterator<Map.Entry<Place, Ask>> all = ASKS.entrySet().iterator(); all.hasNext();) {
            Map.Entry<Place, Ask> each = all.next();
            if (owner == null || owner.equals(each.getValue().owner)) {
                all.remove();
                release(server, each.getKey(), each.getValue());
            }
        }
    }

    private static void release(MinecraftServer server, Place place, @Nullable Ask ask) {
        ServerLevel level = ask == null || ask.ticket == 0 ? null : server.getLevel(place.dimension);
        if (level != null) {
            // Its own number, so no other ticket goes with it.
            level.getChunkSource().removeRegionTicket(TICKET, Chunks.of(place.chunk), 0, ask.ticket);
            ask.ticket = 0;
            int now = server.getTickCount();
            LEFT.values().removeIf(left -> Math.abs(now - left) > LEFT_TICKS);
            LEFT.put(place, now);
        }
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (!ASKS.isEmpty()) {
            tick(event.getServer());
        }
    }

    /** Looks through all that are asked for, once a tick. */
    public static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        List<Map.Entry<Place, Ask>> line = new ArrayList<>();
        List<Place> late = new ArrayList<>();
        Map<UUID, Integer> each = new HashMap<>();
        int all = 0;
        for (Map.Entry<Place, Ask> entry : List.copyOf(ASKS.entrySet())) {
            Place place = entry.getKey();
            Ask ask = entry.getValue();
            ServerLevel level = server.getLevel(place.dimension);
            boolean there = level != null && here(level, Chunks.of(place.chunk).getWorldPosition());
            boolean failed = ask.ticket != 0 && !there && ticks(ask.granted, ask.grantedNanos, now) > LOAD_TICKS;
            if (level == null || failed || now - ask.asked > (ask.ticket != 0 && there ? KEEP_TICKS : FORGET_TICKS) || !may(server, ask.owner)) {
                ASKS.remove(place);
                release(server, place, ask);
                if (failed) {
                    RESTS.put(place, now + REST_TICKS);
                }
            } else if (ask.ticket == 0) {
                line.add(entry);
            } else {
                all++;
                each.merge(ask.owner, 1, Integer::sum);
                if (there && now - ask.granted > TURN_TICKS) {
                    late.add(place);
                }
            }
        }
        int most = WrightsConfig.wakePortsTotal();
        int one = WrightsConfig.wakePortsPlayer();
        for (Map.Entry<Place, Ask> entry : line) {
            Ask ask = entry.getValue();
            Place out = null;
            boolean own = each.getOrDefault(ask.owner, 0) >= one;
            if (own || all >= most) {
                // One that has had its turn makes room, if that is what keeps this one.
                out = late.stream().filter(place -> !own || ASKS.get(place).owner.equals(ask.owner)).findFirst().orElse(null);
                if (out == null) {
                    continue;
                }
                late.remove(out);
                Ask gone = ASKS.remove(out);
                release(server, out, gone);
                all--;
                each.merge(gone.owner, -1, Integer::sum);
            }
            ServerLevel level = server.getLevel(entry.getKey().dimension);
            ask.ticket = ++numbers;
            ask.granted = now;
            ask.grantedNanos = System.nanoTime();
            level.getChunkSource().addRegionTicket(TICKET, Chunks.of(entry.getKey().chunk), 0, ask.ticket);
            all++;
            each.merge(ask.owner, 1, Integer::sum);
        }
        if (RESTS.size() > 256) {
            RESTS.values().removeIf(until -> until <= now);
        }
    }

    // ------------------------------------------------------------------ who lives in the ports that sleep

    /** The wrights of a port that is not loaded, or null when they are not known. */
    @Nullable
    public static Swarm sleeping(ServerLevel level, BlockPos port) {
        return SLEEPING.get(GlobalPos.of(level.dimension(), port));
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        remember(event.getLevel() instanceof ServerLevel level ? level : null, event.getChunk() instanceof LevelChunk chunk ? chunk : null, true);
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!SLEEPING.isEmpty()) {
            remember(event.getLevel() instanceof ServerLevel level ? level : null, event.getChunk() instanceof LevelChunk chunk ? chunk : null, false);
        }
    }

    private static void remember(@Nullable ServerLevel level, @Nullable LevelChunk chunk, boolean sleeps) {
        if (level == null || chunk == null) {
            return;
        }
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            if (entity instanceof WrightportBlockEntity port && port.owner() != null) {
                GlobalPos at = GlobalPos.of(level.dimension(), port.getBlockPos().immutable());
                if (sleeps) {
                    SLEEPING.put(at, port.swarm());
                } else {
                    SLEEPING.remove(at);
                }
            }
        }
    }
}
