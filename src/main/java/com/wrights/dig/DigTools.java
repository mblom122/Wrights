package com.wrights.dig;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

import com.wrights.drone.WrightTier;

/** The pickaxe a wright digs with, as the drops of a block see it. Nobody can hold it. */
public final class DigTools {
    private DigTools() {
    }

    /** @param level how strong the Fortune is; unused in the other modes */
    public static ItemStack of(HolderLookup.Provider registries, int fabricator, DigMode mode, int level) {
        ItemStack tool = new ItemStack(pickaxe(fabricator));
        if (mode == DigMode.FORTUNE) {
            enchant(registries, tool, Enchantments.FORTUNE, level);
        } else if (mode == DigMode.SILK) {
            enchant(registries, tool, Enchantments.SILK_TOUCH, 1);
        }
        return tool;
    }

    private static Item pickaxe(int fabricator) {
        return switch (Math.clamp(fabricator, WrightTier.SCOUT, WrightTier.APEX)) {
            case WrightTier.SCOUT -> Items.STONE_PICKAXE;
            case WrightTier.RANGER -> Items.IRON_PICKAXE;
            case WrightTier.VECTOR -> Items.DIAMOND_PICKAXE;
            default -> Items.NETHERITE_PICKAXE;
        };
    }

    private static void enchant(HolderLookup.Provider registries, ItemStack tool, ResourceKey<Enchantment> with, int level) {
        if (level > 0) {
            registries.lookupOrThrow(Registries.ENCHANTMENT).get(with).ifPresent(found -> tool.enchant(found, level));
        }
    }
}
