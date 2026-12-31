package com.wrights.platform;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

public final class Buffers {
    private Buffers() {}

    /** No more than that many, whatever the sender says. */
    public static long[] longs(FriendlyByteBuf buf, int most) {
        int size = buf.readVarInt();
        if (size < 0 || size > most || size > buf.readableBytes() / Long.BYTES) {
            throw new DecoderException("LongArray with size " + size + " is bigger than allowed " + most);
        }
        long[] all = new long[size];
        for (int i = 0; i < size; i++) {
            all[i] = buf.readLong();
        }
        return all;
    }

    //? if >=26.1 {
    /*public static Component component(FriendlyByteBuf buf) { return buf.readLenientJsonWithCodec(ComponentSerialization.CODEC); }
    *///?} else {
    /** Text written with {@link FriendlyByteBuf#writeJsonWithCodec}. */
    public static Component component(FriendlyByteBuf buf) { return buf.readJsonWithCodec(ComponentSerialization.CODEC); }
    //?}
}
