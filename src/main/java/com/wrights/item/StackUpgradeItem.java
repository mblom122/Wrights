package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.wrights.logistics.StackUpgrades;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * A Stack Upgrade of a tier, I to IV. It goes into the upgrade slot of a Dump, Storage, Supply or Request Chest,
 * and every slot of that chest then holds 2, 4, 8 or 16 stacks.
 */
public class StackUpgradeItem extends Item {
    private final int tier;

    public StackUpgradeItem(Properties properties, int tier) {
        super(properties);
        this.tier = tier;
    }

    public int tier() {
        return tier;
    }

    /** How many stacks each slot of a chest holds with this upgrade in it. */
    public int stacks() {
        return StackUpgrades.stacks(tier);
    }

    public ResearchNode node() {
        return StackUpgrades.node(tier);
    }

    /** The stacks a slot holds with this stack in the upgrade slot: one for an empty slot or any other item. */
    public static int stacks(ItemStack upgrade) {
        return upgrade.getItem() instanceof StackUpgradeItem item ? item.stacks() : 1;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wrights.stack_upgrade.gives", stacks()).withStyle(ChatFormatting.GRAY));
        if (!Research.knownToClient(node())) {
            tooltip.add(Component.translatable("item.wrights.stack_upgrade.locked", Component.translatable(node().nameKey())).withStyle(ChatFormatting.RED));
        }
        tooltip.add(Component.translatable("item.wrights.stack_upgrade.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
