package com.wrights.network;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.wrights.WrightsMod;

/**
 * A right-click on a chest that the controller's tool has used itself. The game tells the server about every click on
 * a block, also one the client has cancelled, and only the client knows the tool. So it says so first, and the chest stays shut.
 */
public final class ControllerClicks {
    /** Each player's next click, when the tool has it. */
    private static final Map<Player, BlockPos> TAKEN = new WeakHashMap<>();

    private ControllerClicks() {
    }

    /** Sent right before the click itself, for one click on this block. */
    public record Taken(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Taken> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "controller_click"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Taken> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeBlockPos(value.pos), buf -> new Taken(buf.readBlockPos()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Taken.TYPE, Taken.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                take(player, payload.pos());
            }
        }));
    }

    public static void take(ServerPlayer player, BlockPos pos) {
        TAKEN.put(player, pos.immutable());
    }

    /** Whether the tool has this click. Asked once for each click. */
    public static boolean taken(ServerPlayer player, BlockPos pos) {
        return pos.equals(TAKEN.remove(player));
    }
}
