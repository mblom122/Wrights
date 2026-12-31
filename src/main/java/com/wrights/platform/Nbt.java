package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Reads and writes saved data. A missing key, or one of another type, gives 0, false, "" or an empty
 * tag, list or array. Worlds and blueprints rely on that, so every game version must answer the same.
 */
public final class Nbt {
    private Nbt() {}

    public static int getInt(CompoundTag tag, String key) { return tag.getInt(key); }
    public static long getLong(CompoundTag tag, String key) { return tag.getLong(key); }
    public static double getDouble(CompoundTag tag, String key) { return tag.getDouble(key); }
    public static float getFloat(CompoundTag tag, String key) { return tag.getFloat(key); }
    public static boolean getBoolean(CompoundTag tag, String key) { return tag.getBoolean(key); }
    public static byte getByte(CompoundTag tag, String key) { return tag.getByte(key); }
    public static short getShort(CompoundTag tag, String key) { return tag.getShort(key); }
    public static String getString(CompoundTag tag, String key) { return tag.getString(key); }
    public static int[] getIntArray(CompoundTag tag, String key) { return tag.getIntArray(key); }
    public static long[] getLongArray(CompoundTag tag, String key) { return tag.getLongArray(key); }
    public static byte[] getByteArray(CompoundTag tag, String key) { return tag.getByteArray(key); }

    /** The stored tag itself, or a new empty one that is not part of {@code tag}. */
    public static CompoundTag getCompound(CompoundTag tag, String key) { return tag.getCompound(key); }

    /** The stored list if its elements have this type, otherwise a new empty one. */
    public static ListTag getList(CompoundTag tag, String key, int elementType) { return tag.getList(key, elementType); }

    public static int getInt(ListTag list, int index) { return list.getInt(index); }
    public static double getDouble(ListTag list, int index) { return list.getDouble(index); }
    public static float getFloat(ListTag list, int index) { return list.getFloat(index); }
    public static String getString(ListTag list, int index) { return list.getString(index); }
    public static CompoundTag getCompound(ListTag list, int index) { return list.getCompound(index); }
    public static ListTag getList(ListTag list, int index) { return list.getList(index); }
    public static int[] getIntArray(ListTag list, int index) { return list.getIntArray(index); }
    public static long[] getLongArray(ListTag list, int index) { return list.getLongArray(index); }

    public static Set<String> keys(CompoundTag tag) { return tag.getAllKeys(); }

    /** Whether the key holds this type. {@link Tag#TAG_ANY_NUMERIC} accepts every number. */
    public static boolean contains(CompoundTag tag, String key, int type) { return tag.contains(key, type); }

    /** Ids are saved as four ints. Fails when the key is missing, so check {@link #hasUUID} first. */
    public static UUID getUUID(CompoundTag tag, String key) { return tag.getUUID(key); }
    public static boolean hasUUID(CompoundTag tag, String key) { return tag.hasUUID(key); }
    public static void putUUID(CompoundTag tag, String key, UUID id) { tag.putUUID(key, id); }
    public static UUID loadUUID(Tag tag) { return NbtUtils.loadUUID(tag); }
    public static IntArrayTag createUUID(UUID id) { return NbtUtils.createUUID(id); }

    /** Positions are saved as three ints. */
    public static Optional<BlockPos> readBlockPos(CompoundTag tag, String key) { return NbtUtils.readBlockPos(tag, key); }
    public static Tag writeBlockPos(BlockPos pos) { return NbtUtils.writeBlockPos(pos); }
}
