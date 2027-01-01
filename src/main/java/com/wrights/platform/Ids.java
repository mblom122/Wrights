package com.wrights.platform;

import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.Item;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderSet;
import java.util.Optional;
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

    // What lists and rules from older versions call them.
    private static final java.util.Map<ResourceLocation, ResourceLocation> RENAMED = java.util.Map.of(ResourceLocation.withDefaultNamespace("chain"), ResourceLocation.withDefaultNamespace("iron_chain"));

    public static Item item(ResourceLocation id) { return BuiltInRegistries.ITEM.getValue(RENAMED.getOrDefault(id, id)); }
    public static Block block(ResourceLocation id) { return BuiltInRegistries.BLOCK.getValue(RENAMED.getOrDefault(id, id)); }
    public static Item asked(ItemInput input) { return input.item().value(); }
    public static Optional<HolderSet.Named<Item>> tagged(TagKey<Item> tag) { return BuiltInRegistries.ITEM.get(tag); }
    public static net.minecraft.network.chat.Component name(Item item) { return net.minecraft.network.chat.Component.translatable(item.getDescriptionId()); }
    *///?} else {
    /** The id of a registry entry or dimension, such as {@code minecraft:overworld}. */
    public static ResourceLocation of(ResourceKey<?> key) { return key.location(); }
    /** For reading saved blocks and the like. */
    public static <T> net.minecraft.core.HolderLookup.RegistryLookup<T> lookup(Registry<T> registry) { return registry.asLookup(); }

    public static ResourceLocation read(FriendlyByteBuf buf) { return buf.readResourceLocation(); }
    public static void write(FriendlyByteBuf buf, ResourceLocation id) { buf.writeResourceLocation(id); }

    /** Air when there is no such item. */
    public static Item item(ResourceLocation id) { return BuiltInRegistries.ITEM.get(id); }
    /** Air when there is no such block. */
    public static Block block(ResourceLocation id) { return BuiltInRegistries.BLOCK.get(id); }
    /** The item somebody has named in a command. */
    public static Item asked(ItemInput input) { return input.getItem(); }
    public static Optional<HolderSet.Named<Item>> tagged(TagKey<Item> tag) { return BuiltInRegistries.ITEM.getTag(tag); }
    /** What the kind of item is called, whatever somebody has named one of them. */
    public static net.minecraft.network.chat.Component name(Item item) { return item.getDescription(); }
    //?}
}
