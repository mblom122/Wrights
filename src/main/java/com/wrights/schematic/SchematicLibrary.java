package com.wrights.schematic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import com.wrights.WrightsConfig;
import com.wrights.job.BuildJob;
import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import com.wrights.storage.DigitalLink;

public final class SchematicLibrary extends SavedData {
    public static final String DATA_ID = "wrights";
    public static final SavedData.Factory<SchematicLibrary> FACTORY = new SavedData.Factory<>(
            SchematicLibrary::new,
            SchematicLibrary::load,
            null);

    private final Map<UUID, Schematic> schematics = new HashMap<>();
    private final BlueprintShelf shelf = new BlueprintShelf();
    // Save in submission order so loading can reconstruct each player's queue.
    private final Map<UUID, BuildJob> jobs = new LinkedHashMap<>();
    private final Map<UUID, List<UUID>> jobsByPlayer = new HashMap<>();
    // Worked out from the jobs, and again after any of them changed in a way that counts for it.
    private final Map<UUID, List<BuildJob>> listed = new HashMap<>();
    private final Map<UUID, JobCrews> crews = new HashMap<>();
    private final JobPlaces places = new JobPlaces();
    private final Map<UUID, GlobalPos> supplies = new HashMap<>();
    private final Map<UUID, DigitalLink> digitalLinks = new HashMap<>();
    private final com.wrights.job.JobEventLog eventLog = new com.wrights.job.JobEventLog();
    private final HeldBack heldBack = new HeldBack();
    private int historyClock;
    private final Set<UUID> lampCrew = new HashSet<>();
    private int lampCrewTick = -1;

    public static SchematicLibrary get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static SchematicLibrary load(CompoundTag tag, HolderLookup.Provider registries) {
        SchematicLibrary library = new SchematicLibrary();
        var blocks = Schematic.lookup(registries);
        ListTag schematics = Nbt.getList(tag, "schematics", Tag.TAG_COMPOUND);
        for (int i = 0; i < schematics.size(); i++) {
            Schematic schematic = Schematic.load(Nbt.getCompound(schematics, i), blocks);
            library.schematics.put(schematic.id(), schematic);
        }
        library.heldBack.read(Nbt.getList(tag, "heldBack", Tag.TAG_COMPOUND), registries);
        ListTag jobs = Nbt.getList(tag, "jobs", Tag.TAG_COMPOUND);
        for (int i = 0; i < jobs.size(); i++) {
            BuildJob job = BuildJob.load(Nbt.getCompound(jobs, i), blocks, registries);
            library.jobs.put(job.id(), job);
            library.jobsByPlayer.computeIfAbsent(job.owner(), id -> new ArrayList<>()).add(job.id());
        }
        com.wrights.job.HarvestJobs.nameOld(library.jobs.values());
        library.historyClock = Nbt.getInt(tag, "historyClock");
        if (Nbt.contains(tag, "shelf", Tag.TAG_COMPOUND)) {
            library.shelf.load(Nbt.getCompound(tag, "shelf"));
        }
        if (Nbt.contains(tag, "supplies", Tag.TAG_LIST)) {
            ListTag supplies = Nbt.getList(tag, "supplies", Tag.TAG_COMPOUND);
            for (int i = 0; i < supplies.size(); i++) {
                CompoundTag supply = Nbt.getCompound(supplies, i);
                if (!Nbt.hasUUID(supply, "player")) {
                    continue;
                }
                BlockPos pos = Nbt.readBlockPos(supply, "pos").orElse(null);
                ResourceLocation dimension = ResourceLocation.tryParse(Nbt.getString(supply, "dim"));
                if (pos == null || dimension == null) {
                    continue;
                }
                library.supplies.put(Nbt.getUUID(supply, "player"), GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), pos));
            }
        }
        if (Nbt.contains(tag, "digitalLinks", Tag.TAG_LIST)) {
            ListTag links = Nbt.getList(tag, "digitalLinks", Tag.TAG_COMPOUND);
            for (int i = 0; i < links.size(); i++) {
                CompoundTag entry = Nbt.getCompound(links, i);
                if (!Nbt.hasUUID(entry, "player") || !Nbt.contains(entry, "link", Tag.TAG_COMPOUND)) {
                    continue;
                }
                DigitalLink link = DigitalLink.load(Nbt.getCompound(entry, "link"));
                if (link.bound()) {
                    library.digitalLinks.put(Nbt.getUUID(entry, "player"), link);
                }
            }
        }
        if (Nbt.contains(tag, "eventLog", Tag.TAG_COMPOUND)) {
            library.eventLog.load(Nbt.getCompound(tag, "eventLog"));
        }
        library.pruneAllHistory();
        return library;
    }

    /** Saved after the chunks that wrights have changed, so that a crash leaves the two together. */
    @Override
    public void save(java.io.File file, HolderLookup.Provider registries) {
        com.wrights.job.JobSaves.write(this, file, tag -> saveMost(tag, registries));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        saveMost(tag, registries).accept(tag);
        return tag;
    }

    /**
     * Saves all but what there is one of for each block: the blueprints and the blocks that jobs have done. With many jobs
     * that takes seconds.
     *
     * @return puts the rest into the tag or a copy of it, as it is now. Any thread may do that later.
     */
    private java.util.function.Consumer<CompoundTag> saveMost(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag schematics = new ListTag();
        List<Schematic> plain = new ArrayList<>();
        for (Schematic schematic : this.schematics.values()) {
            if (schematic.plain()) {
                plain.add(schematic);
            } else {
                schematics.add(schematic.save());
            }
        }
        tag.put("schematics", schematics);
        ListTag jobs = new ListTag();
        List<List<BuildJob.Refund>> refunds = new ArrayList<>();
        for (BuildJob job : this.jobs.values()) {
            jobs.add(job.saveWithoutRefunds(registries));
            refunds.add(List.copyOf(job.refunds()));
        }
        tag.put("jobs", jobs);
        tag.putInt("historyClock", historyClock);
        tag.put("shelf", shelf.save());
        ListTag supplies = new ListTag();
        for (Map.Entry<UUID, GlobalPos> entry : this.supplies.entrySet()) {
            CompoundTag supply = new CompoundTag();
            Nbt.putUUID(supply, "player", entry.getKey());
            supply.putString("dim", Ids.of(entry.getValue().dimension()).toString());
            supply.put("pos", Nbt.writeBlockPos(entry.getValue().pos()));
            supplies.add(supply);
        }
        tag.put("supplies", supplies);
        ListTag digitalLinks = new ListTag();
        for (Map.Entry<UUID, DigitalLink> entry : this.digitalLinks.entrySet()) {
            if (!entry.getValue().bound()) {
                continue;
            }
            CompoundTag link = new CompoundTag();
            Nbt.putUUID(link, "player", entry.getKey());
            link.put("link", entry.getValue().save());
            digitalLinks.add(link);
        }
        tag.put("digitalLinks", digitalLinks);
        tag.put("eventLog", eventLog.save());
        tag.put("heldBack", heldBack.save(registries));
        return saved -> {
            ListTag savedSchematics = Nbt.getList(saved, "schematics", Tag.TAG_COMPOUND);
            plain.forEach(schematic -> savedSchematics.add(schematic.save()));
            ListTag savedJobs = Nbt.getList(saved, "jobs", Tag.TAG_COMPOUND);
            for (int i = 0; i < refunds.size(); i++) {
                Nbt.getCompound(savedJobs, i).put("refunds", BuildJob.saveRefunds(refunds.get(i)));
            }
        };
    }

    public com.wrights.job.JobEventLog eventLog() {
        return eventLog;
    }

    /** The chest every blueprint for this player draws from, until it is cleared. */
    public GlobalPos supply(UUID playerId) {
        return supplies.get(playerId);
    }

    public void setSupply(UUID playerId, GlobalPos pos) {
        if (pos == null) {
            if (supplies.remove(playerId) != null) {
                setDirty();
            }
            return;
        }
        supplies.put(playerId, pos);
        setDirty();
    }

    public DigitalLink digital(UUID playerId) {
        DigitalLink link = digitalLinks.get(playerId);
        return link == null ? DigitalLink.NONE : link;
    }

    public void setDigital(UUID playerId, DigitalLink link) {
        if (link == null || !link.bound()) {
            if (digitalLinks.remove(playerId) != null) {
                setDirty();
            }
            return;
        }
        digitalLinks.put(playerId, link);
        setDirty();
    }

    public Optional<Schematic> schematic(UUID id) {
        return Optional.ofNullable(schematics.get(id));
    }

    public Collection<Schematic> schematics() {
        return schematics.values();
    }

    public void putSchematic(Schematic schematic) {
        schematics.put(schematic.id(), schematic);
        setDirty();
    }

    public BlueprintShelf shelf() {
        return shelf;
    }

    public void removeSchematic(UUID id) {
        if (schematics.remove(id) != null) {
            shelf.forget(id);
            setDirty();
        }
    }

    /**
     * A finished capture starts in this world. Return the local fallback if the global write fails.
     * Replacements borrow the original global id during capture. Two libraries must not keep that
     * same id because world lookups would shadow the original when the player opens Global.
     */
    public Optional<Schematic> moveCaptureToGlobal(UUID id, GlobalBlueprintStore global) {
        Schematic capture = schematics.get(id);
        if (capture == null || capture.ephemeral()) {
            return Optional.empty();
        }
        if (global.putIfSaved(capture)) {
            removeSchematic(id);
            return Optional.empty();
        }
        if (global.schematic(id).isPresent()) {
            capture = capture.duplicate(UUID.randomUUID(), capture.name());
            putSchematic(capture);
            removeSchematic(id);
        }
        return Optional.of(capture);
    }

    public boolean isInUse(UUID schematicId) {
        for (BuildJob job : jobs.values()) {
            if (job.finished()) {
                continue;
            }
            if (schematicId.equals(job.schematicId()) || schematicId.equals(job.resultSchematicId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keep active jobs running when a library blueprint is deleted or moved by
     * pointing them at an ephemeral snapshot of the same blocks.
     */
    public void detachJobs(UUID schematicId) {
        if (schematicId == null || !isInUse(schematicId)) {
            return;
        }
        Schematic schematic = schematics.get(schematicId);
        if (schematic == null) {
            return;
        }
        Schematic snap = schematic.ephemeralCopy();
        schematics.put(snap.id(), snap);
        for (BuildJob job : jobs.values()) {
            if (job.finished()) {
                continue;
            }
            if (schematicId.equals(job.schematicId())) {
                job.setSchematicId(snap.id());
            }
            if (schematicId.equals(job.resultSchematicId())) {
                job.setResultSchematicId(snap.id());
            }
        }
        setDirty();
    }

    /** Another job, running or in History, still builds from or saves into this schematic. */
    private boolean usedByOtherJob(UUID schematicId, UUID jobId) {
        for (BuildJob other : jobs.values()) {
            if (other.id().equals(jobId)) {
                continue;
            }
            if (schematicId.equals(other.schematicId()) || schematicId.equals(other.resultSchematicId()) || schematicId.equals(other.wholeId())) {
                return true;
            }
        }
        return false;
    }

    public Optional<BuildJob> job(UUID id) {
        return Optional.ofNullable(jobs.get(id));
    }

    public Optional<BuildJob> jobFor(UUID playerId) {
        for (BuildJob job : jobsFor(playerId)) {
            if (!job.finished()) {
                return Optional.of(job);
            }
        }
        return Optional.empty();
    }

    public int nextHistoryOrder() {
        historyClock++;
        setDirty();
        return historyClock;
    }

    /** Jobs that are not done, without those of {@link #waitingJobCount}. */
    public int activeJobCount(UUID playerId) {
        return (int) jobsFor(playerId).stream().filter(job -> !job.finished() && !job.waitsForBetter()).count();
    }

    /** Quarries that wait for a wright that can dig what is left of them. */
    public int waitingJobCount(UUID playerId) {
        return (int) jobsFor(playerId).stream().filter(BuildJob::waitsForBetter).count();
    }

    public void pruneHistory(UUID playerId) {
        int keep = Math.max(1, WrightsConfig.maxJobHistory());
        List<BuildJob> done = new ArrayList<>();
        for (BuildJob job : jobsFor(playerId)) {
            if (job.finished()) {
                done.add(job);
            }
        }
        done.sort(Comparator.comparingInt(BuildJob::historyOrder));
        while (done.size() > keep) {
            removeJob(done.remove(0));
        }
    }

    /** Trim finished history for every player after load or config change. */
    public void pruneAllHistory() {
        for (UUID playerId : new ArrayList<>(jobsByPlayer.keySet())) {
            pruneHistory(playerId);
        }
    }

    /** Append active jobs in this player's queue order without copying the entire history. */
    public void collectActiveJobs(UUID playerId, List<BuildJob> result) {
        for (UUID id : jobsByPlayer.getOrDefault(playerId, List.of())) {
            BuildJob job = jobs.get(id);
            if (job != null && !job.finished()) {
                result.add(job);
            }
        }
    }

    /** All the player's jobs in the order they were made. The list stays as it is when jobs come and go. */
    public List<BuildJob> jobsFor(UUID playerId) {
        List<BuildJob> known = listed.get(playerId);
        if (known != null) {
            return known;
        }
        List<UUID> ids = jobsByPlayer.get(playerId);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<BuildJob> found = ids.stream().map(jobs::get).filter(java.util.Objects::nonNull).toList();
        listed.put(playerId, found);
        return found;
    }

    /** The player's jobs that have that wright on their crew. */
    public List<BuildJob> jobsWith(UUID playerId, UUID wright) {
        return crews(playerId).with(wright);
    }

    /** How many of the player's jobs hold wrights, at work or docked and waiting. */
    public int workingJobCount(UUID playerId) {
        return crews(playerId).working();
    }

    private JobCrews crews(UUID playerId) {
        JobCrews known = crews.get(playerId);
        if (known == null || known.changes() != BuildJob.crewChanges()) {
            known = JobCrews.of(jobsFor(playerId));
            crews.put(playerId, known);
        }
        return known;
    }

    /** The jobs whose box may touch that area, in the order they were made. Some of them may not touch it. */
    public List<BuildJob> jobsNear(ResourceKey<Level> dimension, BlockPos min, BlockPos max) {
        return places.near(jobs.values(), dimension, min, max);
    }

    /** A job came or went. */
    private void relist(UUID playerId) {
        listed.remove(playerId);
        crews.remove(playerId);
        places.forget();
    }

    public Collection<BuildJob> jobs() {
        return jobs.values();
    }

    /** A per-tick snapshot for status lamps only. Crew allocation must use live assignments. */
    public boolean busyForLamp(int tick, UUID unit) {
        if (lampCrewTick != tick) {
            lampCrew.clear();
            for (BuildJob job : jobs.values()) {
                if (!job.finished() && job.kind() != BuildJob.Kind.COPY) {
                    lampCrew.addAll(job.crewUnits());
                }
            }
            lampCrewTick = tick;
        }
        return lampCrew.contains(unit);
    }

    public void addJob(BuildJob job) {
        lampCrewTick = -1;
        jobs.put(job.id(), job);
        List<UUID> ids = jobsByPlayer.computeIfAbsent(job.owner(), id -> new ArrayList<>());
        if (!ids.contains(job.id())) {
            ids.add(job.id());
        }
        relist(job.owner());
        setDirty();
    }

    /** The job is over: what it still holds is kept for its owner. Every job that ends comes by here. */
    public void keepHeld(BuildJob job) {
        job.takePortHeld().forEach((port, stacks) -> keepAtPort(job, port, stacks));
        if (!job.harvestHeld().isEmpty()) {
            heldBack.add(job.owner(), job.harvestHeld());
            job.harvestHeld().clear();
            setDirty();
        }
    }

    /** What a port has no room for waits at the port, where its wrights or its owner take it. Without the port it is kept for the owner. */
    private void keepAtPort(BuildJob job, net.minecraft.core.BlockPos port, List<net.minecraft.world.item.ItemStack> stacks) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        var level = server == null ? null : server.getLevel(job.dimension());
        if (level != null && level.isLoaded(port) && level.getBlockEntity(port) instanceof com.wrights.block.WrightportBlockEntity) {
            var ledger = com.wrights.logistics.StorageLedger.get(server);
            stacks.forEach(stack -> ledger.hold(net.minecraft.core.GlobalPos.of(level.dimension(), port), stack));
        } else {
            heldBack.add(job.owner(), stacks);
        }
        setDirty();
    }

    /** Something for a player who cannot take it now. */
    public void keepFor(UUID playerId, net.minecraft.world.item.ItemStack stack) {
        heldBack.add(playerId, List.of(stack.copy()));
        setDirty();
    }

    /** All that is kept for that player. It is theirs now, so the caller must give it to them. */
    public List<net.minecraft.world.item.ItemStack> takeHeld(UUID playerId) {
        List<net.minecraft.world.item.ItemStack> held = heldBack.take(playerId);
        if (!held.isEmpty()) {
            setDirty();
        }
        return held;
    }

    public void removeJob(BuildJob job) {
        lampCrewTick = -1;
        keepHeld(job);
        // One that waits for a better wright has the rest of its blocks and the whole.
        for (UUID id : new UUID[] {job.schematicId(), job.wholeId()}) {
            Schematic schematic = id == null ? null : schematics.get(id);
            // detachJobs points every job of a deleted or moved blueprint at one snapshot; keep it while another uses it.
            if (schematic != null && schematic.ephemeral() && !usedByOtherJob(schematic.id(), job.id())) {
                schematics.remove(schematic.id());
                shelf.forget(schematic.id());
            }
        }
        jobs.remove(job.id());
        List<UUID> ids = jobsByPlayer.get(job.owner());
        if (ids != null) {
            ids.remove(job.id());
            if (ids.isEmpty()) {
                jobsByPlayer.remove(job.owner());
            }
        }
        relist(job.owner());
        setDirty();
    }
}
