package com.wrights.drone;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;

/**
 * The wrights that moved between two placed ports, until both chunks are safely on the disk. The game saves each chunk by itself,
 * so a crash between the two would leave the wright in both ports or in none. A move is written to a file in the world's folder
 * before any chunk is saved after it. When the world starts again, each wright in the file is put right: it ends up in one port.
 *
 * <p>While a move is open, nothing else may change that wright in its port before both chunks are saved. See {@link #changing}.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class MoveLog {
    public static final String FILE = "wrights_moves.txt";
    /** A file that never got empty is written anew when it is this long. */
    private static final long LONG = 256 * 1024;

    @Nullable
    private static MoveLog current;

    /** One move. The two marks say that the chunk has been handed to the disk since. */
    private static final class Move {
        private final ResourceKey<Level> dimension;
        private final UUID owner;
        private final BlockPos from;
        private final BlockPos to;
        private final UUID wright;
        /** The wright with all it is, as it was when it moved. Null when it cannot be read any more. */
        @Nullable
        private final Swarm.Unit unit;
        private boolean fromSaved;
        private boolean toSaved;

        private Move(ResourceKey<Level> dimension, UUID owner, BlockPos from, BlockPos to, UUID wright, @Nullable Swarm.Unit unit) {
            this.dimension = dimension;
            this.owner = owner;
            this.from = from.immutable();
            this.to = to.immutable();
            this.wright = wright;
            this.unit = unit;
        }

        private boolean saved() {
            return fromSaved && toSaved;
        }
    }

    private final MinecraftServer server;
    private final Path path;
    @Nullable
    private FileChannel file;
    /** The open moves of each wright, the oldest first. */
    private final Map<UUID, List<Move>> open = new LinkedHashMap<>();
    /** Dimensions whose chunks are being written out now. */
    private final Set<ResourceKey<Level>> writing = new HashSet<>();
    /** Something was written that may not have reached the disk itself. */
    private boolean loose;
    private boolean ready;
    private boolean busy;

    private MoveLog(MinecraftServer server) {
        this.server = server;
        this.path = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE);
    }

    static MoveLog of(MinecraftServer server) {
        if (current == null || current.server != server) {
            current = new MoveLog(server);
        }
        return current;
    }

    // ------------------------------------------------------------------ moving

    /**
     * Moves a wright by {@code change}, and remembers it. When it cannot be written down nothing is moved.
     *
     * @return whether it moved
     */
    boolean move(ServerLevel level, UUID owner, Swarm.Unit unit, BlockPos from, BlockPos to, Runnable change) {
        Move move = new Move(level.dimension(), owner, from, to, unit.id(), unit);
        if (!ready || !write(line(move))) {
            return false;
        }
        open.computeIfAbsent(unit.id(), id -> new ArrayList<>()).add(move);
        busy = true;
        try {
            change.run();
        } finally {
            busy = false;
        }
        return true;
    }

    /** A port is about to hold these wrights instead. One that has just moved there and is changed or taken out is saved where it is first. */
    public static void changing(ServerLevel level, BlockPos port, Swarm now, Swarm next) {
        MoveLog log = current;
        if (log == null || log.busy || log.open.isEmpty() || log.server != level.getServer()) {
            return;
        }
        for (UUID wright : log.livingIn(level, port)) {
            if (!Objects.equals(now.unit(wright), next.unit(wright))) {
                log.settle(level, wright);
            }
        }
    }

    /** A port is about to be broken, and still stands. */
    public static void leaving(ServerLevel level, BlockPos port) {
        MoveLog log = current;
        if (log != null && log.server == level.getServer()) {
            log.livingIn(level, port).forEach(wright -> log.settle(level, wright));
        }
    }

    private List<UUID> livingIn(ServerLevel level, BlockPos port) {
        return open.values().stream().map(List::getLast).filter(move -> move.to.equals(port) && move.dimension.equals(level.dimension())).map(move -> move.wright).toList();
    }

    /** Saves every port that wright has been in, now, so that a crash from here on is the same as for one that never moved. */
    private void settle(ServerLevel level, UUID wright) {
        List<Move> moves = open.get(wright);
        if (moves == null || !force()) {
            return;
        }
        Set<ChunkPos> chunks = new LinkedHashSet<>();
        moves.forEach(move -> {
            chunks.add(Chunks.at(move.from));
            chunks.add(Chunks.at(move.to));
        });
        if (save(level, chunks)) {
            close(List.of(wright));
        }
    }

    private static boolean save(ServerLevel level, Collection<ChunkPos> chunks) {
        try {
            var map = level.getChunkSource().chunkMap;
            for (ChunkPos pos : chunks) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(Chunks.x(pos), Chunks.z(pos));
                // One that is not loaded was saved when it was put away.
                if (chunk != null) {
                    CompoundTag tag = ChunkSerializer.write(level, chunk);
                    NeoForge.EVENT_BUS.post(new ChunkDataEvent.Save(chunk, level, tag));
                    map.write(pos, tag);
                }
            }
            map.flushWorker();
            return true;
        } catch (RuntimeException e) {
            WrightsMod.LOGGER.error("Could not save the ports a wright moved between", e);
            return false;
        }
    }

    // ------------------------------------------------------------------ the chunks reach the disk

    @SubscribeEvent
    public static void onChunkSave(ChunkDataEvent.Save event) {
        MoveLog log = current;
        if (log == null || !(event.getLevel() instanceof ServerLevel level) || log.server != level.getServer()) {
            return;
        }
        if (log.loose) {
            log.force();
        }
        if (log.open.isEmpty()) {
            return;
        }
        ChunkPos chunk = event.getChunk().getPos();
        for (List<Move> moves : log.open.values()) {
            for (Move move : moves) {
                if (move.dimension.equals(level.dimension())) {
                    move.fromSaved |= chunk.equals(Chunks.at(move.from));
                    move.toSaved |= chunk.equals(Chunks.at(move.to));
                }
            }
        }
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MoveLog log = current;
        if (log == null || log.open.isEmpty() || log.server != event.getServer()) {
            return;
        }
        Map<ResourceKey<Level>, List<Move>> done = new LinkedHashMap<>();
        for (List<Move> moves : log.open.values()) {
            for (Move move : moves) {
                if (!move.saved()) {
                    break;
                }
                done.computeIfAbsent(move.dimension, dimension -> new ArrayList<>()).add(move);
            }
        }
        done.forEach(log::written);
    }

    /** Both chunks of these were handed over. They are done when the disk has them. */
    private void written(ResourceKey<Level> dimension, List<Move> moves) {
        ServerLevel level = server.getLevel(dimension);
        if (level == null || !(level.getChunkSource().chunkScanner() instanceof IOWorker worker) || !writing.add(dimension)) {
            return;
        }
        worker.synchronize(true).whenCompleteAsync((nothing, failed) -> {
            writing.remove(dimension);
            if (failed == null && current == this) {
                done(moves);
            }
        }, server);
    }

    private void done(List<Move> moves) {
        List<UUID> over = new ArrayList<>();
        for (Move move : moves) {
            List<Move> of = open.get(move.wright);
            if (of != null && of.remove(move) && of.isEmpty()) {
                over.add(move.wright);
            }
        }
        close(over);
    }

    // ------------------------------------------------------------------ the file

    private void close(Collection<UUID> wrights) {
        if (wrights.isEmpty()) {
            return;
        }
        wrights.forEach(open::remove);
        if (open.isEmpty()) {
            empty();
            return;
        }
        for (UUID wright : wrights) {
            CompoundTag tag = new CompoundTag();
            Nbt.putUUID(tag, "done", wright);
            write(tag);
        }
        try {
            if (file != null && file.size() > LONG) {
                rewrite();
            }
        } catch (IOException e) {
            WrightsMod.LOGGER.warn("Could not shorten {}", path, e);
        }
    }

    private CompoundTag line(Move move) {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "wright", move.wright);
        Nbt.putUUID(tag, "owner", move.owner);
        tag.putString("dim", Ids.of(move.dimension).toString());
        tag.put("from", Nbt.writeBlockPos(move.from));
        tag.put("to", Nbt.writeBlockPos(move.to));
        if (move.unit != null) {
            Swarm.UNIT_CODEC.encodeStart(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), move.unit).result().ifPresent(unit -> tag.put("unit", unit));
        }
        return tag;
    }

    private boolean write(CompoundTag line) {
        try {
            if (file == null) {
                Files.createDirectories(path.getParent());
                file = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
            }
            ByteBuffer bytes = ByteBuffer.wrap((line + "\n").getBytes(StandardCharsets.UTF_8));
            while (bytes.hasRemaining()) {
                file.write(bytes);
            }
            loose = true;
            return true;
        } catch (IOException e) {
            WrightsMod.LOGGER.error("Could not write to {}. Wrights stay in the port they live in", path, e);
            return false;
        }
    }

    private boolean force() {
        try {
            if (file != null) {
                file.force(true);
            }
            loose = false;
            return true;
        } catch (IOException e) {
            WrightsMod.LOGGER.error("Could not write to {}", path, e);
            return false;
        }
    }

    private void empty() {
        try {
            if (file != null) {
                file.truncate(0);
                loose = true;
            }
        } catch (IOException e) {
            WrightsMod.LOGGER.warn("Could not empty {}", path, e);
        }
    }

    /** Only the open moves, in a new file that takes the place of the old one in one step. */
    private void rewrite() throws IOException {
        StringBuilder text = new StringBuilder();
        open.values().forEach(moves -> moves.forEach(move -> text.append(line(move)).append('\n')));
        Path next = path.resolveSibling(FILE + ".new");
        try (FileChannel out = FileChannel.open(next, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer bytes = ByteBuffer.wrap(text.toString().getBytes(StandardCharsets.UTF_8));
            while (bytes.hasRemaining()) {
                out.write(bytes);
            }
            out.force(true);
        }
        if (file != null) {
            file.close();
            file = null;
        }
        Files.move(next, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }

    // ------------------------------------------------------------------ after a stop or a crash

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        current = null;
        of(event.getServer()).recover();
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        MoveLog log = current;
        current = null;
        if (log == null || log.server != event.getServer()) {
            return;
        }
        // The world is saved and its files are closed. What was not saved is looked at when it starts again.
        log.close(log.open.values().stream().filter(moves -> moves.stream().allMatch(Move::saved)).map(moves -> moves.getFirst().wright).toList());
        log.force();
        try {
            if (log.file != null) {
                log.file.close();
            }
        } catch (IOException e) {
            WrightsMod.LOGGER.warn("Could not close {}", log.path, e);
        }
    }

    private void recover() {
        Map<UUID, List<Move>> left = read();
        Map<ServerLevel, Set<ChunkPos>> changed = new LinkedHashMap<>();
        for (List<Move> moves : left.values()) {
            try {
                putRight(moves, changed);
            } catch (RuntimeException e) {
                open.put(moves.getLast().wright, moves);
                WrightsMod.LOGGER.error("Could not look after wright {}, which moved from one port to another", moves.getLast().wright, e);
            }
        }
        for (var each : changed.entrySet()) {
            if (!save(each.getKey(), each.getValue())) {
                open.putAll(left);
            }
        }
        ready = true;
        if (!left.isEmpty()) {
            try {
                // Those that could not be put right are kept for the next time.
                rewrite();
            } catch (IOException e) {
                WrightsMod.LOGGER.warn("Could not shorten {}", path, e);
            }
        }
    }

    private Map<UUID, List<Move>> read() {
        Map<UUID, List<Move>> left = new LinkedHashMap<>();
        List<String> lines;
        try {
            lines = Files.exists(path) ? new String(Files.readAllBytes(path), StandardCharsets.UTF_8).lines().toList() : List.of();
        } catch (IOException e) {
            WrightsMod.LOGGER.error("Could not read {}", path, e);
            return left;
        }
        for (int i = 0; i < lines.size(); i++) {
            try {
                CompoundTag tag = TagParser.parseTag(lines.get(i));
                if (Nbt.hasUUID(tag, "done")) {
                    left.remove(Nbt.getUUID(tag, "done"));
                    continue;
                }
                ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(Nbt.getString(tag, "dim")));
                Tag unit = tag.get("unit");
                UUID wright = Nbt.getUUID(tag, "wright");
                left.computeIfAbsent(wright, id -> new ArrayList<>()).add(new Move(dimension, Nbt.getUUID(tag, "owner"), Nbt.readBlockPos(tag, "from").orElseThrow(), Nbt.readBlockPos(tag, "to").orElseThrow(), wright,
                        unit == null ? null : Swarm.UNIT_CODEC.parse(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), unit).result().orElse(null)));
            } catch (Exception e) {
                // The last line may be cut off by the crash. No chunk was saved after it then, so there is nothing to put right.
                if (i < lines.size() - 1) {
                    WrightsMod.LOGGER.warn("Line {} of {} cannot be read", i + 1, path);
                }
            }
        }
        return left;
    }

    /** Leaves that wright in one port: the last one it moved to that has it. When none has it, it is put back into one. */
    private void putRight(List<Move> moves, Map<ServerLevel, Set<ChunkPos>> changed) {
        Move last = moves.getLast();
        ServerLevel level = server.getLevel(last.dimension);
        if (level == null) {
            throw new IllegalStateException("There is no " + Ids.of(last.dimension));
        }
        LinkedHashSet<BlockPos> places = new LinkedHashSet<>();
        for (Move move : moves.reversed()) {
            places.add(move.to);
        }
        for (Move move : moves.reversed()) {
            places.add(move.from);
        }
        boolean lives = false;
        for (BlockPos pos : places) {
            WrightportBlockEntity port = level.getChunkAt(pos).getBlockEntity(pos) instanceof WrightportBlockEntity here ? here : null;
            if (port == null || !port.swarm().contains(last.wright)) {
                continue;
            }
            if (lives) {
                WrightsMod.LOGGER.info("Wright {} was saved in two ports. It is taken out of the one at {}", last.wright, pos.toShortString());
                port.setSwarm(port.swarm().without(Set.of(last.wright)));
                changed.computeIfAbsent(level, each -> new LinkedHashSet<>()).add(Chunks.at(pos));
            }
            lives = true;
        }
        if (lives) {
            return;
        }
        if (last.unit == null) {
            throw new IllegalStateException("What it is cannot be read");
        }
        for (BlockPos pos : places) {
            WrightportBlockEntity port = PortMoves.port(level, last.owner, pos);
            Swarm with = port == null ? null : port.swarm().adopt(last.unit);
            if (with != null && with.contains(last.wright)) {
                WrightsMod.LOGGER.info("Wright {} was on its way between two ports. It is put into the one at {}", last.wright, pos.toShortString());
                port.setSwarm(with);
                changed.computeIfAbsent(level, each -> new LinkedHashSet<>()).add(Chunks.at(pos));
                return;
            }
        }
        DockRecovery.recover(level, null, last.owner, last.to, last.unit);
        places.forEach(pos -> changed.computeIfAbsent(level, each -> new LinkedHashSet<>()).add(Chunks.at(pos)));
    }
}
