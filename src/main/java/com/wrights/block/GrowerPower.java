package com.wrights.block;

import net.minecraft.world.level.block.entity.BlockEntity;

import com.wrights.WrightsConfig;

/** The Forge Energy a Crystal Grower holds. Only growing takes it out. */
public final class GrowerPower extends MachinePower {
    GrowerPower(BlockEntity block) {
        super(block);
    }

    /** Uses one tick's worth, or only looks whether it could. Less than a whole tick's worth is left alone. */
    boolean pay(boolean simulate) {
        return pay(GrowerPrice.perTick(), simulate);
    }

    @Override
    int most() {
        return GrowerPrice.perTick();
    }

    @Override
    int input() {
        return WrightsConfig.crystalGrowerMaxInput();
    }

    @Override
    public int getMaxEnergyStored() {
        return WrightsConfig.crystalGrowerCapacity();
    }
}
