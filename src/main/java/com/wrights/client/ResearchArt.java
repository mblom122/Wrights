package com.wrights.client;

import java.util.EnumMap;
import java.util.Map;

import net.minecraft.world.item.ItemStack;

import com.wrights.block.ModBlocks;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/** The pictures of the projects and of their categories. */
final class ResearchArt {
    private final Map<ResearchNode, ResearchPicture> pictures = new EnumMap<>(ResearchNode.class);
    private final Map<ResearchNode, ItemStack> items = new EnumMap<>(ResearchNode.class);
    private final Map<Branch, ItemStack> branches = new EnumMap<>(Branch.class);

    ResearchArt() {
        for (ResearchNode node : ResearchNode.values()) {
            ResearchPicture picture = ResearchPicture.of(node);
            pictures.put(node, picture);
            items.put(node, picture.stack());
        }
        branches.put(Branch.CONTROLLER, new ItemStack(ModItems.CONTROLLER.get()));
        branches.put(Branch.WRIGHTS, WrightItem.tierStack(WrightTier.APEX));
        branches.put(Branch.PORTS, new ItemStack(ModBlocks.WRIGHTPORT_ITEM.get()));
        branches.put(Branch.POWER, new ItemStack(ModItems.SOLAR_MODULE.get()));
        branches.put(Branch.STORAGE, new ItemStack(net.minecraft.world.item.Items.CHEST));
    }

    /** What a project unlocks, with its middle at x, y. */
    void picture(HoloDraw draw, ResearchNode node, float x, float y, float size, boolean bright, boolean grey) {
        String tool = pictures.get(node).tool();
        if (tool != null) {
            float w = size * 1.2F;
            float h = w * 92F / 112F;
            draw.icon(tool + (grey ? "_g" : "_c"), x - w / 2, y - h / 2, w, h, bright ? HoloStyle.SELECTED_BRIGHT : 1F);
        } else {
            draw.item(items.get(node), x, y, size);
        }
    }

    /** The picture of a category, with its middle at x, y. */
    void branch(HoloDraw draw, Branch branch, float x, float y, float size) {
        if (branches.containsKey(branch)) {
            draw.item(branches.get(branch), x, y, size);
        } else {
            float w = size * 17 / 16;
            draw.icon("pit_c", x - w / 2, y - w * 14 / 34, w, w * 14 / 17, 1F);
        }
    }
}
