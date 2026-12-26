package com.wrights.network;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.WrightsMod;
import com.wrights.logistics.PortStorage;
import com.wrights.logistics.PortStorage.Choice;
import com.wrights.logistics.PortStorage.Look;
import com.wrights.logistics.PortStorage.Place;

/** Which storage a placed port uses: what its screen shows, and what the player picks there. */
public final class PortStorePayloads {
    private PortStorePayloads() {
    }

    /** Sent while the screen of the port is open. @param menu the id of that screen's menu */
    public record Sync(int menu, Look look) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "port_store_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeVarInt(value.menu);
            buf.writeEnum(value.look.choice());
            value.look.places().forEach(buf::writeEnum);
            buf.writeEnum(value.look.now());
        }, buf -> {
            int menu = buf.readVarInt();
            Choice choice = buf.readEnum(Choice.class);
            PortStorage.Problem[] problems = new PortStorage.Problem[Place.values().length];
            for (int i = 0; i < problems.length; i++) {
                problems[i] = buf.readEnum(PortStorage.Problem.class);
            }
            return new Sync(menu, new Look(choice, java.util.List.of(problems), buf.readEnum(PortStorage.Problem.class)));
        });

        /** Sends it when it is not what was sent last, and returns what the player knows now. */
        public static Look tell(ServerPlayer player, int menu, @Nullable Look known, Look now) {
            if (!now.equals(known)) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new Sync(menu, now));
            }
            return now;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One tick at a time, so that two quick clicks both count. */
    public record Pick(BlockPos port, Place place, boolean on) implements CustomPacketPayload {
        public static final Type<Pick> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "port_store_pick"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pick> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeBlockPos(value.port);
            buf.writeEnum(value.place);
            buf.writeBoolean(value.on);
        }, buf -> new Pick(buf.readBlockPos(), buf.readEnum(Place.class), buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
