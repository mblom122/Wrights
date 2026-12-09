package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import com.wrights.WrightsConfig;
import com.wrights.energy.PortEnergy;

/** A module that slots into the controller and adds one ability to it. */
public class ControllerModuleItem extends Item {
    /** What a module does. A controller holds one of each kind at most. */
    public enum Kind {
        /** Scan pulse that marks ores, and the Find ores mining style. */
        SCANNER
    }

    private final Kind kind;

    public ControllerModuleItem(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (kind == Kind.SCANNER) {
            tooltip.add(Component.translatable("item.wrights.scanning_module.use").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable(
                    "item.wrights.scanning_module.cost",
                    PortEnergy.fe(WrightsConfig.scanEnergy()),
                    WrightsConfig.scanRadius()).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("item.wrights.module.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
