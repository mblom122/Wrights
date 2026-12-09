package com.wrights.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** One fuel item burning in a personal wrightport: ticks left, and the ticks it started with for the gauge. */
public record PortBurn(int left, int total) {
    public static final PortBurn NONE = new PortBurn(0, 0);

    public static final Codec<PortBurn> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("left").forGetter(PortBurn::left),
            Codec.INT.fieldOf("total").forGetter(PortBurn::total)
    ).apply(instance, PortBurn::new));

    public static final StreamCodec<ByteBuf, PortBurn> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PortBurn::left,
            ByteBufCodecs.VAR_INT, PortBurn::total,
            PortBurn::new);

    public PortBurn {
        left = Math.max(0, left);
        total = Math.max(left, total);
    }

    public boolean burning() {
        return left > 0;
    }
}
