package com.wrights.client;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.dig.DigSpeed;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;
import com.wrights.platform.client.Draw;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** How fast each kind of wright digs, and which one the player has. */
final class DigLevelsPage implements MenuPage {
    private static final int W = 83;

    @Override
    public String place() {
        return "levels";
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.dig_levels");
    }

    /** The best build head among the player's wrights nearby, 0 without any. */
    private static int best() {
        var game = net.minecraft.client.Minecraft.getInstance();
        return game == null || game.player == null ? 0
                : WrightHomes.nearby(game.player).units().stream().mapToInt(unit -> WrightTier.clamp(unit.fabricator())).max().orElse(0);
    }

    /** The pickaxe a player would need to dig the same blocks. */
    private static Item pickaxe(int tier) {
        return switch (tier) {
            case WrightTier.SCOUT -> Items.STONE_PICKAXE;
            case WrightTier.RANGER -> Items.IRON_PICKAXE;
            case WrightTier.VECTOR -> Items.DIAMOND_PICKAXE;
            default -> Items.NETHERITE_PICKAXE;
        };
    }

    private static boolean found(int tier) {
        var game = net.minecraft.client.Minecraft.getInstance();
        return ResearchNode.Group.FABRICATOR.nodes().stream().filter(node -> node.tier() == tier).allMatch(node -> Research.has(game == null ? null : game.player, node));
    }

    private static Component obsidian(int level) {
        if (!DigSpeed.canHarvest(net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState(), level)) {
            return Component.translatable("menu.wrights.dig_obsidian_no");
        }
        int ticks = DigSpeed.ticks(50F, level);
        return ticks == 0 ? Component.translatable("menu.wrights.dig_obsidian_instant") : Component.translatable("menu.wrights.dig_obsidian", DigSpeed.seconds(ticks));
    }

    @Override
    public void parts(MenuParts parts) {
        parts.wrapped(new Area(24, 38, 432, 20), Component.translatable("menu.wrights.dig_levels_about"), 0.9F, HoloStyle.LIGHT_CYAN);
        int best = best();
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            int level = tier;
            boolean here = level == best;
            boolean open = level <= best || found(level);
            int ticks = DigSpeed.ticks(1.5F, level);
            Component time = ticks == 0 ? Component.translatable("menu.wrights.dig_time_instant") : Component.translatable("menu.wrights.dig_stone", DigSpeed.seconds(ticks));
            parts.add("level/" + level, new Area(24 + (level - 1) * (W + 4), 62, W, 156), (draw, at, hover) -> {
                float middle = at.x() + at.w() / 2F;
                draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, here ? Ages.color(level) : HoloStyle.INNER_EDGE);
                draw.platform(middle, at.y() + 58, 28, here, !open);
                Draw.flush(draw.graphics);
                AgePage.wright(draw.graphics, level, middle, at.y() + 40, 44, LightTexture.FULL_BRIGHT);
                draw.item(pickaxe(level).getDefaultInstance(), middle, at.y() + 101, 18);
                MenuParts.overItems(draw, () -> {
                    draw.centered(Component.translatable(WrightTier.nameKey(level)), middle, at.y() + 79, at.w() - 8, 1F, open ? Ages.color(level) : HoloStyle.MUTED);
                    draw.centered(time, middle, at.y() + 111, at.w() - 8, 0.85F, HoloStyle.TEXT);
                    draw.centered(obsidian(level), middle, at.y() + 121, at.w() - 8, 0.85F, HoloStyle.TEXT);
                    draw.centered(Component.translatable("menu.wrights.dig_at_once", DigCards.atOnce(level)), middle, at.y() + 131, at.w() - 8, 0.85F, HoloStyle.LIGHT_CYAN);
                    if (open) {
                        draw.centered(Component.translatable(here ? "menu.wrights.dig_level_here" : "menu.wrights.dig_level_found"), middle, at.y() + 144, at.w() - 8, 0.85F, here ? HoloStyle.CYAN : MenuParts.GOOD);
                    } else {
                        draw.lock(middle - 3, at.y() + 144);
                    }
                });
            }).tip(open ? null : Component.translatable("menu.wrights.dig_locked"));
        }
    }
}
