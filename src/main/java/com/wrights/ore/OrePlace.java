package com.wrights.ore;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/** A chunk in a dimension. */
public record OrePlace(String dimension, long chunk) {
    public static OrePlace of(Level level, ChunkPos chunk) {
        return of(level.dimension(), chunk.toLong());
    }

    static OrePlace of(ResourceKey<Level> dimension, long chunk) {
        return new OrePlace(dimension.location().toString(), chunk);
    }

    public ChunkPos pos() {
        return new ChunkPos(chunk);
    }
}
