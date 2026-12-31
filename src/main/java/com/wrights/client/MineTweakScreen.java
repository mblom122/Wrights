package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.dig.DigMode;
import com.wrights.energy.PortEnergy;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Players;

/**
 * Shift+right-click in Mining: quick settings for the mode you are in. Pick a Dig or Ores mode, set its
 * size (Quarry box, Tunnel, Stairs steps and headroom), Stairs up or down, the Mine ores tunnel, the way to dig,
 * and the chest the drops go into.
 */
public class MineTweakScreen extends QuickEditScreen {
    public MineTweakScreen() {
        super("screen.wrights.mine_tweak_title", null);
    }

    @Override
    void addRows() {
        int style = MineTool.style();
        group();
        switch (style) {
            case MineTool.TUNNEL -> {
                stepper("menu.wrights.mine_width", 1, 9, WrightsClientConfig::digWidth, WrightsClientConfig::setDigWidth);
                stepper("menu.wrights.mine_height", 1, 9, WrightsClientConfig::digHeight, WrightsClientConfig::setDigHeight);
                stepper("menu.wrights.mine_ahead", 1, 12, WrightsClientConfig::digAhead, WrightsClientConfig::setDigAhead);
            }
            case MineTool.STAIRS_DOWN, MineTool.STAIRS_UP -> {
                choice("menu.wrights.place_stairs_dir", "menu.wrights.mine_stairs_dir_hint",
                        new Option("menu.wrights.place_stairs_down", style == MineTool.STAIRS_DOWN, () -> MineTool.choose(MineTool.STAIRS_DOWN)),
                        new Option("menu.wrights.place_stairs_up", style == MineTool.STAIRS_UP, () -> MineTool.choose(MineTool.STAIRS_UP)));
                stepper("menu.wrights.mine_steps", 1, 32, WrightsClientConfig::stairsSteps, WrightsClientConfig::setStairsSteps);
                stepper("menu.wrights.mine_width", 1, 9, WrightsClientConfig::stairsWidth, WrightsClientConfig::setStairsWidth);
                stepper("menu.wrights.mine_headroom", 3, 9, WrightsClientConfig::stairsHeight, WrightsClientConfig::setStairsHeight);
            }
            case MineTool.SCAN -> {
                int cost = com.wrights.blueprint.OreScan.cost(this.minecraft.player);
                info(cost > 0
                        ? Component.translatable("menu.wrights.mine_scan_pulse", PortEnergy.fe(cost), MineTool.scanReach())
                        : Component.translatable("menu.wrights.mine_scan_pulse_free", MineTool.scanReach()), null, null);
                int marks = OreMap.count();
                info(marks > 0
                        ? Component.translatable("menu.wrights.mine_scan_marks", marks, WrightsHud.clock(OreMap.secondsLeft()))
                        : Component.translatable("menu.wrights.mine_scan_none"), null, null);
                ores();
            }
            case MineTool.LOOK -> info(ToolViews.lookReach(), null, null);
            case MineTool.HARVEST -> {
                boolean corners = WrightsClientConfig.harvestCorners();
                choice("menu.wrights.harvest_pick", "menu.wrights.harvest_pick_tip",
                        new Option("menu.wrights.harvest_pick_block", !corners, () -> WrightsClientConfig.setHarvestCorners(false)),
                        new Option("hud.wrights.mode_corners", corners, () -> WrightsClientConfig.setHarvestCorners(true)));
                if (corners) {
                    info(Component.translatable("menu.wrights.harvest_corners_how"), null, null);
                } else {
                    stepper("menu.wrights.harvest_reach", 0, 16, WrightsClientConfig::harvestReach, WrightsClientConfig::setHarvestReach, 74, ToolViews::around);
                }
            }
            case MineTool.MINE_ORES -> {
                ores();
                boolean tunnel = WrightsClientConfig.oreTunnel();
                choice("menu.wrights.mine_tunnel", "menu.wrights.mine_tunnel_hint",
                        new Option("hud.wrights.mine_ores_only_choice", !tunnel, () -> WrightsClientConfig.setOreTunnel(false)),
                        new Option("hud.wrights.mine_ores_tunnel_choice", tunnel, () -> WrightsClientConfig.setOreTunnel(true)));
                buttons(new Action("menu.wrights.mine_ores_stop_all", true, "menu.wrights.mine_ores_stop_all_hint", () -> {
                    PacketDistributor.sendToServer(new BlueprintPayloads.MineOresStop());
                    this.minecraft.setScreen(null);
                }));
            }
            default -> {
                int max = WrightsConfig.MAX_MINE_AXIS;
                stepper("menu.wrights.mine_width", 1, max, WrightsClientConfig::mineWidth, WrightsClientConfig::setMineWidth);
                stepper("menu.wrights.mine_height", 1, max, WrightsClientConfig::mineHeight, WrightsClientConfig::setMineHeight);
                stepper("menu.wrights.mine_depth", 1, max, WrightsClientConfig::mineDepth, WrightsClientConfig::setMineDepth);
            }
        }
        if (!MineTool.finds(style)) {
            drops();
        }
    }

    /** Which ores to look for. */
    private void ores() {
        if (OreChips.ready()) {
            chips(OreChips.chips());
            info(OreChips.count(), "menu.wrights.ore_filter_tip", null);
        }
    }

    private void drops() {
        // A harvest always gives the crystals.
        boolean harvest = MineTool.style() == MineTool.HARVEST;
        boolean voids = WrightsClientConfig.mineVoid() && !harvest;
        List<Tile> ways = new ArrayList<>();
        for (DigMode way : DigMode.values()) {
            ways.add(new Tile(DigCards.key(way, "_short"), DigCards.icon(way), DigCards.chosen(harvest) == way,
                    harvest && way == DigMode.VOID ? "menu.wrights.dig_not_crystals" : DigCards.lock(way) == null ? null : DigCards.key(way, "_lock"), () -> WrightsClientConfig.setDigMode(way)));
        }
        tiles(ways);
        if (voids && DigCards.lock(DigMode.KEEP) != null) {
            info(Component.translatable("menu.wrights.dig_need_keep"), null, null);
        } else if (voids) {
            info(Component.translatable("menu.wrights.mine_drops_void"), "menu.wrights.mine_drops_hint", null);
        } else if (WrightsClientState.supplyBound && WrightsClientState.supplyPos != null) {
            BlockPos chest = WrightsClientState.supplyPos;
            info(Component.translatable("hud.wrights.mine_drops_chest", chest.getX(), chest.getY(), chest.getZ()),
                    "menu.wrights.mine_drops_chest_hint", () -> {
                        // Show the drop chest in the world for a few seconds.
                        WrightsClientState.highlightSupply();
                        this.minecraft.setScreen(null);
                    });
        } else {
            info(Component.translatable("hud.wrights.mine_drops_inventory"), "menu.wrights.mine_drops_hint", null);
        }
        buttons(new Action("menu.wrights.mine_bind_chest", true, null, this::startBind),
                new Action("menu.wrights.mine_clear_chest", WrightsClientState.supplyBound, null, WrightsClientState::clearSupplyBind));
    }

    private void startBind() {
        MineTool.bindAim = true;
        this.minecraft.setScreen(null);
        if (this.minecraft.player != null) {
            Players.tell(this.minecraft.player, Component.translatable("hud.wrights.mine_bind_aim"), true);
        }
    }

    @Override
    Subject subject() {
        int style = MineTool.style();
        Component size = switch (style) {
            case MineTool.TUNNEL -> Component.translatable("menu.wrights.size",
                    WrightsClientConfig.digWidth(), WrightsClientConfig.digHeight(), WrightsClientConfig.digAhead());
            case MineTool.STAIRS_DOWN, MineTool.STAIRS_UP -> Component.translatable("screen.wrights.quick_edit_size",
                    WrightsClientConfig.stairsWidth(), WrightsClientConfig.stairsHeight());
            // A harvest says it under Area.
            case MineTool.HARVEST, MineTool.SCAN, MineTool.MINE_ORES, MineTool.LOOK -> null;
            default -> Component.translatable("menu.wrights.size",
                    WrightsClientConfig.mineWidth(), WrightsClientConfig.mineHeight(), WrightsClientConfig.mineDepth());
        };
        return new Subject(path(style == MineTool.HARVEST ? "hud.wrights.main_routines" : "hud.wrights.hold_dig"), Component.translatable(MineTool.styleKey()), HoldMenuTree.icon(style), size, null);
    }
}
