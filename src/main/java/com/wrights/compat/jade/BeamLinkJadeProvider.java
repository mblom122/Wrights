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

/** Whether a Beam Link sends or receives, how many links beam to it and it beams to, how large its network is, how much goes through it and how far it reaches. */
public enum BeamLinkJadeProvider implements IBlockComponentProvider, StreamServerDataProvider<BlockAccessor, BeamLinkJadeProvider.Status> {
    INSTANCE;

    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "beam_link");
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
        boolean sends = mode == BeamMode.SEND || status.links() > 0;
        if (status.from() > 0) {
            tooltip.add(Component.translatable("jade.wrights.beam_link_from", status.from()));
        }
        if (status.links() > 0) {
            tooltip.add(Component.translatable("jade.wrights.beam_link_to", status.links()));
        }
        if (status.network() > 1) {
            tooltip.add(Component.translatable("jade.wrights.beam_link_network", status.network()));
        }
        // A Send link in the middle of a row fills its own block too, and then it says the same as a Receive link.
        int own = status.rate() - status.on();
        boolean receives = mode == BeamMode.RECEIVE || own > 0;
        tooltip.add(status.rate() > 0
                ? Component.translatable(receives ? "jade.wrights.beam_link_receiving" : "jade.wrights.beam_link_sending", number(status.rate()))
                : Component.translatable("jade.wrights.beam_link_idle"));
        if (receives && status.on() > 0) {
            tooltip.add(Component.translatable("jade.wrights.beam_link_own", number(Math.max(0, own))));
            tooltip.add(Component.translatable("jade.wrights.beam_link_sending_on", number(status.on())));
        }
        if (sends) {
            tooltip.add(Component.translatable("jade.wrights.beam_link_reach", WrightsConfig.beamLinkRange(status.tier()), number(WrightsConfig.beamLinkPerTick(status.tier()))));
        }
    }

    private static String number(int value) {
        return String.format(Locale.ROOT, "%,d", value);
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
