package com.wrights.platform;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

public final class Ids {
    private Ids() {}

    //? if >=26.1 {
    /*public static ResourceLocation of(ResourceKey<?> key) { return key.identifier(); }
    public static <T> net.minecraft.core.HolderLookup.RegistryLookup<T> lookup(Registry<T> registry) { return registry; }

    public static ResourceLocation read(FriendlyByteBuf buf) { return buf.readIdentifier(); }
    public static void write(FriendlyByteBuf buf, ResourceLocation id) { buf.writeIdentifier(id); }
    *///?} else {
    /** The id of a registry entry or dimension, such as {@code minecraft:overworld}. */
    public static ResourceLocation of(ResourceKey<?> key) { return key.location(); }
    /** For reading saved blocks and the like. */
    public static <T> net.minecraft.core.HolderLookup.RegistryLookup<T> lookup(Registry<T> registry) { return registry.asLookup(); }

    public static ResourceLocation read(FriendlyByteBuf buf) { return buf.readResourceLocation(); }
    public static void write(FriendlyByteBuf buf, ResourceLocation id) { buf.writeResourceLocation(id); }
    //?}
}
