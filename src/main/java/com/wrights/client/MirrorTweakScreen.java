package com.wrights.client;

import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.Mirror;

/**
 * Shift+right-click quick settings for Mirror: Blocks / Blueprints mode, Axis or Anchored face,
 * axes or copy count, and the options you flip most often while building.
 */
public class MirrorTweakScreen extends QuickEditScreen {
    public MirrorTweakScreen() {
        super("screen.wrights.mirror_tweak_title", "screen.wrights.mirror_tweak_hint");
    }

    @Override
    void addRows() {
        boolean blocks = WrightsClientConfig.mirrorBlocks();
        int axes = WrightsClientConfig.MIRROR_AXES.get() & 7;
        if (WrightsConfig.allowMirrorBlocks() && WrightsConfig.allowMirrorBlueprints()) {
            choice("menu.wrights.mirror_mode", null,
                    new Option("menu.wrights.mirror_blocks", blocks, () -> WrightsClientConfig.setMirrorBlocks(true)),
                    new Option("menu.wrights.mirror_blueprints", !blocks, () -> WrightsClientConfig.setMirrorBlocks(false)));
        }
        if (WrightsConfig.allowMirrorAxes()) {
            choice("menu.wrights.mirror_style", null,
                    new Option("menu.wrights.mirror_style_axis", axes != 0, WrightsClientConfig::setMirrorStyleAxes),
                    new Option("menu.wrights.mirror_style_face", axes == 0, WrightsClientConfig::setMirrorStyleAnchored));
        }
        if (WrightsConfig.allowMirrorAxes() && axes != 0) {
            choice("menu.wrights.mirror_axis", null,
                    axis("menu.wrights.mirror_axis_x", axes, Mirror.AXIS_X),
                    axis("menu.wrights.mirror_axis_y", axes, Mirror.AXIS_Y),
                    axis("menu.wrights.mirror_axis_z", axes, Mirror.AXIS_Z));
        } else {
            int max = Math.max(1, WrightsConfig.maxMirrorCopies());
            stepper("menu.wrights.mirror_pattern", 1, max,
                    () -> WrightsConfig.allowedPattern(WrightsClientConfig.MIRROR_PATTERN.get()),
                    copies -> WrightsClientConfig.setMirrorPattern(Math.max(1, Math.min(max, copies))));
        }
        onOff("menu.wrights.mirror_shapes", WrightsClientConfig.MIRROR_SHAPES.get(), WrightsClientConfig::setMirrorShapes);
        onOff("menu.wrights.mirror_on", WrightsClientConfig.MIRROR_ON.get(), WrightsClientConfig::setMirrorOn);
        if (blocks && WrightsConfig.allowMirrorReplace()) {
            onOff("menu.wrights.mirror_replace", WrightsClientConfig.mirrorReplace(), WrightsClientConfig::setMirrorReplace);
        }
        if (blocks && WrightsConfig.allowMirrorMine()) {
            onOff("menu.wrights.mirror_mine", WrightsClientConfig.mirrorMine(), WrightsClientConfig::setMirrorMine);
            if (WrightsClientConfig.mirrorMine()) {
                boolean any = WrightsClientConfig.mirrorMineAny();
                choice(null, null,
                        new Option("menu.wrights.mirror_mine_same", !any, () -> WrightsClientConfig.setMirrorMineAny(false)),
                        new Option("menu.wrights.mirror_mine_any", any, () -> WrightsClientConfig.setMirrorMineAny(true)));
                if (WrightsConfig.allowVoidBlocks()) {
                    onOff("menu.wrights.mirror_mine_void", WrightsClientConfig.mirrorMineVoid(), WrightsClientConfig::setMirrorMineVoid);
                }
            }
        }
    }

    private static Option axis(String key, int axes, int axis) {
        return new Option(key, (axes & axis) != 0, () -> WrightsClientConfig.toggleMirrorAxis(axis));
    }

    @Override
    Subject subject() {
        boolean blocks = WrightsClientConfig.mirrorBlocks();
        return new Subject(path("hud.wrights.main_build", "hud.wrights.tool_mirror"),
                Component.translatable(blocks ? "menu.wrights.mirror_blocks" : "menu.wrights.mirror_blueprints"), "mirror", null, null);
    }
}
