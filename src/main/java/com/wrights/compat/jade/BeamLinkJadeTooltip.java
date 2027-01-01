package com.wrights.compat.jade;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsConfig;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamMode;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/** Whether a Beam Link sends or receives, how many links beam to it and it beams to, how large its network is, how much goes through it and how far it reaches. */
public enum BeamLinkJadeTooltip implements IBlockComponentProvider {
    INSTANCE;

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        BlockState state = accessor.getBlockState();
        if (!(state.getBlock() instanceof BeamLinkBlock)) {
            return;
        }
        BeamMode mode = state.getValue(BeamLinkBlock.MODE);
        tooltip.add(Component.translatable(mode.nameKey()));
        BeamLinkJadeProvider.Status status = BeamLinkJadeProvider.INSTANCE.decodeFromData(accessor).orElse(null);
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
    public ResourceLocation getUid() {
        return BeamLinkJadeProvider.UID;
    }
}
