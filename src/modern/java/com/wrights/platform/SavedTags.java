package com.wrights.platform;

import com.mojang.serialization.MapCodec;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Turns what the game reads from and writes to into a tag, which the mod uses. */
final class SavedTags {
    private static final MapCodec<CompoundTag> WHOLE = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    private SavedTags() {
    }

    /** All that is saved there, also what is not ours. */
    static CompoundTag read(ValueInput input) {
        return input.read(WHOLE).orElseGet(CompoundTag::new);
    }

    static void write(ValueOutput output, CompoundTag tag) {
        output.store(WHOLE, tag);
    }
}
