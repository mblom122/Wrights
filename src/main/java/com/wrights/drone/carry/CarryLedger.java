package com.wrights.drone.carry;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;

import com.wrights.WrightsMod;
import com.wrights.drone.carry.CarryTrail.Area;
import com.wrights.drone.carry.CarryTrail.Settled;
import com.wrights.drone.carry.CarryTrail.Spot;
import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;

/**
 * Every block that is lifted, and those set down whose chunk is not known to be on the disk. This owns the block;
 * the wright in the world only shows it. {@link CarryTrail} has the order that keeps a stop harmless:
 *
 * <ol>
 * <li>the list is written ({@link #write}), then the world is changed and the chunk gets the number of the move;
 * <li>when that chunk is on the disk the move is forgotten here ({@link #confirm});
 * <li>when the list without it is on the disk too, the number leaves the chunk ({@link #wash}).
 * </ol>
 */
public final class CarryLedger extends SavedData {
    public static final String DATA_ID = "wrights_carry";
    private static final Factory<CarryLedger> FACTORY = new Factory<>(CarryLedger::new, CarryLedger::load, null);

    /** In the order they were lifted; the first held one of a player is the one a wright shows, the others wait. */
    private final Map<UUID, CarryEntry> entries = new LinkedHashMap<>();
    /** Kept and written back as they were. */
    private final List<CompoundTag> unreadable = new ArrayList<>();
    /** Moves read from the file whose chunk has not been looked at since. */
    private final Set<Long> unsettled = new HashSet<>();
    /** Forgotten here, but the file may still ask for them: they stay in the chunk until it is written. */
    private final Map<Area, Set<Long>> lingering = new HashMap<>();
    private final Map<Area, Set<Long>> washable = new HashMap<>();
    private long lastWriteNanos;

    /** A lift or drop noted here, before the world was touched. */
    public record Change(CarryEntry entry, @Nullable CarryEntry before, long number) {
    }

    public static CarryLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static Spot spot(Level level, BlockPos pos) {
        return new Spot(Ids.of(level.dimension()).toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    static Area area(Level level, LevelChunk chunk) {
        return new Area(Ids.of(level.dimension()).toString(), Chunks.x(chunk.getPos()), Chunks.z(chunk.getPos()));
    }

    @Nullable
    static ServerLevel level(MinecraftServer server, Area area) {
        ResourceLocation name = ResourceLocation.tryParse(area.dimension());
        return name == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, name));
    }

    /** The block this player's wright has now. Others come back one at a time as this one is set down. */
    public Optional<CarryEntry> of(UUID owner) {
        return entries.values().stream().filter(entry -> entry.owner().equals(owner) && entry.trail().held()).findFirst();
    }

    /** Everything held for this player: the one shown, then those that wait. */
    public List<CarryEntry> held(UUID owner) {
        return entries.values().stream().filter(entry -> entry.owner().equals(owner) && entry.trail().held()).toList();
    }

    public boolean carries(@Nullable UUID unit) {
        if (unit == null || entries.isEmpty()) {
            return false;
        }
        for (CarryEntry entry : entries.values()) {
            if (entry.trail().held() && unit.equals(entry.unit())) {
                return true;
            }
        }
        return false;
    }

    public List<CarryEntry> entries() {
        return List.copyOf(entries.values());
    }

    /** The first load of this chunk since the server started has not been dealt with. Nothing is moved there until then. */
    public boolean unsettled(Area area) {
        return !unsettled.isEmpty() && entries.values().stream().anyMatch(entry -> open(entry, area));
    }

    private boolean open(CarryEntry entry, Area area) {
        return entry.trail().in(area).stream().anyMatch(unsettled::contains);
    }

    /** Another wright takes over, or none has it. */
    public void assign(CarryEntry entry, @Nullable UUID unit) {
        CarryEntry now = entries.get(entry.id());
        if (now != null && !java.util.Objects.equals(now.unit(), unit)) {
            entries.put(now.id(), now.by(unit));
            setDirty();
        }
    }

    /**
     * Notes a lift. A block that was set down here and is not on the disk yet goes on with its own entry, whoever
     * lifts it: a second one would give a second block after a stop. Null when the player holds one already.
     */
    @Nullable
    public Change lift(UUID owner, @Nullable UUID unit, Spot at, BlockState state, @Nullable CompoundTag data,
            @Nullable CompoundTag mark) {
        if (of(owner).isPresent()) {
            return null;
        }
        CarryEntry before = null;
        for (CarryEntry entry : entries.values()) {
            if (entry.trail().droppedAt(at) && entry.is(state.getBlock())) {
                before = entry;
            }
        }
        long number = number();
        CarryTrail trail = (before == null ? CarryTrail.START : before.trail()).lift(number, at);
        CarryEntry entry = new CarryEntry(before == null ? UUID.randomUUID() : before.id(), owner, unit, NbtUtils.writeBlockState(state), data, mark, trail);
        last(entry);
        return new Change(entry, before, number);
    }

    public Change drop(CarryEntry entry, Spot at) {
        long number = number();
        CarryEntry next = entry.with(entry.trail().drop(number, at)).by(null);
        entries.put(next.id(), next);
        setDirty();
        return new Change(next, entry, number);
    }

    /** The world was not changed after all. If the server stops before the next write, the chunk has no number and says the same. */
    public void undo(Change change) {
        if (change.before() == null) {
            entries.remove(change.entry().id());
        } else {
            entries.put(change.before().id(), change.before());
        }
        setDirty();
    }

    /** The tag of the chest this drop set down is safe in the storage list, or lost. From here that list alone knows it. */
    void forgetMark(UUID id, long drop) {
        CarryEntry entry = entries.get(id);
        if (entry != null && entry.mark() != null && entry.trail().endsWith(drop)) {
            entries.put(id, entry.marked(null));
            setDirty();
        }
    }

    /** Random, so a number in a chunk from a backup or a copied world never means a move of this one. */
    private static long number() {
        return ThreadLocalRandom.current().nextLong();
    }

    private void last(CarryEntry entry) {
        entries.remove(entry.id());
        entries.put(entry.id(), entry);
        setDirty();
    }

    /** Those moves are on the disk with their chunk. */
    void confirm(Area area, Set<Long> numbers) {
        for (CarryEntry entry : entries()) {
            Set<Long> here = entry.trail().in(area);
            here.retainAll(numbers);
            if (!here.isEmpty()) {
                keep(entry.with(entry.trail().without(here)));
                lingering.computeIfAbsent(area, a -> new HashSet<>()).addAll(here);
                setDirty();
            }
        }
    }

    private void keep(CarryEntry entry) {
        if (entry.trail().done()) {
            entries.remove(entry.id());
        } else {
            entries.put(entry.id(), entry);
        }
    }

    /** Chunks with moves that may not have reached the disk. */
    Set<Area> open() {
        Set<Area> areas = new LinkedHashSet<>();
        for (CarryEntry entry : entries.values()) {
            for (Area area : entry.trail().areas()) {
                if (open(entry, area)) {
                    areas.add(area);
                }
            }
        }
        return areas;
    }

    /** First load of a chunk since the start: finish what the last stop left half done there. */
    void settle(ServerLevel level, LevelChunk chunk) {
        Area area = area(level, chunk);
        Set<Long> numbers = CarryStamps.of(chunk);
        for (CarryEntry saved : entries()) {
            CarryEntry entry = saved;
            if (!open(entry, area)) {
                continue;
            }
            Settled settled = entry.trail().settle(area, numbers);
            unsettled.removeAll(entry.trail().in(area));
            if (settled.returned()) {
                // The storage list may be newer than the chunk and have the tag already.
                CompoundTag mark = CarryMarks.takeFrom(level, entry.trail().moves().getLast().at());
                entry = mark == null ? entry : entry.marked(mark);
            }
            for (Spot stale : settled.stale()) {
                BlockPos pos = new BlockPos(stale.x(), stale.y(), stale.z());
                // Its contents may be older than what the wright has. Any other kind of block is somebody's own.
                if (entry.is(level.getBlockState(pos).getBlock())) {
                    CarryWorld.take(level, pos);
                }
            }
            Spot landed = entry.trail().landed(settled.reached()).orElse(null);
            for (Spot spot : entry.trail().spots(area)) {
                if (!spot.equals(landed)) {
                    CarryMarks.lookAt(level, spot);
                }
            }
            if (landed != null && entry.mark() != null && entry.is(level.getBlockState(new BlockPos(landed.x(), landed.y(), landed.z())).getBlock())) {
                CarryMarks.putAfterStop(level, landed, entry.mark());
            }
            if (landed != null) {
                entry = entry.marked(null);
            }
            if (!settled.reached().isEmpty()) {
                lingering.computeIfAbsent(area, a -> new HashSet<>()).addAll(settled.reached());
            }
            if (settled.returned()) {
                // Behind a newer block that is carried already.
                last(entry.with(settled.trail()).by(null));
                WrightsMod.LOGGER.info("{} was set down in {} just before the server stopped and was not saved there; a wright of {} has it again",
                        entry.blockName(), area, entry.owner());
            } else {
                keep(entry.with(settled.trail()));
            }
            setDirty();
        }
        // What nobody asks for is from another copy of the world, or was forgotten long ago.
        Set<Long> asked = new HashSet<>(lingering.getOrDefault(area, Set.of()));
        asked.addAll(washable.getOrDefault(area, Set.of()));
        entries.values().forEach(entry -> asked.addAll(entry.trail().in(area)));
        CarryStamps.set(chunk, asked);
    }

    /** Takes numbers out of loaded chunks once neither the list nor its file asks for them. Unloaded ones lose them at the next load. */
    void wash(MinecraftServer server) {
        if (washable.isEmpty()) {
            return;
        }
        washable.forEach((area, numbers) -> {
            ServerLevel level = level(server, area);
            LevelChunk chunk = level == null ? null : level.getChunkSource().getChunkNow(area.x(), area.z());
            if (chunk != null) {
                Set<Long> left = CarryStamps.of(chunk);
                left.removeAll(numbers);
                CarryStamps.set(chunk, left);
            }
        });
        washable.clear();
    }

    /**
     * On the disk when this returns true. NeoForge writes saved data later, on another thread; a block may only be
     * touched after the list is safe, so this one writes at once.
     */
    public boolean write(MinecraftServer server) {
        return store(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(DATA_ID + ".dat"), server.registryAccess());
    }

    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (isDirty()) {
            store(file.toPath(), registries);
        }
    }

    private boolean store(Path file, HolderLookup.Provider registries) {
        long start = System.nanoTime();
        CompoundTag tag = new CompoundTag();
        tag.put("data", save(new CompoundTag(), registries));
        NbtUtils.addCurrentDataVersion(tag);
        try {
            Files.createDirectories(file.getParent());
            IOUtilities.writeNbtCompressed(tag, file);
        } catch (IOException exception) {
            WrightsMod.LOGGER.error("Could not save the carried blocks to {}", file, exception);
            return false;
        }
        lingering.forEach((area, numbers) -> washable.computeIfAbsent(area, a -> new HashSet<>()).addAll(numbers));
        lingering.clear();
        setDirty(false);
        lastWriteNanos = System.nanoTime() - start;
        return true;
    }

    /** How long the last write took. */
    public long lastWriteNanos() {
        return lastWriteNanos;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        entries.values().forEach(entry -> list.add(entry.save()));
        list.addAll(unreadable);
        tag.put("blocks", list);
        return tag;
    }

    public static CarryLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        CarryLedger ledger = new CarryLedger();
        ListTag list = Nbt.getList(tag, "blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CarryEntry entry = CarryEntry.load(Nbt.getCompound(list, i));
            if (entry == null) {
                WrightsMod.LOGGER.warn("A carried block could not be read and is kept as it is: {}", Nbt.getCompound(list, i));
                ledger.unreadable.add(Nbt.getCompound(list, i));
                continue;
            }
            ledger.entries.put(entry.id(), entry);
            entry.trail().moves().forEach(move -> ledger.unsettled.add(move.number()));
        }
        return ledger;
    }
}
