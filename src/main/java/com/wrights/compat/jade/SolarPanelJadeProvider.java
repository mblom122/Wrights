package com.wrights.compat.jade;

import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.power.SolarPanelBlock;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/** What a Solar Panel makes now, or why it makes nothing. Jade adds the stored power itself. */
public enum SolarPanelJadeProvider implements IBlockComponentProvider {
    INSTANCE;

    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "solar_panel");

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        if (accessor.getBlock() instanceof SolarPanelBlock panel) {
            tooltip.add(SolarPanelBlock.status(accessor.getLevel(), accessor.getPosition(), panel.tier(), accessor.getBlockState().getValue(SolarPanelBlock.LIT)));
        }
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
