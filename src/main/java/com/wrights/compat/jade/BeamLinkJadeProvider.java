package com.wrights.compat.jade;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.power.BeamLinkBlockEntity;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.StreamServerDataProvider;

/** Tells players looking at a Beam Link what only the server knows. Apart from the {@link BeamLinkJadeTooltip}, as newer versions of Jade demand. */
public enum BeamLinkJadeProvider implements StreamServerDataProvider<BlockAccessor, BeamLinkJadeProvider.Status> {
    INSTANCE;

    static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "beam_link");
    private static final StreamCodec<RegistryFriendlyByteBuf, Status> CODEC = StreamCodec.of(
            (buf, status) -> {
                buf.writeVarInt(status.rate());
                buf.writeVarInt(status.links());
                buf.writeVarInt(status.tier());
                buf.writeVarInt(status.network());
                buf.writeVarInt(status.on());
                buf.writeVarInt(status.from());
            },
            buf -> new Status(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

    /** What only the server knows: what goes through it, how many beams it owns, its level, how many links its network has, what a Receive link sends on, and how many links beam to it. */
    public record Status(int rate, int links, int tier, int network, int on, int from) {
    }

    @Override
    public @Nullable Status streamData(BlockAccessor accessor) {
        return accessor.getBlockEntity() instanceof BeamLinkBlockEntity link ? new Status(link.rate(), link.targets().size(), link.tier(), com.wrights.power.BeamNets.size(link), link.rateOn(),
                com.wrights.power.BeamNets.aims(link)) : null;
    }

    @Override
    public StreamCodec<RegistryFriendlyByteBuf, Status> streamCodec() {
        return CODEC;
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
