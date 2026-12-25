package com.wrights.compat.jade;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.power.CrystalGeneratorBlock;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/** What a Crystal Generator does and whether it runs with Resonance Overdrive, from what its block shows. */
public enum CrystalGeneratorJadeProvider implements IBlockComponentProvider {
    INSTANCE;

    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "crystal_generator");

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        BlockState state = accessor.getBlockState();
        if (!(state.getBlock() instanceof CrystalGeneratorBlock)) {
            return;
        }
        // What a client knows of a generator it has no window open on: what stands on its pedestal, and its core. Its level it is not told.
        var generator = CrystalGeneratorBlock.at(accessor.getLevel(), accessor.getPosition(), state);
        var fuel = generator == null ? null : generator.shown();
        tooltip.add(state.getValue(CrystalGeneratorBlock.LIT) && fuel != null
                ? Component.translatable("jade.wrights.crystal_generator_burning", Component.translatable(fuel.nameKey()))
                : Component.translatable("jade.wrights.crystal_generator_idle"));
        if (state.getValue(CrystalGeneratorBlock.OVERDRIVE)) {
            tooltip.add(Component.translatable("jade.wrights.crystal_generator_overdrive"));
        }
        if (generator != null && generator.core()) {
            tooltip.add(Component.translatable("item.wrights.overdrive_core"));
        }
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
