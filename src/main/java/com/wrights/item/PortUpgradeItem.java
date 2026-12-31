package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.wrights.energy.PortEnergy;
import com.wrights.platform.OurItem;

/**
 * An Energy Upgrade or a Wright Bay Upgrade. It goes in the upgrade slot of its kind on a
 * Wrightport or a Personal Wrightport, and stacks there up to what the owner has researched.
 */
public class PortUpgradeItem extends OurItem {
    private final PortUpgrades.Kind kind;

    public PortUpgradeItem(Properties properties, PortUpgrades.Kind kind) {
        super(properties);
        this.kind = kind;
    }

    public PortUpgrades.Kind kind() {
        return kind;
    }

    /** The item of a kind. */
    public static Item item(PortUpgrades.Kind kind) {
        return kind == PortUpgrades.Kind.ENERGY ? ModItems.ENERGY_UPGRADE.get() : ModItems.BAY_UPGRADE.get();
    }

    @Override
    public void describe(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (kind == PortUpgrades.Kind.ENERGY) {
            int step = PortUpgrades.energy(1) - PortUpgrades.energy(0);
            tooltip.add(Component.translatable("item.wrights.energy_upgrade.gives", PortEnergy.fe(step)).withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("item.wrights.bay_upgrade.gives").withStyle(ChatFormatting.GRAY));
        }
        int limit = PortUpgrades.clientLimit(kind);
        if (limit == 0) {
            tooltip.add(Component.translatable("item.wrights.port_upgrade.locked",
                    Component.translatable(kind.node(1).nameKey())).withStyle(ChatFormatting.RED));
        } else {
            tooltip.add(Component.translatable("item.wrights.port_upgrade.limit", limit, PortUpgrades.MAX).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("item.wrights.port_upgrade.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
