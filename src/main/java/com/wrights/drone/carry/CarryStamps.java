package com.wrights.drone.carry;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import com.wrights.WrightsMod;
import com.wrights.platform.Chunks;
import com.wrights.platform.Registering;

/** The numbers of lifts and drops, stored in the chunk they changed and written to the disk together with that change. */
public final class CarryStamps {
    public static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, WrightsMod.MOD_ID);
    private static final Supplier<AttachmentType<List<Long>>> MOVES = TYPES.register("carry_moves",
            () -> Registering.saved(AttachmentType.<List<Long>>builder(() -> List.of()), Codec.LONG.listOf(), list -> !list.isEmpty()));

    private CarryStamps() {
    }

    public static Set<Long> of(ChunkAccess chunk) {
        ChunkAccess real = chunk instanceof ImposterProtoChunk imposter ? imposter.getWrapped() : chunk;
        return real.hasData(MOVES) ? new HashSet<>(real.getData(MOVES)) : new HashSet<>();
    }

    static void add(ChunkAccess chunk, long number) {
        Set<Long> numbers = of(chunk);
        numbers.add(number);
        set(chunk, numbers);
    }

    /** A chunk without numbers carries no trace of this. */
    static void set(ChunkAccess chunk, Set<Long> numbers) {
        if (numbers.equals(of(chunk))) {
            return;
        }
        if (numbers.isEmpty()) {
            chunk.removeData(MOVES);
        } else {
            chunk.setData(MOVES, List.copyOf(numbers));
        }
        Chunks.changed(chunk);
    }
}
