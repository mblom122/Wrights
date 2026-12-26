package com.wrights.compat.jade;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamMode;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.StreamServerDataProvider;
import snownee.jade.api.config.IPluginConfig;

/** Whether a Beam Link sends or receives, what it is joined to, how large its network is, how much goes through it and how far it reaches. */
public enum BeamLinkJadeProvider implements IBlockComponentProvider, StreamServerDataProvider<BlockAccessor, BeamLinkJadeProvider.Status> {
    INSTANCE;

    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "beam_link");
    private static final StreamCodec<RegistryFriendlyByteBuf, Status> CODEC = StreamCodec.of(
            (buf, status) -> {
                buf.writeVarInt(status.rate());
                buf.writeVarInt(status.links());
                buf.writeVarInt(status.tier());
                buf.writeVarInt(status.network());
            },
            buf -> new Status(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

    /** What only the server knows: what goes through it, how many beams it owns, its level and how many links its network has. */
    public record Status(int rate, int links, int tier, int network) {
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        BlockState state = accessor.getBlockState();
        if (!(state.getBlock() instanceof BeamLinkBlock)) {
            return;
        }
        BeamMode mode = state.getValue(BeamLinkBlock.MODE);
        tooltip.add(Component.translatable(mode.nameKey()));
        Status status = decodeFromData(accessor).orElse(null);
        if (status == null) {
            return;
        }
        if (mode == BeamMode.SEND) {
            tooltip.add(Component.translatable("jade.wrights.beam_link_links", status.links()));
        }
        if (status.network() > 1) {
            tooltip.add(Component.translatable("jade.wrights.beam_link_network", status.network()));
        }
        tooltip.add(status.rate() > 0
                ? Component.translatable(mode == BeamMode.SEND ? "jade.wrights.beam_link_sending" : "jade.wrights.beam_link_receiving", number(status.rate()))
                : Component.translatable("jade.wrights.beam_link_idle"));
        if (mode == BeamMode.SEND) {
            tooltip.add(Component.translatable("jade.wrights.beam_link_reach", WrightsConfig.beamLinkRange(status.tier()), number(WrightsConfig.beamLinkPerTick(status.tier()))));
        }
    }

    private static String number(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    @Override
    public @Nullable Status streamData(BlockAccessor accessor) {
        return accessor.getBlockEntity() instanceof BeamLinkBlockEntity link ? new Status(link.rate(), link.targets().size(), link.tier(), com.wrights.power.BeamNets.size(link)) : null;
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
