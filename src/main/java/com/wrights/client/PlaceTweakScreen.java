package com.wrights.client;

import java.util.List;

import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;

/**
 * Shift+right-click quick settings for Place: To me, Bridge, or Stairs, path offset and width,
 * stairs up/down, Keep blocks / Replace, and materials.
 * Look / Anchor is a Shape and Exchange tweak, not a Place style.
 */
public class PlaceTweakScreen extends QuickEditScreen {
    /** Limit of every Place size, the same as in {@link WrightsClientConfig#setPlaceBridgeOffset}. */
    private static final int MAX = 12;

    public PlaceTweakScreen() {
        super("screen.wrights.place_tweak_title", "screen.wrights.place_tweak_hint");
    }

    @Override
    void addRows() {
        boolean bridge = WrightsClientConfig.placeBridgeStyle();
        boolean stairs = WrightsClientConfig.placeStairsStyle();
        tiles(List.of(
                new Tile("menu.wrights.place_aim_me", "path", !bridge && !stairs, null, () -> WrightsClientConfig.setPlaceStyle(1)),
                new Tile("menu.wrights.place_aim_bridge", "bridge", bridge, null, () -> WrightsClientConfig.setPlaceStyle(2)),
                new Tile("menu.wrights.place_aim_stairs", "stairs", stairs, null, () -> WrightsClientConfig.setPlaceStyle(3))));
        if (bridge || stairs) {
            stepper(stairs ? "menu.wrights.place_stairs_height" : "menu.wrights.place_bridge_offset", 1, MAX,
                    WrightsClientConfig::placeBridgeOffset, WrightsClientConfig::setPlaceBridgeOffset);
        }
        stepper(stairs ? "menu.wrights.place_stairs_width" : "menu.wrights.place_bridge_width", 1, MAX,
                WrightsClientConfig::placeBridgeWidth, WrightsClientConfig::setPlaceBridgeWidth);
        if (bridge) {
            boolean replace = WrightsClientConfig.placeReplace();
            choice("menu.wrights.place_replace", "menu.wrights.place_replace_hint",
                    new Option("menu.wrights.place_replace_off", !replace, () -> WrightsClientConfig.setPlaceReplace(false)),
                    new Option("menu.wrights.place_replace_on", replace, () -> WrightsClientConfig.setPlaceReplace(true)));
        } else if (stairs) {
            boolean up = WrightsClientConfig.placeStairsUp();
            choice("menu.wrights.place_stairs_dir", "menu.wrights.place_stairs_dir_hint",
                    new Option("menu.wrights.place_stairs_up", up, () -> WrightsClientConfig.setPlaceStairsUp(true)),
                    new Option("menu.wrights.place_stairs_down", !up, () -> WrightsClientConfig.setPlaceStairsUp(false)));
        } else {
            stepper("menu.wrights.place_to_me_height", 1, MAX,
                    WrightsClientConfig::placeToMeHeight, WrightsClientConfig::setPlaceToMeHeight);
        }
        materials("menu.wrights.shape_materials");
    }

    @Override
    Subject subject() {
        int width = WrightsClientConfig.placeBridgeWidth();
        int offset = WrightsClientConfig.placeBridgeOffset();
        Component build = path("hud.wrights.main_build", "hud.wrights.tool_place");
        if (WrightsClientConfig.placeBridgeStyle()) {
            return new Subject(build, Component.translatable("menu.wrights.place_aim_bridge"), "bridge",
                    Component.translatable("screen.wrights.quick_edit_size", width, offset), QuickEditModel.path());
        }
        if (WrightsClientConfig.placeStairsStyle()) {
            return new Subject(build, Component.translatable(WrightsClientConfig.placeStairsUp() ? "hud.wrights.mine_stairs_up" : "hud.wrights.mine_stairs_down"),
                    WrightsClientConfig.placeStairsUp() ? "stairs" : "stairs_down",
                    Component.translatable("menu.wrights.size", width, offset, offset), QuickEditModel.path());
        }
        return new Subject(build, Component.translatable("menu.wrights.place_aim_me"), "path",
                Component.translatable("screen.wrights.quick_edit_size", width, WrightsClientConfig.placeToMeHeight()), QuickEditModel.toMe());
    }
}
