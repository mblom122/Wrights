package com.wrights.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.logistics.BoundChest;

/** How the chest of a port is, sent while its screen is open. @param menu the id of that screen's menu */
public record PortChestSync(int menu, BoundChest chest) implements CustomPacketPayload {
    public static final Type<PortChestSync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "port_chest_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PortChestSync> STREAM_CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarInt(value.menu);
                buf.writeEnum(value.chest.state());
                buf.writeBlockPos(value.chest.pos());
                buf.writeBoolean(value.chest.here());
                ComponentSerialization.STREAM_CODEC.encode(buf, value.chest.name());
            },
            buf -> new PortChestSync(buf.readVarInt(), new BoundChest(buf.readEnum(BoundChest.State.class), buf.readBlockPos(), buf.readBoolean(), ComponentSerialization.STREAM_CODEC.decode(buf))));

    /** Sends it when it is not what was sent last, and returns what the player knows now. */
    public static BoundChest tell(net.minecraft.server.level.ServerPlayer player, int menu, BoundChest known, BoundChest now) {
        if (!now.equals(known)) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new PortChestSync(menu, now));
        }
        return now;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
