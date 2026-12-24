package com.wrights.compat.jade;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.power.CoalGeneratorBlock;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/** What a Coal Generator does and its owner's Hotter Burn research, from what its block shows. Jade adds the stored power itself. */
public enum CoalGeneratorJadeProvider implements IBlockComponentProvider {
    INSTANCE;

    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "coal_generator");

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        BlockState state = accessor.getBlockState();
        if (!(state.getBlock() instanceof CoalGeneratorBlock)) {
            return;
        }
        int level = state.getValue(CoalGeneratorBlock.LEVEL);
        tooltip.add(state.getValue(CoalGeneratorBlock.LIT)
                ? Component.translatable("jade.wrights.coal_generator_burning", String.format(Locale.ROOT, "%,d", WrightsConfig.coalGeneratorPerTick(level)))
                : Component.translatable("jade.wrights.coal_generator_idle"));
        if (level > 0) {
            tooltip.add(Component.translatable("research.wrights.hotter_burn_" + level));
        }
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
