package com.wrights.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;

/** Forge Energy a Crystal Grower uses each tick on this server. Sent at login and when it changes. */
public record GrowerPriceSync(int perTick) implements CustomPacketPayload {
    public static final Type<GrowerPriceSync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "grower_price"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GrowerPriceSync> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GrowerPriceSync::perTick, GrowerPriceSync::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
