package com.wrights.item;

import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.drone.Swarm;

/**
 * Tier of a Wrightport block: Mk I, II or III. Mk I is known from the start; Mk II and III are
 * researched and fitted with a Wrightport Upgrade Kit. The tier sets how many wrights the port
 * holds, how much Forge Energy it stores, and how many generator modules it takes. A port placed
 * before tiers existed keeps everything it had and reads as Mk III; a new port item is Mk I.
 */
public final class BlockPortTier {
    public static final int MK1 = 1;
    public static final int MK2 = 2;
    public static final int MK3 = 3;
    private static final int[] BAYS = {6, 8, 10};
    private static final int[] ENERGY_PERCENT = {25, 50, 100};
    private static final int[] MODULES = {1, 2, 3};

    private BlockPortTier() {
    }

    public static int clamp(int tier) {
        return Math.max(MK1, Math.min(MK3, tier));
    }

    /** The tier written on a Wrightport item; Mk I when there is none. */
    public static int of(ItemStack stack) {
        Integer tier = stack == null || stack.isEmpty() ? null : stack.get(ModDataComponents.PORT_TIER.get());
        return tier == null ? MK1 : clamp(tier);
    }

    public static void set(ItemStack stack, int tier) {
        if (clamp(tier) == MK1) {
            stack.remove(ModDataComponents.PORT_TIER.get());
        } else {
            stack.set(ModDataComponents.PORT_TIER.get(), clamp(tier));
        }
    }

    /** Wrights a port of this tier holds, within the server-wide limit. */
    public static int bays(int tier) {
        return Math.min(Swarm.capacity(), BAYS[clamp(tier) - 1]);
    }

    /** Forge Energy a port of this tier stores: a share of the configured placed-port buffer. */
    public static int energy(int tier) {
        long full = WrightsConfig.portEnergyCapacity();
        return (int) Math.max(1_000L, full * ENERGY_PERCENT[clamp(tier) - 1] / 100L);
    }

    public static int energyPercent(int tier) {
        return ENERGY_PERCENT[clamp(tier) - 1];
    }

    /** Generator module slots on a port of this tier. */
    public static int modules(int tier) {
        return Math.min(PortItems.MODULE_SLOTS, MODULES[clamp(tier) - 1]);
    }
}
