package com.wrights.platform;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
//? if >=26.1 {
/*import net.minecraft.world.level.chunk.storage.SerializableChunkData;
*///?} else {
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
//?}

import java.util.concurrent.CompletableFuture;

/** Saves a chunk at once, as the game itself does it. */
public final class ChunkFiles {
    private ChunkFiles() {}

    //? if >=26.1 {
    /*public static CompletableFuture<Void> write(ServerLevel level, LevelChunk chunk) {
        SerializableChunkData data = SerializableChunkData.copyOf(level, chunk);
        NeoForge.EVENT_BUS.post(new ChunkDataEvent.Save(chunk, level, data));
        return level.getChunkSource().chunkMap.write(chunk.getPos(), data::write);
    }

    public static void await(ServerLevel level) { level.getChunkSource().chunkMap.synchronize(true).join(); }
    *///?} else {
    /** Done when the chunk is handed to the disk. */
    public static CompletableFuture<Void> write(ServerLevel level, LevelChunk chunk) {
        CompoundTag tag = ChunkSerializer.write(level, chunk);
        NeoForge.EVENT_BUS.post(new ChunkDataEvent.Save(chunk, level, tag));
        return level.getChunkSource().chunkMap.write(chunk.getPos(), tag);
    }

    /** Waits until all that was written is on the disk. */
    public static void await(ServerLevel level) { level.getChunkSource().chunkMap.flushWorker(); }
    //?}
}
