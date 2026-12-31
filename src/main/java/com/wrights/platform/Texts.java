package com.wrights.platform;

import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
/*import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.network.chat.ComponentSerialization;
*///?} else {
import net.minecraft.world.level.block.entity.BlockEntity;
//?}

import org.jetbrains.annotations.Nullable;

/** Saves and loads a name with its colours. The saved form is the same in every game version. */
public final class Texts {
    private Texts() {}

    //? if >=26.1 {
    /*public static String save(Component text, HolderLookup.Provider registries) {
        return ComponentSerialization.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), text).getOrThrow().toString();
    }

    public static @Nullable Component load(String saved, HolderLookup.Provider registries) {
        try {
            return ComponentSerialization.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(saved)).result().orElse(null);
        } catch (JsonParseException e) {
            return null;
        }
    }
    *///?} else {
    public static String save(Component text, HolderLookup.Provider registries) { return Component.Serializer.toJson(text, registries); }

    /** Null when it cannot be read. */
    public static @Nullable Component load(String saved, HolderLookup.Provider registries) { return BlockEntity.parseCustomNameSafe(saved, registries); }
    //?}
}
