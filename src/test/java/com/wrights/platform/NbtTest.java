package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** These answers must be the same on every Minecraft version, or old worlds load differently. */
class NbtTest {
    private static final UUID ID = UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");
    private static final int[] ID_INTS = {0x01234567, 0x89abcdef, 0x01234567, 0x89abcdef};

    @Test
    void missingKeysGiveEmptyValues() {
        CompoundTag tag = new CompoundTag();
        assertEquals(0, Nbt.getInt(tag, "x"));
        assertEquals(0L, Nbt.getLong(tag, "x"));
        assertEquals(0.0, Nbt.getDouble(tag, "x"));
        assertEquals(0f, Nbt.getFloat(tag, "x"));
        assertEquals(0, Nbt.getByte(tag, "x"));
        assertEquals(0, Nbt.getShort(tag, "x"));
        assertFalse(Nbt.getBoolean(tag, "x"));
        assertEquals("", Nbt.getString(tag, "x"));
        assertTrue(Nbt.getCompound(tag, "x").isEmpty());
        assertTrue(Nbt.getList(tag, "x", Tag.TAG_COMPOUND).isEmpty());
        assertEquals(0, Nbt.getIntArray(tag, "x").length);
        assertEquals(0, Nbt.getLongArray(tag, "x").length);
        assertEquals(0, Nbt.getByteArray(tag, "x").length);
        assertFalse(Nbt.hasUUID(tag, "x"));
        assertEquals(Optional.empty(), Nbt.readBlockPos(tag, "x"));
        assertTrue(Nbt.keys(tag).isEmpty(), "reading must not add keys");
    }

    @Test
    void anotherTypeGivesEmptyValuesAndNumbersConvert() {
        CompoundTag tag = new CompoundTag();
        tag.putString("text", "12");
        tag.putDouble("number", 7.9);
        assertEquals(0, Nbt.getInt(tag, "text"));
        assertTrue(Nbt.getCompound(tag, "text").isEmpty());
        assertEquals("", Nbt.getString(tag, "number"));
        assertEquals(7, Nbt.getInt(tag, "number"));
        assertEquals(7L, Nbt.getLong(tag, "number"));
        assertTrue(Nbt.contains(tag, "number", Tag.TAG_ANY_NUMERIC));
        assertFalse(Nbt.contains(tag, "number", Tag.TAG_INT));
        assertFalse(Nbt.contains(tag, "text", Tag.TAG_ANY_NUMERIC));
        assertEquals(Set.of("text", "number"), Nbt.keys(tag));
    }

    @Test
    void storedCompoundsAreLiveAndMissingOnesAreNot() {
        CompoundTag tag = new CompoundTag();
        tag.put("in", new CompoundTag());
        Nbt.getCompound(tag, "in").putInt("a", 3);
        assertEquals(3, Nbt.getInt(Nbt.getCompound(tag, "in"), "a"));
        Nbt.getCompound(tag, "missing").putInt("a", 3);
        assertFalse(tag.contains("missing"));
    }

    @Test
    void listsCheckTheirElementType() {
        CompoundTag tag = new CompoundTag();
        ListTag names = new ListTag();
        names.add(StringTag.valueOf("Pip"));
        tag.put("names", names);
        assertEquals("Pip", Nbt.getString(Nbt.getList(tag, "names", Tag.TAG_STRING), 0));
        assertTrue(Nbt.getList(tag, "names", Tag.TAG_COMPOUND).isEmpty());
        assertEquals("", Nbt.getString(names, 5));
        assertTrue(Nbt.getCompound(names, 0).isEmpty());
    }

    @Test
    void idsKeepTheFourIntFormOfOldWorlds() {
        CompoundTag old = new CompoundTag();
        old.putIntArray("owner", ID_INTS);
        assertTrue(Nbt.hasUUID(old, "owner"));
        assertEquals(ID, Nbt.getUUID(old, "owner"));
        CompoundTag now = new CompoundTag();
        Nbt.putUUID(now, "owner", ID);
        assertEquals(old, now);
        assertArrayEquals(ID_INTS, Nbt.createUUID(ID).getAsIntArray());
        assertEquals(ID, Nbt.loadUUID(new IntArrayTag(ID_INTS)));
        old.putIntArray("short", new int[]{1, 2, 3});
        assertFalse(Nbt.hasUUID(old, "short"));
    }

    @Test
    void positionsKeepTheThreeIntFormOfOldWorlds() {
        CompoundTag old = new CompoundTag();
        old.putIntArray("pos", new int[]{-12, 64, 3000});
        BlockPos pos = new BlockPos(-12, 64, 3000);
        assertEquals(Optional.of(pos), Nbt.readBlockPos(old, "pos"));
        assertEquals(old.get("pos"), Nbt.writeBlockPos(pos));
        old.putIntArray("pos", new int[]{1, 2});
        assertEquals(Optional.empty(), Nbt.readBlockPos(old, "pos"));
    }
}
