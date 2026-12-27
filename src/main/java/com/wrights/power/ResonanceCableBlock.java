package com.wrights.power;

import net.minecraft.world.level.material.MapColor;

import com.wrights.WrightsConfig;

/**
 * The cable Resonance Overdrive I opens: an Energy Cable in a black and gold casing, with a crystal in every
 * knuckle and light on all four sides. It joins Energy Cables and works with them in one
 * run; a run of only Resonance Cables carries 1,000,000 FE per tick (default settings).
 */
public class ResonanceCableBlock extends EnergyCableBlock {
    public ResonanceCableBlock(Properties properties) {
        super(properties, MapColor.COLOR_PURPLE);
    }

    @Override
    public int transfer() {
        return WrightsConfig.resonanceCableTransfer();
    }
}
