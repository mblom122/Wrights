package com.wrights.ore;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.blueprint.OreScan;
import com.wrights.platform.Chunks;
import com.wrights.platform.Levels;

/** Puts chunks in a player's ore map, and keeps the maps right when ores are dug or placed. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class OreSurvey {
    /** Ticks from an ore that was dug until its chunk is read again. More of them in that time cost nothing. */
    private static final int SOON = 20;
    /** The same when a block is gone and nobody said which: most often it was no ore. */
    private static final int LATER = 200;

    private static final OreReader READER = new OreReader(OreSurvey::loaded);
    /** When to read a stale chunk again. One without a time, as after a restart, is read at once. */
    private static final Map<OrePlace, Long> DUE = new HashMap<>();
    private static final Set<OrePlace> CORRECTING = new HashSet<>();
    /** Every reading somebody still holds. One that was given up is dropped by itself. */
    private static final Set<Reading> READINGS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private OreSurvey() {
    }

    /** A chunk that is being read, or is read and not in a map yet. */
    public static final class Reading {
        private final ServerLevel level;
        private final OrePlace place;
        private OreChunk ores;
        private Map<String, int[]> cells = Map.of();
        private boolean failed;
        private boolean touched;

        private Reading(ServerLevel level, OrePlace place) {
            this.level = level;
            this.place = place;
        }

        public boolean ready() {
            return ores != null;
        }

        /** Where the blocks of a kind are, one vein after another. */
        List<BlockPos> blocks(String kind) {
            ChunkPos chunk = place.pos();
            List<BlockPos> blocks = new java.util.ArrayList<>();
            for (int[] vein : Veins.of(cells.getOrDefault(kind, new int[0]))) {
                for (int cell : vein) {
                    blocks.add(chunk.getBlockAt(cell & 15, Levels.bottom(level) + (cell >> 8), cell >> 4 & 15));
                }
            }
            return blocks;
        }

        /** The chunk was not loaded all the way. */
        public boolean failed() {
            return failed;
        }

        /** Puts it in this player's map. When its ores changed since it was read, the map is put right soon after. */
        void save(UUID player) {
            READINGS.remove(this);
            OreLedger.get(level.getServer()).surveyed(player, place, ores, WrightsConfig.oreMapChunks());
            if (touched) {
                changed(level, place, SOON);
            }
        }
    }

    /** Reads a chunk, a little each tick. It is in no map before {@link Reading#save}. */
    static Reading read(ServerLevel level, ChunkPos chunk) {
        return read(level, chunk, reading -> {
        });
    }

    private static Reading read(ServerLevel level, ChunkPos chunk, Consumer<Reading> then) {
        Reading reading = new Reading(level, OrePlace.of(level, chunk));
        READINGS.add(reading);
        READER.add(level, reading.place, new OreReader.Result() {
            @Override
            public void read(OreChunk ores, Map<String, int[]> cells, boolean touched) {
                reading.cells = cells;
                read(ores, touched);
            }

            @Override
            public void read(OreChunk ores, boolean touched) {
                reading.ores = ores;
                reading.failed = ores == null;
                reading.touched |= touched;
                then.accept(reading);
            }
        });
        return reading;
    }

    /**
     * Reads a chunk and puts it in this player's map. {@code done} hears true when it is there, and false when the
     * chunk was not loaded all the way: then nothing is saved.
     */
    public static void survey(ServerLevel level, ChunkPos chunk, UUID player, Consumer<Boolean> done) {
        read(level, chunk, reading -> {
            if (reading.ready()) {
                reading.save(player);
            }
            done.accept(reading.ready());
        });
    }

    private static LevelChunk loaded(ServerLevel level, OrePlace place) {
        ChunkPos pos = place.pos();
        return level.getChunkSource().getChunkNow(Chunks.x(pos), Chunks.z(pos));
    }

    public static void reset() {
        READER.clear();
        READINGS.clear();
        DUE.clear();
        CORRECTING.clear();
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % SOON == 0) {
            correct(server);
        }
        READER.step();
    }

    /** Reads the stale chunks again that are loaded and have waited long enough. */
    private static void correct(MinecraftServer server) {
        OreLedger ledger = OreLedger.get(server);
        DUE.keySet().retainAll(ledger.stale());
        for (OrePlace place : ledger.stale()) {
            ResourceLocation dimension = ResourceLocation.tryParse(place.dimension());
            ServerLevel level = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (level == null || CORRECTING.contains(place) || DUE.getOrDefault(place, 0L) > server.getTickCount() || loaded(level, place) == null) {
                continue;
            }
            CORRECTING.add(place);
            // What changes from here on has its own wait.
            DUE.remove(place);
            READER.add(level, place, (ores, touched) -> {
                CORRECTING.remove(place);
                if (ores != null) {
                    ledger.correct(place, ores, touched);
                }
            });
        }
    }

    /** Ores in that chunk may have come or gone. Read again once, however often this is said before it is. */
    private static void changed(ServerLevel level, OrePlace place, int wait) {
        READER.touched(place);
        for (Reading reading : READINGS) {
            // One that is not read yet will see the change itself, or hears of it from the reader.
            reading.touched |= reading.ready() && reading.place.equals(place);
        }
        OreLedger ledger = OreLedger.get(level.getServer());
        if (ledger.known(place)) {
            ledger.stale(place);
            DUE.merge(place, (long) level.getServer().getTickCount() + wait, Math::min);
        }
    }

    private static void changed(LevelAccessor world, BlockPos pos, int wait) {
        // While a world is made there is no overworld yet to keep the maps in.
        if (world instanceof ServerLevel level && level.getServer().overworld() != null) {
            changed(level, OrePlace.of(level, Chunks.at(pos)), wait);
        }
    }

    /** A player, or a wright for one, digs a block. It is still there now. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (OreScan.ore(event.getState())) {
            changed(event.getLevel(), event.getPos(), SOON);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExplode(ExplosionEvent.Detonate event) {
        for (BlockPos pos : event.getAffectedBlocks()) {
            if (OreScan.ore(event.getLevel().getBlockState(pos))) {
                changed(event.getLevel(), pos, SOON);
            }
        }
    }

    /** Any other way a block goes or comes, such as another mod's quarry. An ore that is gone has left air. */
    @SubscribeEvent
    public static void onNotify(BlockEvent.NeighborNotifyEvent event) {
        boolean ore = OreScan.ore(event.getState());
        if (ore || event.getState().isAir()) {
            changed(event.getLevel(), event.getPos(), ore ? SOON : LATER);
        }
    }
}
