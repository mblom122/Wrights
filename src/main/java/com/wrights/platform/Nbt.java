package com.wrights.platform;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
//? if >=26.1 {
/*import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NumericTag;
*///?} else {
import net.minecraft.nbt.NbtUtils;
//?}

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Reads and writes saved data. A missing key, or one of another type, gives 0, false, "" or an empty
 * tag, list or array. Worlds and blueprints rely on that, so every game version must answer the same.
 */
public final class Nbt {
    private Nbt() {}

    //? if >=26.1 {
    /*public static CompoundTag parse(String text) throws CommandSyntaxException { return TagParser.parseCompoundFully(text); }

    public static int getInt(CompoundTag tag, String key) { return tag.getIntOr(key, 0); }
    public static long getLong(CompoundTag tag, String key) { return tag.getLongOr(key, 0); }
    public static double getDouble(CompoundTag tag, String key) { return tag.getDoubleOr(key, 0); }
    public static float getFloat(CompoundTag tag, String key) { return tag.getFloatOr(key, 0); }
    public static boolean getBoolean(CompoundTag tag, String key) { return getByte(tag, key) != 0; }
    public static byte getByte(CompoundTag tag, String key) { return tag.getByteOr(key, (byte) 0); }
    public static short getShort(CompoundTag tag, String key) { return tag.getShortOr(key, (short) 0); }
    public static String getString(CompoundTag tag, String key) { return tag.getStringOr(key, ""); }
    public static int[] getIntArray(CompoundTag tag, String key) { return tag.getIntArray(key).orElseGet(() -> new int[0]); }
    public static long[] getLongArray(CompoundTag tag, String key) { return tag.getLongArray(key).orElseGet(() -> new long[0]); }
    public static byte[] getByteArray(CompoundTag tag, String key) { return tag.getByteArray(key).orElseGet(() -> new byte[0]); }

    public static CompoundTag getCompound(CompoundTag tag, String key) { return tag.getCompoundOrEmpty(key); }

    public static ListTag getList(CompoundTag tag, String key, int elementType) {
        ListTag list = tag.getListOrEmpty(key);
        // A list may hold several types now. One that does is none that this mod has saved.
        return list.stream().allMatch(each -> each.getId() == elementType) ? list : new ListTag();
    }

    public static int getInt(ListTag list, int index) { return at(list, index) instanceof IntTag number ? number.intValue() : 0; }
    public static double getDouble(ListTag list, int index) { return at(list, index) instanceof DoubleTag number ? number.doubleValue() : 0; }
    public static float getFloat(ListTag list, int index) { return at(list, index) instanceof FloatTag number ? number.floatValue() : 0; }
    public static String getString(ListTag list, int index) {
        Tag tag = at(list, index);
        return tag == null ? "" : tag.asString().orElseGet(tag::toString);
    }
    public static CompoundTag getCompound(ListTag list, int index) { return list.getCompoundOrEmpty(index); }
    public static ListTag getList(ListTag list, int index) { return list.getListOrEmpty(index); }
    public static int[] getIntArray(ListTag list, int index) { return list.getIntArray(index).orElseGet(() -> new int[0]); }
    public static long[] getLongArray(ListTag list, int index) { return list.getLongArray(index).orElseGet(() -> new long[0]); }
    private static Tag at(ListTag list, int index) { return index >= 0 && index < list.size() ? list.get(index) : null; }

    public static Set<String> keys(CompoundTag tag) { return tag.keySet(); }

    public static boolean contains(CompoundTag tag, String key, int type) {
        Tag there = tag.get(key);
        return there != null && (there.getId() == type || type == 99 && there instanceof NumericTag); // 99: any number
    }

    public static UUID getUUID(CompoundTag tag, String key) { return loadUUID(tag.get(key)); }
    public static boolean hasUUID(CompoundTag tag, String key) { return tag.get(key) instanceof IntArrayTag four && four.getAsIntArray().length == 4; }
    public static void putUUID(CompoundTag tag, String key, UUID id) { tag.put(key, createUUID(id)); }
    public static UUID loadUUID(Tag tag) {
        if (tag instanceof IntArrayTag four && four.getAsIntArray().length == 4) {
            return UUIDUtil.uuidFromIntArray(four.getAsIntArray());
        }
        throw new IllegalArgumentException("Expected an id of four ints, but found " + tag);
    }
    public static IntArrayTag createUUID(UUID id) { return new IntArrayTag(UUIDUtil.uuidToIntArray(id)); }

    public static Optional<BlockPos> readBlockPos(CompoundTag tag, String key) {
        int[] three = getIntArray(tag, key);
        return three.length == 3 ? Optional.of(new BlockPos(three[0], three[1], three[2])) : Optional.empty();
    }
    public static Tag writeBlockPos(BlockPos pos) { return new IntArrayTag(new int[] {pos.getX(), pos.getY(), pos.getZ()}); }

    public static String text(Tag tag) { return tag.asString().orElseGet(tag::toString); }
    public static byte elementType(ListTag list) {
        byte type = list.isEmpty() ? Tag.TAG_END : list.get(0).getId();
        return list.stream().allMatch(each -> each.getId() == type) ? type : Tag.TAG_END;
    }
    *///?} else {
    /** Reads a tag that was written with {@code toString}. */
    public static CompoundTag parse(String text) throws CommandSyntaxException { return TagParser.parseTag(text); }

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

    /** The words in a tag of its own, as in a list. */
    public static String text(Tag tag) { return tag.getAsString(); }
    /** What all in the list are, or {@link Tag#TAG_END} when it is empty or they are not alike. */
    public static byte elementType(ListTag list) { return list.getElementType(); }
    //?}
}
