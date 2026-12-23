package com.wrights.schematic;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

import com.wrights.WrightsMod;

/**
 * Blueprints shared outside any single Minecraft instance, so modpacks can reuse them.
 * Windows: {@code %APPDATA%/Wrights/blueprints/library.dat}
 * Other: {@code ~/.wrights/blueprints/library.dat}
 */
public final class GlobalBlueprintStore {
    private static GlobalBlueprintStore instance;
    private final Path target;
    private final Function<CompoundTag, Schematic> decode;
    /** Keep the original NBT when this pack lacks blocks. A compatible pack can load it normally. */
    private final Map<UUID, CompoundTag> unavailable = new HashMap<>();
    private boolean pendingSave;

    private final Map<UUID, Schematic> schematics = new HashMap<>();
    private final BlueprintShelf shelf = new BlueprintShelf();
    /** True after a load that skipped something, so saves leave the last good backup alone. */
    private boolean protectBackup;
    /** Edits replace immutable schematic instances, so the baseline only needs references. */
    private Map<UUID, Schematic> onDisk = Map.of();
    private CompoundTag savedShelf;
    /** Identifies the file as this store last saw it, so an unchanged file is not read again. */
    private record Stamp(FileTime modified, long bytes, Object fileKey) {}
    private Stamp diskStamp;

    private GlobalBlueprintStore(Path target, Function<CompoundTag, Schematic> decode) {
        this.target = target;
        this.decode = decode;
    }

    private static Stamp stamp(Path path) {
        try {
            var attributes = Files.readAttributes(path, BasicFileAttributes.class);
            return new Stamp(attributes.lastModifiedTime(), attributes.size(), attributes.fileKey());
        } catch (IOException ex) {
            return null;
        }
    }

    private void noteOnDisk(Stamp stamp, CompoundTag shelfTag) {
        onDisk = Map.copyOf(schematics);
        savedShelf = shelfTag;
        diskStamp = stamp;
    }

    /** Stage the merge separately so a failed write cannot apply local edits twice on retry. */
    private GlobalBlueprintStore mergeFromDisk() throws IOException {
        if (Files.notExists(target) || (diskStamp != null && diskStamp.equals(stamp(target)))) {
            return this;
        }
        Read other = read(target, target, decode);
        if (other == null || !other.clean()) {
            throw new IOException("Blueprint library changed and could not be read cleanly");
        }
        GlobalBlueprintStore latest = other.store();
        latest.shelf.applyChanges(savedShelf, shelf);
        for (UUID id : onDisk.keySet()) {
            if (!schematics.containsKey(id)) {
                latest.schematics.remove(id);
                latest.shelf.forget(id);
            } else if (!latest.schematics.containsKey(id) && !latest.unavailable.containsKey(id)
                    && schematics.get(id) == onDisk.get(id)) {
                latest.shelf.forget(id);
            }
        }
        for (Schematic schematic : schematics.values()) {
            UUID id = schematic.id();
            if (onDisk.get(id) != schematic) {
                if (latest.unavailable.containsKey(id)) {
                    throw new IOException("Cannot overwrite a blueprint with unavailable blocks: " + id);
                }
                latest.schematics.put(id, schematic);
            }
        }
        return latest;
    }

    public static synchronized GlobalBlueprintStore get() {
        if (instance == null) {
            instance = load(file());
        }
        return instance;
    }

    public static Path directory() {
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Path.of(appData, "Wrights", "blueprints");
        }
        String home = System.getProperty("user.home", ".");
        return Path.of(home, ".wrights", "blueprints");
    }

    private static Path file() {
        return directory().resolve("library.dat");
    }

    private static Path backupFile(Path main) {
        return main.resolveSibling(main.getFileName() + ".bak");
    }

    /** What one file gave back. {@code clean} is false when anything in it had to be skipped. */
    private record Read(GlobalBlueprintStore store, boolean clean) {
    }

    /**
     * Loads the library. A file that cannot be read cleanly is never trusted blindly: the next save
     * would replace it, so a copy is kept first, and the last good backup is used when it is better.
     */
    static GlobalBlueprintStore load(Path main) {
        return load(main, tag -> Schematic.load(tag, BuiltInRegistries.BLOCK.asLookup()));
    }

    static GlobalBlueprintStore load(Path main, Function<CompoundTag, Schematic> decode) {
        Stamp before = stamp(main);
        GlobalBlueprintStore store = choose(main, decode);
        store.noteOnDisk(before, store.shelf.save());
        return store;
    }

    private static GlobalBlueprintStore choose(Path main, Function<CompoundTag, Schematic> decode) {
        boolean present = Files.isRegularFile(main);
        Read first = present ? read(main, main, decode) : null;
        if (first != null && first.clean()) {
            return first.store();
        }
        if (present) {
            keepCopy(main);
        }
        Path backup = backupFile(main);
        Read second = Files.isRegularFile(backup) ? read(backup, main, decode) : null;
        if (second != null && second.clean()
                && (first == null || second.store().totalCount() > first.store().totalCount())) {
            WrightsMod.LOGGER.warn("Using the Wrights blueprint backup {}", backup);
            // The main file on disk is the damaged one. The first save must not copy it over this backup.
            second.store().protectBackup = present;
            return second.store();
        }
        if (first != null) {
            return first.store();
        }
        GlobalBlueprintStore recovered = second != null ? second.store() : new GlobalBlueprintStore(main, decode);
        recovered.protectBackup = present || second != null;
        return recovered;
    }

    private int totalCount() {
        return schematics.size() + unavailable.size();
    }

    /** Returns null when the file cannot be read at all. A bad entry is skipped and marks the read unclean. */
    private static Read read(Path path, Path main, Function<CompoundTag, Schematic> decode) {
        GlobalBlueprintStore store = new GlobalBlueprintStore(main, decode);
        boolean clean = true;
        try {
            CompoundTag tag = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
            if (!(tag.get("schematics") instanceof ListTag schematics)
                    || (!schematics.isEmpty() && schematics.getElementType() != Tag.TAG_COMPOUND)) {
                throw new IOException("Missing or invalid blueprint list");
            }
            if (tag.contains("shelf") && !tag.contains("shelf", Tag.TAG_COMPOUND)) {
                clean = false;
            }
            for (int i = 0; i < schematics.size(); i++) {
                try {
                    CompoundTag raw = schematics.getCompound(i);
                    UUID id = raw.getUUID("id");
                    if (store.schematics.containsKey(id) || store.unavailable.containsKey(id)) {
                        clean = false;
                        WrightsMod.LOGGER.warn("Duplicate blueprint {} in {}", id, path);
                        continue;
                    }
                    if (!(raw.get("blocks") instanceof ListTag blocks)
                            || (!blocks.isEmpty() && blocks.getElementType() != Tag.TAG_COMPOUND)) {
                        throw new IllegalArgumentException("Missing or invalid block list");
                    }
                    Schematic schematic = decode.apply(raw);
                    // Minecraft resolves unknown block ids to air, which Schematic.load filters out.
                    if (schematic.blockCount() != blocks.size()) {
                        store.unavailable.put(id, raw);
                        WrightsMod.LOGGER.warn("Keeping blueprint {} hidden until its blocks are available", id);
                    } else {
                        store.schematics.put(id, schematic);
                    }
                } catch (RuntimeException ex) {
                    clean = false;
                    WrightsMod.LOGGER.warn("Skipped blueprint {} in {}", i, path, ex);
                }
            }
            if (tag.contains("shelf", Tag.TAG_COMPOUND)) {
                try {
                    store.shelf.load(tag.getCompound("shelf"));
                } catch (RuntimeException ex) {
                    clean = false;
                    WrightsMod.LOGGER.warn("Skipped the blueprint shelf in {}", path, ex);
                }
            }
        } catch (IOException | RuntimeException ex) {
            WrightsMod.LOGGER.warn("Could not load global Wrights blueprints from {}", path, ex);
            return null;
        }
        // Saving this store later must not rotate its damaged source over the good backup.
        store.protectBackup = !clean;
        return new Read(store, clean);
    }

    /** Copies a damaged file aside so a later save cannot destroy the only copy of what was in it. */
    private static void keepCopy(Path path) {
        Path copy = path.resolveSibling(path.getFileName() + ".damaged-" + System.currentTimeMillis());
        try {
            Files.copy(path, copy);
            WrightsMod.LOGGER.warn("Kept a copy of the unreadable blueprint library at {}", copy);
        } catch (IOException ex) {
            WrightsMod.LOGGER.warn("Could not keep a copy of {}", path, ex);
        }
    }

    /**
     * Writes to a temporary file and swaps it in, so a crash mid-save leaves the old library
     * intact instead of a truncated one. The previous library is kept as {@code library.dat.bak}.
     * Returns whether the library reached the disk.
     */
    public synchronized boolean save() {
        pendingSave = true;
        try {
            Files.createDirectories(target.getParent());
            Path lockPath = target.resolveSibling(target.getFileName() + ".lock");
            // Keep the lock on a stable file: the library itself is replaced on every save.
            try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                    var lock = channel.tryLock()) {
                if (lock == null) {
                    throw new IOException("Another instance is saving the blueprint library");
                }
                GlobalBlueprintStore merged = mergeFromDisk();
                CompoundTag tag = new CompoundTag();
                ListTag list = new ListTag();
                for (Schematic schematic : merged.schematics.values()) {
                    list.add(schematic.save());
                }
                list.addAll(merged.unavailable.values());
                tag.put("schematics", list);
                CompoundTag shelfTag = merged.shelf.save();
                tag.put("shelf", shelfTag);
                writeLibrary(tag);
                if (merged != this) {
                    schematics.clear();
                    schematics.putAll(merged.schematics);
                    unavailable.clear();
                    unavailable.putAll(merged.unavailable);
                    shelf.load(shelfTag);
                }
                protectBackup = false;
                noteOnDisk(stamp(target), shelfTag);
                pendingSave = false;
            }
            return true;
        } catch (IOException | OverlappingFileLockException ex) {
            if (!pendingSave) {
                WrightsMod.LOGGER.warn("Saved {} but could not release the library lock cleanly", target, ex);
                return true;
            }
            WrightsMod.LOGGER.warn("Could not save global Wrights blueprints to {}", target, ex);
            return false;
        }
    }

    private void writeLibrary(CompoundTag tag) throws IOException {
        Path temp = Files.createTempFile(target.getParent(), "library-", ".tmp");
        try {
            NbtIo.writeCompressed(tag, temp);
            if (!protectBackup && Files.isRegularFile(target)) {
                Path backupTemp = Files.createTempFile(target.getParent(), "backup-", ".tmp");
                try {
                    Files.copy(target, backupTemp, StandardCopyOption.REPLACE_EXISTING);
                    replace(backupTemp, backupFile(target));
                } finally {
                    Files.deleteIfExists(backupTemp);
                }
            }
            replace(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void replace(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public Optional<Schematic> schematic(UUID id) {
        return Optional.ofNullable(schematics.get(id));
    }

    public Collection<Schematic> schematics() {
        return schematics.values();
    }

    public BlueprintShelf shelf() {
        return shelf;
    }

    public synchronized void putSchematic(Schematic schematic) {
        if (unavailable.containsKey(schematic.id())) {
            WrightsMod.LOGGER.warn("Cannot replace unavailable blueprint {}", schematic.id());
            return;
        }
        schematics.put(schematic.id(), schematic);
        save();
    }

    /**
     * Adds a blueprint only if it reaches the disk, for callers that delete the original afterwards.
     * When the save fails the store goes back to what it held before.
     */
    public synchronized boolean putIfSaved(Schematic schematic) {
        if (unavailable.containsKey(schematic.id())) {
            return false;
        }
        boolean wasPending = pendingSave;
        Schematic prior = schematics.put(schematic.id(), schematic);
        CompoundTag previousShelf = null;
        if (prior == null) {
            // Commit the initial placement with the design. A second save would rotate the backup again.
            previousShelf = shelf.save();
            Map<UUID, String> names = new HashMap<>();
            schematics.forEach((id, item) -> names.put(id, item.name()));
            shelf.placeAfter(schematic.id(), false, null, null, names);
        }
        if (save()) {
            return true;
        }
        if (prior == null) {
            schematics.remove(schematic.id());
            shelf.load(previousShelf);
        } else {
            schematics.put(prior.id(), prior);
        }
        pendingSave = wasPending;
        return false;
    }

    public synchronized void removeSchematic(UUID id) {
        if (schematics.remove(id) != null) {
            shelf.forget(id);
            save();
        }
    }

    public void markShelfChanged() {
        save();
    }

    public static synchronized void reload() {
        flushPending();
        if (instance == null || (!instance.pendingSave
                && (instance.diskStamp == null || !instance.diskStamp.equals(stamp(instance.target))))) {
            instance = load(file());
        }
    }

    public static synchronized void flushPending() {
        if (instance != null && instance.pendingSave) {
            instance.save();
        }
    }

    public static void warm(MinecraftServer server) {
        get();
    }
}
