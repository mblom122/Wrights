package com.wrights.drone;

import java.util.Arrays;
import java.util.List;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.wrights.item.WrightModuleItem;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The three places for a module on a wright, the same on every tier. Each takes one item of its own kind. */
public enum ModuleSlot {
    MINING("mining"),
    /** For a pickaxe. */
    TOOL("tool"),
    WORK("work");

    private final String id;

    ModuleSlot(String id) {
        this.id = id;
    }

    /** What it is saved as. */
    public String id() {
        return id;
    }

    public String nameKey() {
        return "screen.wrights.module_slot." + id;
    }

    public boolean accepts(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return this == TOOL ? stack.is(ItemTags.PICKAXES) : stack.getItem() instanceof WrightModuleItem module && module.kind().slot() == this;
    }

    /** Whether anything that goes in it works for this player now. On both sides. */
    public boolean open(Player player) {
        return this == TOOL ? Research.has(player, ResearchNode.TOOL_SLOT) : Arrays.stream(WrightModuleItem.Kind.values()).anyMatch(kind -> kind.slot() == this && kind.works(player));
    }

    /** The slots a screen shows for a wright, in order: those that are open, and any other with something in it, so that it can be taken out. */
    public static List<ModuleSlot> shown(Player player, WrightModules modules) {
        return Arrays.stream(values()).filter(slot -> slot.open(player) || modules.has(slot)).toList();
    }
}
