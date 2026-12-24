package com.wrights.dig;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import com.wrights.drone.WrightModules;
import com.wrights.item.WrightModuleItem;

/** What a wright can dig with, from the module and the pickaxe it carries. */
public final class DigGear {
    private DigGear() {
    }

    /**
     * How good it is at that way of digging: the Fortune level, 1 for Silk Touch, 0 when it cannot. A pickaxe with
     * Fortune or Silk Touch counts instead of the module, with the level it has.
     */
    public static int level(WrightModules modules, DigMode mode) {
        int fortune = enchanted(modules.tool(), Enchantments.FORTUNE);
        int silk = Math.min(1, enchanted(modules.tool(), Enchantments.SILK_TOUCH));
        if (fortune > 0 || silk > 0) {
            return mode == DigMode.FORTUNE ? fortune : mode == DigMode.SILK ? silk : 0;
        }
        return modules.mining().getItem() instanceof WrightModuleItem module && module.kind().digs() == mode ? module.kind().level() : 0;
    }

    private static int enchanted(ItemStack tool, ResourceKey<Enchantment> wanted) {
        ItemEnchantments on = tool.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Holder<Enchantment> each : on.keySet()) {
            if (each.is(wanted)) {
                return on.getLevel(each);
            }
        }
        return 0;
    }
}
