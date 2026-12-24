package com.wrights.power;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.WrightsConfig;

/** What a Crystal Generator burns: raw amethyst and nothing else. */
public final class CrystalFuel {
    private CrystalFuel() {
    }

    /** How many Amethyst Shards one of that item is worth as fuel. 0 for everything that does not burn there. */
    public static int shards(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        if (stack.is(Items.AMETHYST_SHARD)) {
            return 1;
        }
        return stack.is(Items.AMETHYST_BLOCK) ? WrightsConfig.crystalGeneratorBlockShards() : 0;
    }

    public static boolean is(ItemStack stack) {
        return shards(stack) > 0;
    }

    /** Forge Energy one of that item gives when one shard gives {@code perShard}. */
    public static int energy(int shards, int perShard) {
        return (int) Math.clamp((long) Math.max(0, shards) * Math.max(0, perShard), 0L, Integer.MAX_VALUE);
    }

    /** Seconds one shard burns at full speed. */
    public static float seconds(int perShard, int perTick) {
        return perTick <= 0 ? 0.0F : perShard / (float) perTick / 20.0F;
    }
}
