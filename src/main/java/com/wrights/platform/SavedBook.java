package com.wrights.platform;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
//? if >=26.1 {
/*import com.wrights.WrightsMod;

import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
*///?}
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.nio.file.Path;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * A list that is saved with the world, in a file of its own.
 *
 * <p>A book is always written by its own {@link #save(File, HolderLookup.Provider)}. Newer game versions would else write an
 * older copy from another thread, after a book that has to be on the disk at once has written a newer one.
 */
public abstract class SavedBook extends SavedData {
    //? if >=26.1 {
    /*private Kind<?> kind;

    public abstract CompoundTag save(CompoundTag tag, HolderLookup.Provider registries);

    public void save(File file, HolderLookup.Provider registries) {
        if (!unsaved()) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.put("data", save(new CompoundTag(), registries));
        NbtUtils.addCurrentDataVersion(tag);
        // Written later by another thread, so nothing in it may still be in use.
        CompoundTag copy = tag.copy();
        setDirty(false);
        DiskQueue.add(() -> {
            try {
                Files.createDirectories(file.toPath().getParent());
                IOUtilities.writeNbtCompressed(copy, file.toPath());
            } catch (IOException e) {
                WrightsMod.LOGGER.error("Could not save {}", file, e);
            }
        });
    }

    public final boolean unsaved() { return super.isDirty(); }

    // Asked only when the game saves. The book writes itself then, so the game has nothing to write.
    @Override
    public final boolean isDirty() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (unsaved() && kind != null && server != null) {
            save(kind.file(server).toFile(), server.registryAccess());
        }
        return false;
    }
    *///?} else {
    /** True when something in it is not saved yet. */
    public final boolean unsaved() { return isDirty(); }
    //?}

    /** One kind of book: the name of its file, how a new one is made and how a saved one is read. */
    public static final class Kind<T extends SavedBook> {
        private final String id;
        //? if >=26.1 {
        /*private final SavedDataType<T> type;

        public Kind(String id, Supplier<T> fresh, BiFunction<CompoundTag, HolderLookup.Provider, T> load) {
            this.id = id;
            this.type = new SavedDataType<>(Identifier.fromNamespaceAndPath(WrightsMod.MOD_ID, id), level -> mine(fresh.get()),
                    level -> CompoundTag.CODEC.xmap(tag -> mine(load.apply(tag, level.registryAccess())),
                            book -> book.save(new CompoundTag(), level.registryAccess())));
        }

        private T mine(T book) {
            ((SavedBook) book).kind = this;
            return book;
        }

        private WeakReference<MinecraftServer> moved = new WeakReference<>(null);

        public T get(MinecraftServer server) {
            if (moved.get() != server) {
                bringOld(server);
                moved = new WeakReference<>(server);
            }
            return server.overworld().getDataStorage().computeIfAbsent(type);
        }

        // Up to 1.21 it was with the world's own. The game moves only its own files when it brings a world up to date. Ours is
        // copied, so the old one is still there.
        private void bringOld(MinecraftServer server) {
            Path old = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(id + ".dat");
            Path file = file(server);
            if (Files.exists(file) || !Files.exists(old)) {
                return;
            }
            try {
                Files.createDirectories(file.getParent());
                Path half = file.resolveSibling(id + ".dat_moving");
                Files.copy(old, half, StandardCopyOption.REPLACE_EXISTING);
                Files.move(half, file, StandardCopyOption.REPLACE_EXISTING);
                WrightsMod.LOGGER.info("Brought {} from the older world", old);
            } catch (IOException e) {
                // Going on would save an empty one in its place.
                throw new UncheckedIOException("Could not bring " + old + " from the older world", e);
            }
        }

        public void set(MinecraftServer server, T book) { server.overworld().getDataStorage().set(type, mine(book)); }

        public Path file(MinecraftServer server) {
            return DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT))
                    .resolve("data").resolve(WrightsMod.MOD_ID).resolve(id + ".dat");
        }
        *///?} else {
        private final SavedData.Factory<T> factory;

        public Kind(String id, Supplier<T> fresh, BiFunction<CompoundTag, HolderLookup.Provider, T> load) {
            this.id = id;
            this.factory = new SavedData.Factory<>(fresh, load, null);
        }

        public T get(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(factory, id); }
        /** Puts another book in its place, as when the world is loaded again. */
        public void set(MinecraftServer server, T book) { server.overworld().getDataStorage().set(id, book); }

        public Path file(MinecraftServer server) { return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(id + ".dat"); }
        //?}
    }
}
