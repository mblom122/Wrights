package com.wrights.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.wrights.WrightsMod;
import com.wrights.power.BeamLinking;
import com.wrights.storage.DigitalBinder;

/** The Beam Link a player has picked and not joined yet: whether there is one, and letting go of it. And clearing the links of a block. */
public final class BeamPayloads {
    private BeamPayloads() {
    }

    /** To the player's game each time a pick starts or ends, however it ends. */
    public record Picked(boolean on) implements CustomPacketPayload {
        public static final Type<Picked> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "beam_picked"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Picked> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeBoolean(value.on), buf -> new Picked(buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** A left-click with the controller in Link mode. */
    public record LetGo() implements CustomPacketPayload {
        public static final Type<LetGo> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "beam_let_go"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LetGo> STREAM_CODEC = StreamCodec.unit(new LetGo());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** A middle-click with the controller in Link mode, on a Beam Link, a chest or a digital storage. */
    public record Unlink(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Unlink> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "link_clear"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Unlink> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeBlockPos(value.pos), buf -> new Unlink(buf.readBlockPos()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Picked.TYPE, Picked.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> com.wrights.client.WrightsClientState.beamPicked = payload.on()));
        registrar.playToServer(LetGo.TYPE, LetGo.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> BeamLinking.letGo((ServerPlayer) context.player())));
        BlueprintNetwork.change(registrar, Unlink.TYPE, Unlink.STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> DigitalBinder.unlink((ServerPlayer) context.player(), payload.pos())));
    }
}
