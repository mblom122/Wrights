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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;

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
    private boolean pendingSave;

    private final Map<UUID, Schematic> schematics = new HashMap<>();
    private final BlueprintShelf shelf = new BlueprintShelf();
    /** True after a load that skipped something, so saves leave the last good backup alone. */
    private boolean protectBackup;
    /**
     * Blueprint ids that were in the file the last time this store read or wrote it. Anything in the
     * file that is not in here was added by another Minecraft instance.
     */
    private final Set<UUID> onDisk = new HashSet<>();
    /** Identifies the file as this store last saw it, so an unchanged file is not read again. */
    private record Stamp(FileTime modified, long bytes) {}
    private Stamp diskStamp;

    private GlobalBlueprintStore(Path target) {
        this.target = target;
    }

    private static Stamp stamp(Path path) {
        try {
            var attributes = Files.readAttributes(path, BasicFileAttributes.class);
            return new Stamp(attributes.lastModifiedTime(), attributes.size());
        } catch (IOException ex) {
            return null;
        }
    }

    private void noteOnDisk(Stamp stamp) {
        onDisk.clear();
        onDisk.addAll(schematics.keySet());
        diskStamp = stamp;
    }

    /**
     * Another instance may have saved since this one loaded, and a plain save would overwrite its
     * blueprints. Adds any the file has that this store has never seen. Blueprints deleted here stay
     * deleted, and deletions made elsewhere are not copied, so the worst case is a blueprint that
     * comes back rather than one that is lost.
     */
    private void mergeFromDisk() throws IOException {
        if (Files.notExists(target) || (diskStamp != null && diskStamp.equals(stamp(target)))) {
            return;
        }
        Read other = read(target, target);
        if (other == null || !other.clean()) {
            // A new, unreadable file may contain another instance's only copy of a design.
            throw new IOException("Blueprint library changed and could not be read cleanly");
        }
        for (Schematic schematic : other.store().schematics.values()) {
            UUID id = schematic.id();
            if (!schematics.containsKey(id) && !onDisk.contains(id)) {
                schematics.put(id, schematic);
                WrightsMod.LOGGER.info("Kept blueprint {} that another Minecraft instance saved", id);
            }
        }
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
        Stamp before = stamp(main);
        GlobalBlueprintStore store = choose(main);
        store.noteOnDisk(before);
        return store;
    }

    private static GlobalBlueprintStore choose(Path main) {
        boolean present = Files.isRegularFile(main);
        Read first = present ? read(main, main) : null;
        if (first != null && first.clean()) {
            return first.store();
        }
        if (present) {
            keepCopy(main);
        }
        Path backup = backupFile(main);
        Read second = Files.isRegularFile(backup) ? read(backup, main) : null;
        if (second != null && second.clean()
                && (first == null || second.store().schematics.size() > first.store().schematics.size())) {
            WrightsMod.LOGGER.warn("Using the Wrights blueprint backup {}", backup);
            // The main file on disk is the damaged one. The first save must not copy it over this backup.
            second.store().protectBackup = present;
            return second.store();
        }
        if (first != null) {
            return first.store();
        }
        GlobalBlueprintStore recovered = second != null ? second.store() : new GlobalBlueprintStore(main);
        recovered.protectBackup = present || second != null;
        return recovered;
    }

    /** Returns null when the file cannot be read at all. A bad entry is skipped and marks the read unclean. */
    private static Read read(Path path, Path main) {
        GlobalBlueprintStore store = new GlobalBlueprintStore(main);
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
                    Schematic schematic = Schematic.load(schematics.getCompound(i), BuiltInRegistries.BLOCK.asLookup());
                    if (store.schematics.putIfAbsent(schematic.id(), schematic) != null) {
                        clean = false;
                        WrightsMod.LOGGER.warn("Duplicate blueprint {} in {}", schematic.id(), path);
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
     */
    public synchronized void save() {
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
                mergeFromDisk();
                CompoundTag tag = new CompoundTag();
                ListTag list = new ListTag();
                for (Schematic schematic : schematics.values()) {
                    list.add(schematic.save());
                }
                tag.put("schematics", list);
                tag.put("shelf", shelf.save());
                writeLibrary(tag);
                protectBackup = false;
                noteOnDisk(stamp(target));
                pendingSave = false;
            }
        } catch (IOException | OverlappingFileLockException ex) {
            WrightsMod.LOGGER.warn("Could not save global Wrights blueprints to {}. Changes kept in memory for retry", target, ex);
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

    public void putSchematic(Schematic schematic) {
        schematics.put(schematic.id(), schematic);
        save();
    }

    public void removeSchematic(UUID id) {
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
        if (instance == null || !instance.pendingSave) {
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
