package com.wrights.platform;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

public final class Ids {
    private Ids() {}

    /** The id of a registry entry or dimension, such as {@code minecraft:overworld}. */
    public static ResourceLocation of(ResourceKey<?> key) { return key.location(); }
}
