package com.wrights.ore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsMod;
import com.wrights.blueprint.MineLaunch;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.dig.DigMode;
import com.wrights.job.BuildJob;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;

/**
 * Sends wrights to mine the ores on a player's map, one job for each chunk and the nearest first. Each chunk is read once
 * more before its job starts, so the job takes what is there now and the map is put right on the way.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class OreDig {
    /**
     * What to mine.
     *
     * @param most  how many blocks at the most in all
     * @param crew  who may go, or null for what the player chose for this kind of job
     * @param quiet the player did not press anything just now, so there is no message and no sound
     */
    public record Wish(List<String> kinds, DigMode mode, int drones, int most, @Nullable CrewChoice crew, boolean quiet) {
        public Wish {
            kinds = List.copyOf(kinds);
        }
    }

    /**
     * What came of it.
     *
     * @param ids  the jobs it started
     * @param away chunks that were not loaded
     * @param full the player has no room for more jobs
     * @param barred there is ore, and none of it may be dug
     */
    public record Outcome(List<UUID> ids, int blocks, int away, boolean full, boolean barred) {
        public int jobs() {
            return ids.size();
        }
    }

    /** The port with the standing order that a job is being started for now, or null. */
    @Nullable
    static GlobalPos ordered;

    private static final class Request {
        private final ServerPlayer player;
        private final ServerLevel level;
        private final Wish wish;
        private final Deque<ChunkPos> left;
        private final Consumer<UUID> launched;
        private final Consumer<Outcome> done;
        @Nullable
        private OreSurvey.Reading reading;
        private final List<UUID> jobs = new ArrayList<>();
        private int blocks;
        private int away;
        private boolean barred;
        private boolean minable;

        private Request(ServerPlayer player, ServerLevel level, Wish wish, Collection<ChunkPos> chunks, Consumer<UUID> launched, Consumer<Outcome> done) {
            this.player = player;
            this.level = level;
            this.wish = wish;
            this.left = new ArrayDeque<>(chunks);
            this.launched = launched;
            this.done = done;
        }
    }

    private static final Map<GlobalPos, Request> REQUESTS = new HashMap<>();

    private OreDig() {
    }

    public static void reset() {
        REQUESTS.clear();
        ordered = null;
    }

    /** Whether the wrights of that port are being sent out now. */
    public static boolean busy(GlobalPos port) {
        return REQUESTS.containsKey(port);
    }

    /**
     * Starts it for the wrights of that port. False when it is at it already.
     *
     * @param chunks   in the order to mine them
     * @param launched gets each job as soon as it is there, long before the last one
     */
    static boolean start(ServerPlayer player, GlobalPos port, Wish wish, Collection<ChunkPos> chunks, Consumer<UUID> launched, Consumer<Outcome> done) {
        ServerLevel level = player.level().getServer().getLevel(port.dimension());
        return level != null && REQUESTS.putIfAbsent(port, new Request(player, level, wish, chunks, launched, done)) == null;
    }

    static void stop(GlobalPos port) {
        REQUESTS.remove(port);
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (var entry : List.copyOf(REQUESTS.entrySet())) {
            Request request = entry.getValue();
            Outcome outcome = request.player.hasDisconnected() || request.player.level().getServer() != server ? new Outcome(request.jobs, request.blocks, request.away, false, false) : step(entry.getKey(), request);
            if (outcome != null) {
                REQUESTS.remove(entry.getKey(), request);
                request.done.accept(outcome);
            }
        }
    }

    /** What came of it when it is over, or null while there is more to do. */
    @Nullable
    private static Outcome step(GlobalPos port, Request request) {
        if (request.reading == null) {
            ChunkPos chunk = request.blocks < request.wish.most ? request.left.poll() : null;
            if (chunk == null) {
                return new Outcome(request.jobs, request.blocks, request.away, false, request.barred && !request.minable);
            }
            // At the edge of what is loaded a chunk can be read, but nobody can work there.
            if (SurveyFleet.awake(request.level, chunk)) {
                request.reading = OreSurvey.read(request.level, chunk);
            } else {
                request.away++;
            }
            return null;
        }
        OreSurvey.Reading reading = request.reading;
        if (reading.failed()) {
            request.away++;
            request.reading = null;
        } else if (reading.ready()) {
            request.reading = null;
            UUID player = request.player.getUUID();
            List<BlockPos> ores = new ArrayList<>();
            for (String kind : request.wish.kinds) {
                for (BlockPos pos : reading.blocks(kind)) {
                    if (request.level.isLoaded(pos) && kind.equals(OreKinds.of(request.level.getBlockState(pos)))) {
                        ores.add(pos);
                    }
                }
            }
            reading.save(player);
            boolean minable = ores.stream().anyMatch(pos -> MineLaunch.minable(request.player, request.level, pos));
            request.minable |= minable;
            request.barred |= !minable && !ores.isEmpty();
            Set<UUID> before = jobs(request.player);
            if (request.wish.crew != null) {
                // Each of the jobs asks who goes, and gets the same answer.
                CrewBook.get(request.player.level().getServer()).answer(request.player, JobType.ORES, request.wish.crew);
            }
            IntSupplier launch = () -> MineLaunch.chunk(request.player, request.level, ores, request.wish.mode, request.wish.drones, request.wish.most - request.blocks);
            int taken;
            ordered = request.wish.quiet ? port : null;
            try {
                taken = request.wish.quiet ? Messages.quietly(launch) : launch.getAsInt();
            } finally {
                ordered = null;
            }
            if (taken < 0) {
                return new Outcome(request.jobs, request.blocks, request.away, true, false);
            }
            if (taken > 0) {
                jobs(request.player).stream().filter(job -> !before.contains(job)).forEach(job -> {
                    request.jobs.add(job);
                    request.launched.accept(job);
                });
                request.blocks += taken;
            }
        }
        return null;
    }

    private static Set<UUID> jobs(ServerPlayer player) {
        return SchematicLibrary.get(player.level().getServer()).jobsFor(player.getUUID()).stream().map(BuildJob::id).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
