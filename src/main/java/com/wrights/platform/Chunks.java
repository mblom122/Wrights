package com.wrights.platform;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

public final class Chunks {
    private Chunks() {}

    //? if >=26.1 {
    /*public static int x(ChunkPos chunk) { return chunk.x(); }
    public static int z(ChunkPos chunk) { return chunk.z(); }
    public static ChunkPos at(BlockPos pos) { return ChunkPos.containing(pos); }
    public static ChunkPos of(long key) { return ChunkPos.unpack(key); }
    public static long key(ChunkPos chunk) { return chunk.pack(); }
    public static long key(int x, int z) { return ChunkPos.pack(x, z); }
    public static long key(BlockPos pos) { return ChunkPos.pack(pos); }

    public static void changed(ChunkAccess chunk) { chunk.markUnsaved(); }
    public static void saved(ChunkAccess chunk) { chunk.tryMarkSaved(); }
    *///?} else {
    public static int x(ChunkPos chunk) { return chunk.x; }
    public static int z(ChunkPos chunk) { return chunk.z; }
    /** The chunk that block is in. */
    public static ChunkPos at(BlockPos pos) { return new ChunkPos(pos); }
    /** The chunk with that number, see {@link #key(ChunkPos)}. */
    public static ChunkPos of(long key) { return new ChunkPos(key); }
    /** One number for the chunk. It is saved in worlds, so it must stay the same. */
    public static long key(ChunkPos chunk) { return chunk.toLong(); }
    public static long key(int x, int z) { return ChunkPos.asLong(x, z); }
    public static long key(BlockPos pos) { return ChunkPos.asLong(pos); }

    /** It has to be saved. */
    public static void changed(ChunkAccess chunk) { chunk.setUnsaved(true); }
    /** Nothing in it has to be saved. */
    public static void saved(ChunkAccess chunk) { chunk.setUnsaved(false); }
    //?}
}
