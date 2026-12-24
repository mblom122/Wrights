package com.wrights.network;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.CraftDeliveries.Hangar;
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

    /** A screen asks which wrights of that port are in assemblers. Here and below the port's owner is taken to be the sender. */
    public record AwayAsk(Hangar home) implements CustomPacketPayload {
        public static final Type<AwayAsk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_away_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AwayAsk> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, AwayAsk::home, AwayAsk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The answer to {@link AwayAsk} and {@link RecallAsk}. */
    public record AwayAnswer(Hangar home, AssemblyTransfers.AwayList list) implements CustomPacketPayload {
        public static final Type<AwayAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_away_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AwayAnswer> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, AwayAnswer::home, AssemblyTransfers.AwayList.STREAM_CODEC, AwayAnswer::list, AwayAnswer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Calls a wright of that port back from the assembler. */
    public record RecallAsk(Hangar home, UUID id) implements CustomPacketPayload {
        public static final Type<RecallAsk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "upgrade_recall"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RecallAsk> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, RecallAsk::home, UUIDUtil.STREAM_CODEC, RecallAsk::id, RecallAsk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Does one of the {@link com.wrights.drone.WrightActions} with a wright, wherever in that port it is now. */
    public record WrightAct(Hangar home, UUID wright, int action) implements CustomPacketPayload {
        public static final Type<WrightAct> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightAct> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightAct::home, UUIDUtil.STREAM_CODEC, WrightAct::wright, ByteBufCodecs.VAR_INT, WrightAct::action, WrightAct::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record WrightName(Hangar home, UUID wright, String name) implements CustomPacketPayload {
        public static final Type<WrightName> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wright_name"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightName> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightName::home, UUIDUtil.STREAM_CODEC, WrightName::wright, ByteBufCodecs.stringUtf8(256), WrightName::name, WrightName::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record WrightsTake(Hangar home, List<UUID> wrights) implements CustomPacketPayload {
        public static final Type<WrightsTake> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wrights_take"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WrightsTake> STREAM_CODEC = StreamCodec.composite(
                Hangar.STREAM_CODEC, WrightsTake::home, UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(1024)), WrightsTake::wrights, WrightsTake::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
