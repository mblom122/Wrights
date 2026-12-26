package com.wrights.network;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.wrights.WrightsMod;
import com.wrights.drone.PlacedPortManage;

/** What the map of the player's placed ports and the server tell each other. */
public final class PortPayloads {
    /** No more ports than this are sent. */
    public static final int MOST = 512;

    private PortPayloads() {
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(MapAsk.TYPE, MapAsk.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> PlacedPortManage.map(player));
        });
        BlueprintNetwork.change(registrar, Join.TYPE, Join.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> PlacedPortManage.join(player, payload.dimension(), payload.pos(), payload.joins()));
        });
        BlueprintNetwork.change(registrar, Open.TYPE, Open.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> PlacedPortManage.open(player, payload.pos()));
        });
        BlueprintNetwork.change(registrar, OpenCarried.TYPE, OpenCarried.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> com.wrights.drone.PersonalHangars.openFromMenu(player, payload.kind(), payload.index()));
        });
        registrar.playToClient(PortMap.TYPE, PortMap.STREAM_CODEC, (payload, context) -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                context.enqueueWork(() -> com.wrights.client.PortSpots.hear(payload.ports()));
            }
        });
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String id) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, id));
    }

    /**
     * A placed port of the player's.
     *
     * @param bays   how many wrights it has room for, 0 when that is not known
     * @param joins  whether it works with other ports
     * @param loaded whether its chunk is, and only then its energy is known
     */
    public record Spot(String dimension, BlockPos pos, String name, int units, int bays, boolean joins, boolean loaded, int energy, int capacity) {
        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeUtf(dimension);
            buf.writeBlockPos(pos);
            buf.writeUtf(name, 32);
            buf.writeVarInt(units);
            buf.writeVarInt(bays);
            buf.writeBoolean(joins);
            buf.writeBoolean(loaded);
            buf.writeVarInt(energy);
            buf.writeVarInt(capacity);
        }

        private static Spot read(RegistryFriendlyByteBuf buf) {
            return new Spot(buf.readUtf(), buf.readBlockPos(), buf.readUtf(32), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt());
        }
    }

    /** Opens the screen of that port of the player's, in the dimension they are in, as a click on the block does. */
    public record Open(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Open> TYPE = PortPayloads.type("port_open");
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> STREAM_CODEC = StreamCodec.of((buf, value) -> buf.writeBlockPos(value.pos), buf -> new Open(buf.readBlockPos()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Opens the screen of a port the player carries, as a click on the item does. */
    public record OpenCarried(int kind, int index) implements CustomPacketPayload {
        public static final Type<OpenCarried> TYPE = PortPayloads.type("port_open_carried");
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenCarried> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeVarInt(value.kind);
            buf.writeVarInt(value.index);
        }, buf -> new OpenCarried(buf.readVarInt(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Asks for the ports. It loads no chunk. */
    public record MapAsk() implements CustomPacketPayload {
        public static final Type<MapAsk> TYPE = PortPayloads.type("port_map_ask");
        public static final StreamCodec<RegistryFriendlyByteBuf, MapAsk> STREAM_CODEC = StreamCodec.unit(new MapAsk());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PortMap(List<Spot> ports) implements CustomPacketPayload {
        public static final Type<PortMap> TYPE = PortPayloads.type("port_map");
        public static final StreamCodec<RegistryFriendlyByteBuf, PortMap> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeVarInt(value.ports.size());
            value.ports.forEach(port -> port.write(buf));
        }, buf -> {
            int count = buf.readVarInt();
            if (count < 0 || count > MOST) {
                throw new IllegalArgumentException("ports");
            }
            List<Spot> ports = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                ports.add(Spot.read(buf));
            }
            return new PortMap(List.copyOf(ports));
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The switch "Works with other ports" of a port. */
    public record Join(String dimension, BlockPos pos, boolean joins) implements CustomPacketPayload {
        public static final Type<Join> TYPE = PortPayloads.type("port_join");
        public static final StreamCodec<RegistryFriendlyByteBuf, Join> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeUtf(value.dimension);
            buf.writeBlockPos(value.pos);
            buf.writeBoolean(value.joins);
        }, buf -> new Join(buf.readUtf(), buf.readBlockPos(), buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
