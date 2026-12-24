package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.network.StoragePayloads;

import org.junit.jupiter.api.Test;

class StorageTagsTest {
    private static StoragePayloads.TagView tag(String name) {
        return new StoragePayloads.TagView(new BlockPos(1, 64, 1), Optional.empty(), ChestRole.STORAGE, ChestFilter.any(), 0, name);
    }

    @Test
    void theNameThePlayerGaveIsTheFirstLine() {
        var lines = StorageTags.lines(tag("Sand pit"), Component.literal("Sand"), false);
        assertEquals(3, lines.size());
        assertEquals("Sand pit", lines.get(0).text().getString());
        assertEquals(HoloStyle.TEXT, lines.get(0).color());
        assertEquals(StorageTool.color(ChestRole.STORAGE), lines.get(1).color());
        assertEquals("Sand", lines.get(2).text().getString());
    }

    @Test
    void aChestWithoutANameShowsOnlyItsRoleAndWhatItIsFor() {
        assertEquals(2, StorageTags.lines(tag(""), Component.literal("Sand"), false).size());
        assertEquals(1, StorageTags.lines(tag("  "), null, false).size());
        assertEquals(StorageTags.lines(tag(""), null, false).get(0).color(), StorageTags.lines(tag("Named"), null, false).get(1).color());
    }
}
