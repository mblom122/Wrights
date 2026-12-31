package com.wrights.ore;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;

import com.wrights.crew.CrewChoice;
import com.wrights.platform.Chunks;
import com.wrights.platform.Nbt;

/**
 * The chunks round a port, and round those it works with, that their wrights still have to look over. Those in the air are not saved: their chunks count as
 * left, so after a restart they are flown from the start, and a chunk is only paid for when it is in the map.
 */
public final class SurveyJob {
    /** One wright over one chunk. */
    static final class Flight {
        final UUID unit;
        final ChunkPos chunk;
        /** The port it left from. That port pays, and the wright flies back to it. */
        final BlockPos home;
        @Nullable
        UUID entity;
        /** Ticks of the sweep flown, or -1 while it is on its way there. */
        int flown = -1;
        /** What the sweep takes in all. */
        int ticks = 1;
        double height;
        @Nullable
        OreSurvey.Reading reading;

        private Flight(UUID unit, ChunkPos chunk, BlockPos home) {
            this.unit = unit;
            this.home = home;
            this.chunk = chunk;
        }

        float progress() {
            return Math.clamp(flown / (float) ticks, 0F, 1F);
        }
    }

    private final GlobalPos port;
    private final UUID owner;
    /** Who goes on this one job, or null for whoever goes on surveys. */
    @Nullable
    private final CrewChoice choice;
    private final List<ChunkPos> left;
    private final List<Flight> flights = new ArrayList<>();
    private int count;
    /** The ports of the player as they were when the chunks were last looked through, or -1. */
    int ports = -1;

    SurveyJob(GlobalPos port, UUID owner, @Nullable CrewChoice choice, Collection<ChunkPos> chunks) {
        this.port = port;
        this.owner = owner;
        this.choice = choice;
        this.left = new ArrayList<>(chunks);
        sort();
    }

    private void sort() {
        left.sort(SurveyArea.nearest(Chunks.at(port.pos())));
    }

    public GlobalPos port() {
        return port;
    }

    public UUID owner() {
        return owner;
    }

    @Nullable
    CrewChoice choice() {
        return choice;
    }

    /** The chunks no wright is at, the nearest first. */
    public List<ChunkPos> left() {
        return Collections.unmodifiableList(left);
    }

    List<Flight> flights() {
        return Collections.unmodifiableList(flights);
    }

    /** How many chunks are done. */
    public int count() {
        return count;
    }

    boolean flies(UUID unit) {
        return flights.stream().anyMatch(flight -> flight.unit.equals(unit));
    }

    boolean over() {
        return left.isEmpty() && flights.isEmpty();
    }

    /** That wright takes that chunk. */
    Flight fly(UUID unit, ChunkPos chunk, BlockPos home) {
        left.remove(chunk);
        Flight flight = new Flight(unit, chunk, home.immutable());
        flights.add(flight);
        return flight;
    }

    /** It did not finish, so the chunk waits for the next one. */
    void back(Flight flight) {
        if (flights.remove(flight)) {
            left.add(flight.chunk);
            sort();
            ports = -1;
        }
    }

    /** Leaves out the chunks that need not be looked over any more. */
    boolean drop(java.util.function.Predicate<ChunkPos> done) {
        return left.removeIf(done);
    }

    /** How many wrights of that port are out. */
    int from(BlockPos home) {
        return (int) flights.stream().filter(flight -> flight.home.equals(home)).count();
    }

    void done(Flight flight) {
        if (flights.remove(flight)) {
            count++;
        }
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("port", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, port).getOrThrow());
        Nbt.putUUID(tag, "owner", owner);
        tag.putInt("count", count);
        if (choice != null) {
            tag.put("choice", choice.save());
        }
        List<Long> chunks = new ArrayList<>();
        left.forEach(chunk -> chunks.add(Chunks.key(chunk)));
        flights.forEach(flight -> chunks.add(Chunks.key(flight.chunk)));
        tag.putLongArray("left", chunks);
        return tag;
    }

    /** Null when the file does not say whose it is or where. */
    @Nullable
    static SurveyJob load(CompoundTag tag) {
        GlobalPos port = GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("port") == null ? new CompoundTag() : tag.get("port")).result().orElse(null);
        if (port == null || !Nbt.hasUUID(tag, "owner")) {
            return null;
        }
        List<ChunkPos> chunks = new ArrayList<>();
        for (long chunk : Nbt.getLongArray(tag, "left")) {
            chunks.add(Chunks.of(chunk));
        }
        SurveyJob job = new SurveyJob(port, Nbt.getUUID(tag, "owner"), Nbt.contains(tag, "choice", Tag.TAG_COMPOUND) ? CrewChoice.load(Nbt.getCompound(tag, "choice")) : null, chunks);
        job.count = Nbt.getInt(tag, "count");
        return job;
    }
}
