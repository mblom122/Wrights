package com.wrights.network;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.drone.Loadout;
import com.wrights.drone.UpgradeCheck;

/** A port asks what the wright shown in it lacks for its next tier. The answer is about the asking player's own assemblers and storage. */
public final class UpgradePayloads {
    private UpgradePayloads() {
    }

    public record Ask(UUID unit, Loadout parts) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Ask::unit, Loadout.STREAM_CODEC, Ask::parts, Ask::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Answer(UUID unit, UpgradeCheck check) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Answer> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Answer::unit, UpgradeCheck.STREAM_CODEC, Answer::check, Answer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
