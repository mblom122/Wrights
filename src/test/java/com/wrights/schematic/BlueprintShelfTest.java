package com.wrights.schematic;

import com.wrights.platform.Nbt;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlueprintShelfTest {
    @Test
    void deepFoldersCannotBeMovedIntoTheirOwnChildren() {
        var shelf = new BlueprintShelf();
        UUID root = UUID.randomUUID();
        assertTrue(shelf.createFolder(root, null, "Root", Map.of()));
        UUID parent = root;
        for (int i = 0; i < 70; i++) {
            UUID child = UUID.randomUUID();
            assertTrue(shelf.createFolder(child, parent, "Nested", Map.of()));
            parent = child;
        }
        shelf.move(root, true, parent, 0, Map.of());
        assertNull(shelf.folder(root).parent());
        assertEquals(71, shelf.folders().size());
    }

    @Test
    void cyclicSaveRetainsBothFoldersAndBreaksTheCycle() {
        var shelf = new BlueprintShelf();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        shelf.createFolder(a, null, "A", Map.of());
        shelf.createFolder(b, a, "B", Map.of());
        var saved = shelf.save();
        var list = Nbt.getList(saved, "folders", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            if (a.equals(Nbt.getUUID(Nbt.getCompound(list, i), "id"))) {
                Nbt.putUUID(Nbt.getCompound(list, i), "parent", b);
            }
        }
        shelf.load(saved);
        assertEquals(2, shelf.folders().size());
        assertTrue(shelf.folder(a).parent() == null || shelf.folder(b).parent() == null);
    }
}
