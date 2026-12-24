package com.wrights.compat.jade;

import com.wrights.block.WrightportBlock;
import com.wrights.entity.DroneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

@WailaPlugin
public class WrightsJadePlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerEntityDataProvider(WrightJadeProvider.INSTANCE, DroneEntity.class);
        registration.registerBlockDataProvider(BeamLinkJadeProvider.INSTANCE, com.wrights.power.BeamLinkBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(WrightJadeProvider.INSTANCE, DroneEntity.class);
        registration.registerBlockComponent(WrightportJadeProvider.INSTANCE, WrightportBlock.class);
        registration.registerBlockComponent(CoalGeneratorJadeProvider.INSTANCE, com.wrights.power.CoalGeneratorBlock.class);
        registration.registerBlockComponent(CrystalGeneratorJadeProvider.INSTANCE, com.wrights.power.CrystalGeneratorBlock.class);
        registration.registerBlockComponent(SolarPanelJadeProvider.INSTANCE, com.wrights.power.SolarPanelBlock.class);
        registration.registerBlockComponent(BeamLinkJadeProvider.INSTANCE, com.wrights.power.BeamLinkBlock.class);
        // The upper half has no block entity: look at it and Jade shows the lower half, energy included.
        registration.addRayTraceCallback((hit, accessor, original) -> {
            if (!(accessor instanceof BlockAccessor block) || !WrightportBlock.isUpper(block.getBlockState())) {
                return accessor;
            }
            Level level = block.getLevel();
            BlockPos base = block.getPosition().below();
            BlockState baseState = level.getBlockState(base);
            if (!(baseState.getBlock() instanceof WrightportBlock)) {
                return accessor;
            }
            return registration.blockAccessor().from(block).blockState(baseState).blockEntity(level.getBlockEntity(base))
                    .hit(block.getHitResult().withPosition(base)).build();
        });
    }
}
