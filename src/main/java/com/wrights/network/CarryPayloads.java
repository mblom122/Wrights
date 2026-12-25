package com.wrights.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.wrights.WrightsMod;
import com.wrights.drone.carry.CarryActions;
import com.wrights.util.Messages;

/** Lift this block; set the carried one down here. */
public final class CarryPayloads {
    private CarryPayloads() {
    }

    public record PickUp(BlockPos pos) implements CustomPacketPayload {
        public static final Type<PickUp> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "carry_pick_up"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PickUp> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeBlockPos(value.pos), buf -> new PickUp(buf.readBlockPos()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** @param turns quarter turns clockwise */
    public record Drop(BlockPos against, Direction face, int turns) implements CustomPacketPayload {
        public static final Type<Drop> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "carry_drop"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Drop> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(value.against);
                    buf.writeEnum(value.face);
                    buf.writeByte(value.turns);
                },
                buf -> new Drop(buf.readBlockPos(), buf.readEnum(Direction.class), buf.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** What the player's wright carries, as {@link com.wrights.drone.carry.CarryLook} makes it; empty for nothing. */
    public record Held(CompoundTag look) implements CustomPacketPayload {
        public static final Type<Held> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "carry_held"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Held> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeNbt(value.look), buf -> {
                    CompoundTag look = buf.readNbt();
                    return new Held(look == null ? new CompoundTag() : look);
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Held.TYPE, Held.STREAM_CODEC, CarryPayloads::held);
        BlueprintNetwork.change(registrar, PickUp.TYPE, PickUp.STREAM_CODEC, (payload, context) -> context.enqueueWork(() ->
                tell((ServerPlayer) context.player(), CarryActions.pickUp((ServerPlayer) context.player(), payload.pos()))));
        BlueprintNetwork.change(registrar, Drop.TYPE, Drop.STREAM_CODEC, (payload, context) -> context.enqueueWork(() ->
                tell((ServerPlayer) context.player(), CarryActions.drop((ServerPlayer) context.player(), payload.against(), payload.face(), payload.turns()))));
    }

    private static void held(Held payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.client.CarryTool.hold(payload.look()));
    }

    private static void tell(ServerPlayer player, CarryActions.Result result) {
        if (!result.ok()) {
            Messages.actionBar(player, result.reason());
        } else if (result.note() != null) {
            Messages.actionBar(player, result.note());
        }
    }
}
