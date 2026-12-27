package com.wrights.network;

import java.util.Optional;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.WrightsMod;
import com.wrights.crew.JobType;
import com.wrights.crew.WorkHint;

/** The job near a port that waits because of what its wrights are set to, sent while its screen is open. @param menu the id of that screen's menu */
public record PortHintSync(int menu, Optional<WorkHint> hint) implements CustomPacketPayload {
    public static final Type<PortHintSync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "port_hint"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PortHintSync> STREAM_CODEC = StreamCodec.of((buf, value) -> {
        buf.writeVarInt(value.menu);
        buf.writeBoolean(value.hint.isPresent());
        value.hint.ifPresent(hint -> {
            buf.writeEnum(hint.kind());
            buf.writeUUID(hint.wright());
            buf.writeBoolean(hint.who());
        });
    }, buf -> new PortHintSync(buf.readVarInt(), buf.readBoolean() ? Optional.of(new WorkHint(buf.readEnum(JobType.class), buf.readUUID(), buf.readBoolean())) : Optional.empty()));

    /** Sends it when it is not what was sent last, and returns what the player knows now. */
    public static Optional<WorkHint> tell(ServerPlayer player, int menu, Optional<WorkHint> known, Optional<WorkHint> now) {
        if (!now.equals(known)) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new PortHintSync(menu, now));
        }
        return now;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
