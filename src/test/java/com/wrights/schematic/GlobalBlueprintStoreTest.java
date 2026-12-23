package com.wrights.schematic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GlobalBlueprintStoreTest {
    @TempDir Path dir;

    @Test
    void missingSchematicListFallsBackAndPreservesBackup() throws IOException {
        Path main = dir.resolve("library.dat");
        Path backup = dir.resolve("library.dat.bak");
        UUID folder = UUID.randomUUID();
        var store = GlobalBlueprintStore.load(main);
        assertTrue(store.shelf().createFolder(folder, null, "Workshop", Map.of()));
        store.save();
        store.save();
        byte[] good = Files.readAllBytes(backup);
        NbtIo.writeCompressed(new CompoundTag(), main);

        var restored = GlobalBlueprintStore.load(main);
        assertTrue(restored.shelf().isFolder(folder));
        restored.save();
        assertArrayEquals(good, Files.readAllBytes(backup));
        assertTrue(GlobalBlueprintStore.load(main).shelf().isFolder(folder));
    }

    @Test
    void failedExternalReadCannotRotateTheGoodBackup() throws IOException {
        Path main = dir.resolve("library.dat");
        Path backup = dir.resolve("library.dat.bak");
        var store = GlobalBlueprintStore.load(main);
        store.save();
        store.save();
        byte[] good = Files.readAllBytes(backup);
        byte[] truncated = {1, 2, 3};
        Files.write(main, truncated);
        store.save();
        assertArrayEquals(truncated, Files.readAllBytes(main));
        assertArrayEquals(good, Files.readAllBytes(backup));
    }

    @Test
    void busyWriterDoesNotOverwriteAndRetryPreservesThePendingEdit() throws IOException {
        Path main = dir.resolve("library.dat");
        var store = GlobalBlueprintStore.load(main);
        store.save();
        UUID folder = UUID.randomUUID();
        assertTrue(store.shelf().createFolder(folder, null, "Pending", Map.of()));
        try (var channel = FileChannel.open(dir.resolve("library.dat.lock"), StandardOpenOption.WRITE);
                var lock = channel.lock()) {
            store.save();
            assertFalse(GlobalBlueprintStore.load(main).shelf().isFolder(folder));
        }
        store.save();
        assertTrue(GlobalBlueprintStore.load(main).shelf().isFolder(folder));
        try (var files = Files.list(dir)) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")));
        }
    }
}
