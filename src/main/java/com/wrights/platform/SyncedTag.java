package com.wrights.platform;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataSerializer;
//? if >=26.1 {
/*import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
*///?} else {
import net.minecraft.network.syncher.EntityDataSerializers;
//?}

/** Sends a tag that belongs to an entity to those who see it. */
public final class SyncedTag {
    private SyncedTag() {}

    //? if >=26.1 {
    /*// The game has none of its own any more. Registering.start registers this one.
    public static final EntityDataSerializer<CompoundTag> TAG = new EntityDataSerializer<>() {
        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, CompoundTag> codec() { return ByteBufCodecs.TRUSTED_COMPOUND_TAG; }

        @Override
        public CompoundTag copy(CompoundTag tag) { return tag.copy(); }
    };
    *///?} else {
    public static final EntityDataSerializer<CompoundTag> TAG = EntityDataSerializers.COMPOUND_TAG;
    //?}
}
