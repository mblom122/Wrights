package com.wrights.ore;

import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/** A chunk in a dimension. */
public record OrePlace(String dimension, long chunk) {
    public static OrePlace of(Level level, ChunkPos chunk) {
        return of(level.dimension(), Chunks.key(chunk));
    }

    static OrePlace of(ResourceKey<Level> dimension, long chunk) {
        return new OrePlace(Ids.of(dimension).toString(), chunk);
    }

    public ChunkPos pos() {
        return Chunks.of(chunk);
    }
}
