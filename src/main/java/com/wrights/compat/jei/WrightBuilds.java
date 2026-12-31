package com.wrights.compat.jei;

import java.util.ArrayList;
import java.util.List;

import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.recipe.AssemblerRecipe.Maker;

import net.minecraft.world.item.ItemStack;

/**
 * The wrights each assembler builds, written as recipes for its JEI page. The game has no recipe for them: {@link AssemblyPlan}
 * has the rules, and these follow it. Kept apart from the plugin, so a test can read them without JEI.
 */
public final class WrightBuilds {
    private WrightBuilds() {
    }

    /** One for each tier that assembler builds, Scout first. Above Scout the first ingredient is a finished wright of the tier below. */
    public static List<AssemblerRecipe> of(Maker maker) {
        int top = maker == Maker.BASIC ? AssemblyPlan.BASIC_TOP : WrightTier.APEX;
        List<AssemblerRecipe> all = new ArrayList<>();
        for (int tier = WrightTier.SCOUT; tier <= top; tier++) {
            Loadout before = tier == WrightTier.SCOUT ? null : AssemblyPlan.result(tier - 1);
            int[] needs = AssemblyPlan.needs(before, tier);
            List<ItemStack> takes = new ArrayList<>();
            if (before != null) {
                takes.add(WrightItem.tierStack(before.chassis()));
            }
            for (PartSlot slot : PartSlot.UPGRADE_ORDER) {
                takes.add(new ItemStack(slot.item(tier), needs[slot.ordinal()]));
            }
            all.add(new AssemblerRecipe(tier, maker, takes, WrightItem.tierStack(tier)));
        }
        return all;
    }

    static boolean is(AssemblerRecipe recipe) {
        return recipe.makes().getItem() instanceof WrightItem;
    }

    /** Whether it is made from a wright whose old parts come off. */
    static boolean upgrades(AssemblerRecipe recipe) {
        return is(recipe) && recipe.tier() > WrightTier.SCOUT;
    }

    /** What the Advanced Assembler uses for it. A component costs less than a wright of its tier. */
    public static int energy(AssemblerRecipe recipe) {
        return is(recipe) ? com.wrights.WrightsConfig.assemblerEnergy(recipe.tier()) : AdvancedAssemblerBlockEntity.energy(recipe);
    }
}
