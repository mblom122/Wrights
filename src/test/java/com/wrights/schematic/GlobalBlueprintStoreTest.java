package com.wrights.schematic;

import com.wrights.platform.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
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

    // Empty schematics let these file tests run outside the Minecraft registry bootstrap.
    private static GlobalBlueprintStore loadEmptyDesigns(Path main) {
        return GlobalBlueprintStore.load(main, raw -> Schematic.load(raw, null));
    }

    @Test
    void staleSaveKeepsExternalUpdatesAndDeletionsAndMergesPlayerMetadata() {
        Path main = dir.resolve("library.dat");
        UUID folder = UUID.randomUUID();
        UUID added = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        var design = new Schematic(UUID.randomUUID(), 1, 1, 1, List.of());
        var removed = new Schematic(UUID.randomUUID(), 1, 1, 1, List.of());
        var first = loadEmptyDesigns(main);
        first.shelf().createFolder(folder, null, "Before", Map.of());
        first.shelf().noteUse(player, design.id());
        assertTrue(first.putIfSaved(design));
        assertTrue(first.putIfSaved(removed));
        var second = loadEmptyDesigns(main);

        first.shelf().rename(folder, "Edited elsewhere");
        first.shelf().move(design.id(), false, folder, 0, Map.of(design.id(), design.name()));
        first.shelf().toggleFavorite(player, design.id());
        first.shelf().noteUse(player, design.id());
        assertTrue(first.putIfSaved(design.withName("New design")));
        first.removeSchematic(removed.id());

        second.shelf().createFolder(added, folder, "Here", Map.of());
        second.shelf().setOpen(player, folder, true);
        second.shelf().noteUse(player, design.id());
        assertTrue(second.save());
        assertTrue(second.save());

        var restored = loadEmptyDesigns(main);
        assertEquals("New design", restored.schematic(design.id()).orElseThrow().name());
        assertTrue(restored.schematic(removed.id()).isEmpty());
        assertEquals("Edited elsewhere", restored.shelf().folder(folder).name());
        assertEquals(folder, restored.shelf().folder(added).parent());
        assertEquals(folder, restored.shelf().parentOf(design.id()));
        assertTrue(restored.shelf().favorite(player, design.id()));
        assertTrue(restored.shelf().openFolders(player).contains(folder));
        assertEquals(3, restored.shelf().uses(player, design.id()));
    }

    @Test
    void missingModRetainsOriginalBlockAndShelfAcrossSaves() throws IOException {
        Path main = dir.resolve("library.dat");
        UUID folder = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        var design = new Schematic(id, 1, 1, 1, List.of());
        CompoundTag original = design.save();
        CompoundTag block = new CompoundTag();
        CompoundTag state = new CompoundTag();
        state.putString("Name", "missing_mod:machine");
        block.put("state", state);
        block.putString("custom", "unique machine data");
        ListTag blocks = new ListTag();
        blocks.add(block);
        original.put("blocks", blocks);
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        list.add(original);
        root.put("schematics", list);
        var shelf = new BlueprintShelf();
        shelf.createFolder(folder, null, "Machines", Map.of());
        shelf.placeAfter(id, false, folder, null, Map.of(id, design.name()));
        root.put("shelf", shelf.save());
        NbtIo.writeCompressed(root, main);

        // Simulate the default air fallback without bootstrapping a real block registry.
        var store = GlobalBlueprintStore.load(main, tag -> design);
        assertTrue(store.schematic(id).isEmpty());
        assertFalse(store.putIfSaved(design));
        store.shelf().rename(folder, "Factory");
        assertTrue(store.save());
        assertTrue(store.save());
        var saved = NbtIo.readCompressed(main, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        assertEquals(1, Nbt.getList(saved, "schematics", Tag.TAG_COMPOUND).size());
        assertEquals(original, Nbt.getCompound(Nbt.getList(saved, "schematics", Tag.TAG_COMPOUND), 0));
        var again = GlobalBlueprintStore.load(main, tag -> design);
        assertTrue(again.schematics().isEmpty());
        assertEquals("Factory", again.shelf().folder(folder).name());
        assertEquals(folder, again.shelf().parentOf(id));
    }

    @Test
    void failedCaptureReplacementDoesNotShadowTheOriginalGlobalBlueprint() throws IOException {
        var global = loadEmptyDesigns(dir.resolve("library.dat"));
        var world = new SchematicLibrary();
        UUID id = UUID.randomUUID();
        var original = new Schematic(id, 1, 1, 1, List.of());
        assertTrue(global.putIfSaved(original));
        world.putSchematic(original.withName("Revised"));
        try (var channel = FileChannel.open(dir.resolve("library.dat.lock"), StandardOpenOption.WRITE);
                var lock = channel.lock()) {
            var fallback = world.moveCaptureToGlobal(id, global).orElseThrow();
            assertNotEquals(id, fallback.id());
            assertTrue(world.schematic(id).isEmpty());
            assertEquals("Revised", world.schematic(fallback.id()).orElseThrow().name());
            assertSame(original, global.schematic(id).orElseThrow());
        }
        UUID local = world.schematics().iterator().next().id();
        assertTrue(world.moveCaptureToGlobal(local, global).isEmpty());
        assertTrue(world.schematics().isEmpty());
        assertEquals(2, global.schematics().size());
    }

    @Test
    void failedMoveLeavesTheStoreUnchangedSoTheOriginalCanStay() throws IOException {
        Path main = dir.resolve("library.dat");
        var store = GlobalBlueprintStore.load(main);
        assertTrue(store.save());
        byte[] before = Files.readAllBytes(main);
        UUID id = UUID.randomUUID();
        var blueprint = new Schematic(id, 1, 1, 1, List.of());
        try (var channel = FileChannel.open(dir.resolve("library.dat.lock"), StandardOpenOption.WRITE);
                var lock = channel.lock()) {
            assertFalse(store.putIfSaved(blueprint));
            assertTrue(store.schematic(id).isEmpty());
            assertArrayEquals(before, Files.readAllBytes(main));
        }
        assertTrue(store.putIfSaved(blueprint));
        assertTrue(store.schematic(id).isPresent());
        try (var channel = FileChannel.open(dir.resolve("library.dat.lock"), StandardOpenOption.WRITE);
                var lock = channel.lock()) {
            assertFalse(store.putIfSaved(blueprint.withName("Unwritten")));
            assertSame(blueprint, store.schematic(id).orElseThrow());
        }
    }
}
