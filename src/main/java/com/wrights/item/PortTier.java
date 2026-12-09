package com.wrights.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;

/**
 * Tier of a personal wrightport: Mk I, II or III. The tier sets how many wrights it holds, how
 * much Forge Energy it stores, and how many generator modules it takes.
 */
public final class PortTier {
    public static final int MK1 = 1;
    public static final int MK2 = 2;
    public static final int MK3 = WrightsConfig.PORT_TIERS;

    private PortTier() {
    }

    /**
     * The tier of this stack. A port with no tier written on it was made before tiers existed
     * and keeps everything it had, so it reads as Mk III.
     */
    public static int of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return MK3;
        }
        Integer tier = stack.get(ModDataComponents.PORT_TIER.get());
        return tier == null ? MK3 : Math.max(MK1, Math.min(MK3, tier));
    }

    public static void set(ItemStack stack, int tier) {
        stack.set(ModDataComponents.PORT_TIER.get(), Math.max(MK1, Math.min(MK3, tier)));
    }

    /** A personal wrightport stack of that tier, empty and uncharged. */
    public static ItemStack stack(int tier) {
        ItemStack stack = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        set(stack, tier);
        return stack;
    }

    public static int bays(ItemStack stack) {
        return WrightsConfig.personalBays(of(stack));
    }

    public static int energy(ItemStack stack) {
        return WrightsConfig.personalEnergy(of(stack));
    }

    public static int moduleSlots(ItemStack stack) {
        return Math.min(PortItems.MODULE_SLOTS, WrightsConfig.personalModules(of(stack)));
    }

    /** "Mk I", "Mk II" or "Mk III". */
    public static Component label(int tier) {
        return Component.translatable("tier.wrights.port_mk" + Math.max(MK1, Math.min(MK3, tier)));
    }
}
