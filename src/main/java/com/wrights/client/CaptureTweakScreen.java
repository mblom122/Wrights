package com.wrights.client;

import java.util.List;

import net.minecraft.network.chat.Component;

import com.wrights.client.WrightsClientState.CaptureStyle;

/**
 * Shift+right-click quick settings for New template: Two corners, Box, or Move.
 * Move stays locked until a box exists. Setting the second corner is still Shift+right-click on a block.
 */
public class CaptureTweakScreen extends QuickEditScreen {
    public CaptureTweakScreen() {
        super("screen.wrights.capture_tweak_title", "screen.wrights.capture_tweak_hint");
    }

    @Override
    void addRows() {
        tiles(List.of(
                style(CaptureStyle.CORNERS, "hud.wrights.mode_corners", null),
                style(CaptureStyle.BOX, "hud.wrights.mode_box", null),
                style(CaptureStyle.MOVE, "hud.wrights.mode_move", WrightsClientState.hasBox() ? null : "hud.wrights.mode_move_need")));
    }

    private static Tile style(CaptureStyle style, String key, String lockedKey) {
        return new Tile(key, icon(style), WrightsClientState.captureStyle == style, lockedKey,
                () -> WrightsClientState.chooseCaptureStyle(style));
    }

    /** The same pictures as in the Shift menu. */
    private static String icon(CaptureStyle style) {
        return switch (style) {
            case CORNERS -> "floor";
            case BOX -> "box";
            case MOVE -> "path";
        };
    }

    @Override
    Subject subject() {
        CaptureStyle style = WrightsClientState.captureStyle;
        String name = switch (style) {
            case CORNERS -> "hud.wrights.mode_corners";
            case BOX -> "hud.wrights.mode_box";
            case MOVE -> "hud.wrights.mode_move";
        };
        return new Subject(path("hud.wrights.main_build", "hud.wrights.hold_copy"), Component.translatable(name), icon(style), null, null);
    }
}
