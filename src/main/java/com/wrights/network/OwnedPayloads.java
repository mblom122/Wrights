package com.wrights.network;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.wrights.WrightsMod;
import com.wrights.logistics.OwnedCounts;
import com.wrights.logistics.StorageBoard;

/** How many of each item the player has stored, asked when a list to pick an item from opens. */
public final class OwnedPayloads {
    /** The kinds that are sent at most: about as many as one message has room for. */
    public static final int MAX_KINDS = 16_000;

    private OwnedPayloads() {
    }

    public record Ask() implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(id("owned_ask"));
        public static final StreamCodec<FriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.unit(new Ask());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** @param totals what lies in the player's chests and digital storage, the most first. Not what they carry: the client sees that itself */
    public record Stored(List<StorageBoard.Total> totals) implements CustomPacketPayload {
        public static final Type<Stored> TYPE = new Type<>(id("owned_stored"));
        public static final StreamCodec<FriendlyByteBuf, Stored> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.totals.size());
                    for (StorageBoard.Total total : value.totals) {
                        buf.writeResourceLocation(total.item());
                        buf.writeVarLong(total.count());
                    }
                },
                buf -> {
                    int count = Math.min(MAX_KINDS, buf.readVarInt());
                    List<StorageBoard.Total> totals = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        totals.add(new StorageBoard.Total(buf.readResourceLocation(), buf.readVarLong()));
                    }
                    return new Stored(totals);
                });

        public Stored {
            totals = List.copyOf(totals.subList(0, Math.min(MAX_KINDS, totals.size())));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Ask.TYPE, Ask.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> OwnedCounts.ask((ServerPlayer) context.player())));
        registrar.playToClient(Stored.TYPE, Stored.STREAM_CODEC, (payload, context) -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                context.enqueueWork(() -> com.wrights.client.PickOrder.hear(payload));
            }
        });
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, path);
    }
}
