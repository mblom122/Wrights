package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import com.wrights.WrightsMod;
import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.BoxEdits;
import com.wrights.blueprint.Shapes;

import net.minecraft.core.Direction;

@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class WrightsHud {
    private WrightsHud() {
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        drawDockWait(event.getGuiGraphics(), minecraft);
        drawJobNotices(event.getGuiGraphics(), minecraft);
        drawCenterTip(event.getGuiGraphics(), minecraft);
        if (minecraft.screen != null || !com.wrights.item.ControllerItem.isHeld(minecraft.player)) {
            return;
        }
        Component line = null;
        Component sub = null;
        Component note = null;
        Component offset = mirrorOffset(minecraft);
        List<Component> look = List.of();
        Component task = taskLine();
        // Under-mode how-to tips removed — the timed Shift/Ctrl mode window already covers that.
        boolean showHelp = false;
        if (WrightsClientState.bindPort != null) {
            line = Component.translatable("hud.wrights.port_chest");
            sub = Component.translatable("hud.wrights.port_chest_sub");
        } else if (WrightsClientState.mode == WrightsClientState.Mode.CAPTURE) {
            boolean box = WrightsClientState.captureStyle == WrightsClientState.CaptureStyle.BOX;
            boolean move = WrightsClientState.captureStyle == WrightsClientState.CaptureStyle.MOVE;
            if (move && WrightsClientState.moveGrabbed && WrightsClientState.hasBox()) {
                line = volumeLine();
                sub = Component.translatable("hud.wrights.move_sub");
                note = Component.translatable("hud.wrights.resize_side");
            } else if (move) {
                line = Component.translatable(WrightsClientState.hasBox() ? "hud.wrights.move_aim" : "hud.wrights.mode_move_need");
                sub = Component.translatable("hud.wrights.mode_how");
                if (WrightsClientState.hasBox()) {
                    note = Component.translatable("hud.wrights.resize_side");
                }
            } else if (box && WrightsClientState.boxDragging && WrightsClientState.hasBox()) {
                line = volumeLine();
                sub = Component.translatable("hud.wrights.box_sub");
            } else if (box && WrightsClientState.cornerA != null) {
                if (WrightsClientState.hasBox()) {
                    line = volumeLine();
                    sub = Component.translatable("hud.wrights.shape_open");
                    note = Component.translatable("hud.wrights.resize_side");
                } else {
                    line = Component.translatable("hud.wrights.box_idle");
                    sub = Component.translatable("hud.wrights.mode_how");
                }
            } else if (WrightsClientState.cornerA == null) {
                line = Component.translatable("hud.wrights.capture");
                sub = Component.translatable("hud.wrights.mode_how");
            } else if (WrightsClientState.cornerB == null) {
                line = Component.translatable("hud.wrights.capture_second");
                sub = Component.translatable("hud.wrights.mode_how");
            } else {
                line = volumeLine();
                sub = Component.translatable("hud.wrights.shape_open");
                note = Component.translatable("hud.wrights.resize_side");
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.SAVING) {
            line = Component.translatable("hud.wrights.saving", WrightsClientState.name);
        } else if (WrightsClientState.mode == WrightsClientState.Mode.BUILD) {
            if (WrightsClientState.placeToolActive()) {
                line = placeStatusLine();
                sub = placeFooter();
                if (WrightsClientConfig.shapeMaterials().isEmpty()) {
                    note = Component.translatable("hud.wrights.shape_pick_material");
                }
            } else if (WrightsClientState.exchangeToolActive()) {
                line = exchangeStatusLine();
                sub = Component.translatable("hud.wrights.exchange_explain");
                if (WrightsClientConfig.shapeMaterials().isEmpty()) {
                    note = Component.translatable("hud.wrights.shape_pick_material");
                }
            } else if (WrightsClientState.shapeToolActive()) {
                line = shapeStatusLine();
                sub = Component.translatable(shapeFooter(minecraft));
                if (WrightsClientConfig.shapeMaterials().isEmpty()) {
                    note = Component.translatable("hud.wrights.shape_pick_material");
                }
            } else if (WrightsClientState.mirrorToolActive()) {
                line = mirrorStatusLine();
                sub = Component.translatable(mirrorFooter(minecraft));
            } else if (WrightsClientState.bindSupply) {
                // Must run before buildId == null — Bind inventory does not need a blueprint.
                line = Component.translatable("hud.wrights.bind_explain");
                sub = supplyChoice(minecraft);
            } else if (WrightsClientState.buildId == null) {
                line = Component.translatable("hud.wrights.pick_blueprint");
            } else {
                line = Component.translatable("hud.wrights.build", WrightsClientState.buildName);
                sub = Component.translatable(WrightsClientState.supplyBound ? "hud.wrights.build_chest" : "hud.wrights.build_inventory");
                note = Component.translatable("hud.wrights.rotate_scroll");
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.MANAGE) {
            line = Component.translatable("hud.wrights.manage_explain");
        } else if (MineTool.active()) {
            if (MineTool.bindAim) {
                line = Component.translatable("hud.wrights.mine_bind_aim");
                sub = supplyChoice(minecraft);
            } else {
                line = mineStatusLine();
                sub = mineDropsLine();
                note = Component.translatable(switch (MineTool.style()) {
                    case MineTool.SCAN -> "hud.wrights.mine_scan_note";
                    case MineTool.MINE_ORES -> OreMap.count() > 0 ? "hud.wrights.mine_ores_scroll" : "hud.wrights.mine_ores_scan";
                    case MineTool.TUNNEL -> "hud.wrights.mine_dig_scroll";
                    case MineTool.STAIRS_DOWN, MineTool.STAIRS_UP -> "hud.wrights.mine_stairs_scroll";
                    default -> "hud.wrights.mine_quarry_scroll";
                });
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.INFO) {
            look = InfoLook.describe(minecraft);
            if (look.isEmpty()) {
                line = Component.translatable("hud.wrights.info_explain");
            } else {
                offset = null;
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.LINK) {
            line = Component.translatable("hud.wrights.link_explain");
            sub = Component.translatable("hud.wrights.link_targets");
        } else if (WrightsClientState.mode == WrightsClientState.Mode.JOBS) {
            com.wrights.network.BlueprintPayloads.JobLine aimed = WrightsClientState.jobAimed();
            if (aimed == null) {
                line = Component.translatable("hud.wrights.jobs_explain");
            } else {
                boolean stalled = aimed.waitKind() == com.wrights.job.BuildJob.WAIT_ITEMS;
                String title = aimed.undoing() ? "hud.wrights.job_undoing" : aimed.paused() ? "hud.wrights.job_paused" : stalled ? "hud.wrights.job_stalled" : "hud.wrights.job_building";
                line = Component.translatable(title, aimed.name());
                String time = WrightsClientState.timeLeft(aimed);
                int percent = WrightsClientState.percent(aimed);
                sub = time.isEmpty()
                        ? (aimed.held() > 0
                                ? Component.translatable("hud.wrights.job_detail_held", aimed.done(), aimed.total(), percent, aimed.skipped(), aimed.held())
                                : Component.translatable("hud.wrights.job_detail", aimed.done(), aimed.total(), percent, aimed.skipped()))
                        : (aimed.held() > 0
                                ? Component.translatable("hud.wrights.job_detail_held_time", aimed.done(), aimed.total(), percent, aimed.skipped(), aimed.held(), time)
                                : Component.translatable("hud.wrights.job_detail_time", aimed.done(), aimed.total(), percent, aimed.skipped(), time));
                note = WrightsClientState.jobWait(aimed);
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.NONE) {
            line = Component.translatable("hud.wrights.task_ready_sub");
        }
        // Drop how-to tips; keep live status (shape size, job progress, Info look, …).
        if (!showHelp) {
            if (!liveStatusDetail(line, look)) {
                line = null;
                sub = null;
                note = null;
                offset = null;
            } else {
                // Explain footers are tips; status-only lines (job wait, missing materials) stay.
                if (WrightsClientState.placeToolActive()
                        || WrightsClientState.exchangeToolActive()
                        || WrightsClientState.shapeToolActive()
                        || WrightsClientState.mirrorToolActive()) {
                    sub = null;
                }
            }
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int taskWidth = minecraft.font.width(task) + 16;
        int detailWidth = 0;
        int detailHeight = 0;
        if (!look.isEmpty()) {
            for (Component row : look) {
                detailWidth = Math.max(detailWidth, minecraft.font.width(row));
            }
            detailWidth += 16;
            detailHeight = 6 + look.size() * 12;
        } else if (line != null) {
            boolean hideNote = note != null && showCtrlHelp(minecraft);
            detailWidth = minecraft.font.width(line);
            if (sub != null) {
                detailWidth = Math.max(detailWidth, minecraft.font.width(sub));
            }
            if (note != null && !hideNote) {
                detailWidth = Math.max(detailWidth, minecraft.font.width(note));
            }
            if (offset != null) {
                detailWidth = Math.max(detailWidth, minecraft.font.width(offset));
            }
            detailWidth += 16;
            int rows = 1 + (sub == null ? 0 : 1) + (note == null || hideNote ? 0 : 1) + (offset == null ? 0 : 1);
            detailHeight = 6 + rows * 12;
        }
        // Mode title + timed help use Options → Move messages (default: Bottom = above hotbar / hearts).
        int taskH = 14;
        int stackWidth = Math.max(taskWidth, Math.max(detailWidth, 1));
        int stackHeight = taskH + (detailHeight == 0 ? 0 : 4 + detailHeight);
        int stackX = HudAnchor.hintX(graphics.guiWidth(), stackWidth);
        int stackY = HudAnchor.hintY(graphics.guiHeight(), stackHeight);
        int center = stackX + stackWidth / 2;
        int taskX = center - taskWidth / 2;
        // Near the bottom (default), keep the mode title closest to the hotbar and stack help above.
        boolean helpAbove = detailHeight > 0 && (HudAnchor.hintSpot() == HudAnchor.BOTTOM
                || stackY + stackHeight / 2 > graphics.guiHeight() / 2);
        int taskY = helpAbove ? stackY + detailHeight + 4 : stackY;
        int detailTop = helpAbove ? stackY : stackY + taskH + 4;
        graphics.fill(taskX, taskY, taskX + taskWidth, taskY + taskH, 0xC0101822);
        graphics.fill(taskX, taskY, taskX + 2, taskY + taskH, WrightsUi.COPPER);
        graphics.drawString(minecraft.font, task, taskX + 8, taskY + 3, WrightsUi.COPPER, false);
        if (line == null && look.isEmpty() && !showModes(minecraft) && !showMainModes(minecraft) && !showCtrlHelp(minecraft) && !keyHintsShown()) {
            return;
        }
        if (!look.isEmpty() || line != null) {
            int x = center - detailWidth / 2;
            graphics.fill(x, detailTop, x + detailWidth, detailTop + detailHeight, 0xC0101822);
            graphics.fill(x, detailTop, x + 2, detailTop + detailHeight, WrightsUi.COPPER);
            int textY = detailTop + 4;
            if (!look.isEmpty()) {
                for (int i = 0; i < look.size(); i++) {
                    graphics.drawString(minecraft.font, look.get(i), x + 8, textY, i == 0 ? WrightsUi.TEXT : WrightsUi.MUTED, false);
                    textY += 12;
                }
            } else {
                graphics.drawString(minecraft.font, line, x + 8, textY, WrightsUi.TEXT, false);
                if (sub != null) {
                    textY += 12;
                    graphics.drawString(minecraft.font, sub, x + 8, textY, WrightsUi.MUTED, false);
                }
                // Hide the one-line Ctrl tip while the full Ctrl hold panel is open.
                if (note != null && !showCtrlHelp(minecraft)) {
                    textY += 12;
                    graphics.drawString(minecraft.font, note, x + 8, textY, 0xFFF0C14A, false);
                }
                if (offset != null) {
                    textY += 12;
                    graphics.drawString(minecraft.font, offset, x + 8, textY, WrightsUi.TEAL, false);
                }
            }
        }
        if (WrightsClientState.placeToolActive() && WrightsClientConfig.placePathStyle()) {
            drawPathModeBanner(graphics, minecraft);
        } else if (MineTool.active() && MineTool.dig()) {
            drawStateBanner(graphics, minecraft, MineTool.digActive,
                    MineTool.digActive ? "hud.wrights.mine_dig_banner_on" : "hud.wrights.mine_dig_banner_off");
        }
        if (!showMainModes(minecraft) && !showCtrlHelp(minecraft) && !showModes(minecraft)) {
            drawMissingSetupBanner(graphics, minecraft);
        }
        if (showMainModes(minecraft) || showModes(minecraft)) {
            drawAllModes(graphics, minecraft);
        } else if (showCtrlHelp(minecraft)) {
            drawCtrlHelp(graphics, minecraft);
        } else if (keyHintsShown()) {
            // The list keeps clear of the mode title and its help lines.
            int avoidLeft = taskX;
            int avoidRight = taskX + taskWidth;
            int avoidTop = taskY;
            int avoidBottom = taskY + taskH;
            if (!look.isEmpty() || line != null) {
                avoidLeft = Math.min(avoidLeft, center - detailWidth / 2);
                avoidRight = Math.max(avoidRight, center - detailWidth / 2 + detailWidth);
                avoidTop = stackY;
                avoidBottom = stackY + stackHeight;
            }
            drawKeyHints(graphics, minecraft, new int[] {avoidLeft, avoidTop, avoidRight, avoidBottom});
        }
    }

    /** Ticks the Controls list stays after the controller is taken out or a hotkey is used. */
    private static final int KEY_HINT_TICKS = 100;
    /** The last ticks fade it out instead of cutting it off. */
    private static final int KEY_HINT_FADE = 15;
    private static int keyHintTicks = KEY_HINT_TICKS;

    /** Shows the Controls list again for a few seconds. */
    public static void wakeKeyHints() {
        keyHintTicks = KEY_HINT_TICKS;
    }

    /** Once a client tick with no screen open: counts the Controls list down. */
    public static void tickKeyHints() {
        if (keyHintTicks > 0) {
            keyHintTicks--;
        }
    }

    private static boolean keyHintsShown() {
        return WrightsClientConfig.KEY_HINTS.get() && keyHintTicks > 0;
    }

    /** {@code color} with its alpha scaled by {@code fade}, kept above the point where text would draw opaque. */
    private static int faded(int color, float fade) {
        int alpha = Math.max(8, Math.round((color >>> 24) * fade));
        return alpha << 24 | color & 0xFFFFFF;
    }

    /**
     * Small controls list in the menu's spot while the controller is held and no other panel is
     * open there, so new players can find the Shift / Ctrl chords. Options → Messages hides it.
     */
    private static void drawKeyHints(GuiGraphics graphics, Minecraft minecraft, int[] avoid) {
        List<Component[]> rows = new java.util.ArrayList<>();
        int main = WrightsClientState.currentMainMode();
        boolean build = WrightsClientState.mode == WrightsClientState.Mode.CAPTURE
                || WrightsClientState.mode == WrightsClientState.Mode.BUILD;
        keyRow(rows, "hud.wrights.keys_shift", "hud.wrights.keys_shift_do");
        keyRow(rows, "hud.wrights.keys_shift_scroll", main == 0 || main == 4
                ? "hud.wrights.keys_shift_scroll_do" : "hud.wrights.keys_shift_scroll_mode");
        keyRow(rows, "hud.wrights.keys_ctrl_shift_scroll", "hud.wrights.keys_ctrl_shift_scroll_do");
        if (ctrlHelpKind() != CtrlHelp.NONE || MineTool.active()) {
            keyRow(rows, "hud.wrights.keys_ctrl", "hud.wrights.keys_ctrl_do");
        }
        if (build) {
            keyRow(rows, "hud.wrights.keys_shift_use", "hud.wrights.keys_shift_use_do");
            keyRow(rows, "hud.wrights.keys_options", "hud.wrights.keys_options_do");
        } else if (MineTool.active()) {
            keyRow(rows, "hud.wrights.keys_shift_use", "hud.wrights.keys_mine_quick_do");
            keyRow(rows, "hud.wrights.keys_options", "hud.wrights.keys_mine_page_do");
        }
        if (WrightsClientState.shapeToolActive() || WrightsClientState.exchangeToolActive()
                || WrightsClientState.placeToolActive()) {
            keyRow(rows, "hud.wrights.keys_pick", "hud.wrights.keys_pick_do");
        }
        rows.add(new Component[] {
                WrightsInput.MENU.getTranslatedKeyMessage(),
                Component.translatable("hud.wrights.keys_menu_do")});
        Component title = Component.translatable("hud.wrights.keys_title");
        Component off = Component.translatable("hud.wrights.keys_off");
        int keyWidth = 0;
        int doWidth = 0;
        for (Component[] row : rows) {
            keyWidth = Math.max(keyWidth, minecraft.font.width(row[0]));
            doWidth = Math.max(doWidth, minecraft.font.width(row[1]));
        }
        int width = Math.max(keyWidth + doWidth + 30, Math.max(minecraft.font.width(title), minecraft.font.width(off)) + 20);
        int height = 18 + rows.size() * 11 + 14;
        int x = HudAnchor.modeX(graphics.guiWidth(), width);
        int y = HudAnchor.modeY(graphics.guiHeight(), height);
        float scale = 1.0F;
        if (x < avoid[2] && x + width > avoid[0] && y < avoid[3] && y + height > avoid[1]) {
            // It would cover the mode help: move it to the side the help is not on, and shrink it if the room is short.
            boolean leftSide = x + width / 2 <= (avoid[0] + avoid[2]) / 2;
            int room = leftSide ? avoid[0] - 6 - 2 : graphics.guiWidth() - 2 - (avoid[2] + 6);
            if (room >= width) {
                x = leftSide ? avoid[0] - 6 - width : avoid[2] + 6;
            } else if (room >= width * 0.6F) {
                scale = room / (float) width;
                int bottom = y + height;
                x = leftSide ? 2 : avoid[2] + 6;
                y = bottom - Math.round(height * scale);
            } else {
                y = Math.max(2, avoid[1] - 4 - height);
            }
        }
        float fade = Math.min(1.0F, keyHintTicks / (float) KEY_HINT_FADE);
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        graphics.fill(0, 0, width, height, faded(0x90101822, fade));
        graphics.fill(0, 0, 2, height, faded(WrightsUi.COPPER, fade));
        graphics.drawString(minecraft.font, title, 10, 5, faded(WrightsUi.TEXT, fade), false);
        int rowY = 18;
        for (Component[] row : rows) {
            graphics.drawString(minecraft.font, row[0], 10, rowY, faded(0xFFF2C14E, fade), false);
            graphics.drawString(minecraft.font, row[1], 20 + keyWidth, rowY, faded(WrightsUi.MUTED, fade), false);
            rowY += 11;
        }
        graphics.drawString(minecraft.font, off, 10, height - 11, faded(0xFF5C6A74, fade), false);
        pose.popPose();
    }

    private static void keyRow(List<Component[]> rows, String key, String action) {
        rows.add(new Component[] {Component.translatable(key), Component.translatable(action)});
    }

    /**
     * Large ON/OFF label in the middle of the screen while Bridge is selected.
     * The hotbar status line is easy to miss when walking a path.
     */
    private static void drawPathModeBanner(GuiGraphics graphics, Minecraft minecraft) {
        boolean on = WrightsClientState.bridgeActive;
        drawStateBanner(graphics, minecraft, on, on
                ? "hud.wrights.place_bridge_banner_on"
                : "hud.wrights.place_bridge_banner_off");
    }

    /** Green ON / red OFF label in the middle of the screen, for tools that keep working while you walk. */
    private static void drawStateBanner(GuiGraphics graphics, Minecraft minecraft, boolean on, String key) {
        Component label = Component.translatable(key);
        int color = on ? 0xFF6FCF97 : 0xFFE07A7A;
        int width = minecraft.font.width(label) + 20;
        int height = 16;
        int x = (graphics.guiWidth() - width) / 2;
        int y = graphics.guiHeight() / 2 - 36;
        graphics.fill(x, y, x + width, y + height, 0xC0101822);
        graphics.fill(x, y, x + 2, y + height, color);
        graphics.drawCenteredString(minecraft.font, label, graphics.guiWidth() / 2, y + 4, color);
    }

    /**
     * Centered cue for the least required missing options (material, anchor, blueprint, …).
     * Easy to miss in the bottom tip stack — especially when Shape/Place draws nothing without materials.
     */
    private static void drawMissingSetupBanner(GuiGraphics graphics, Minecraft minecraft) {
        List<Component> lines = missingVitalOptions(minecraft);
        if (lines.isEmpty()) {
            return;
        }
        Component title = Component.translatable("hud.wrights.need_setup");
        int color = 0xFFF0C14A;
        int width = minecraft.font.width(title) + 20;
        for (Component line : lines) {
            width = Math.max(width, minecraft.font.width(line) + 20);
        }
        int height = 10 + (1 + lines.size()) * 12;
        int x = (graphics.guiWidth() - width) / 2;
        int y = graphics.guiHeight() / 2 - 28;
        graphics.fill(x, y, x + width, y + height, 0xC0101822);
        graphics.fill(x, y, x + 2, y + height, color);
        int textY = y + 6;
        graphics.drawCenteredString(minecraft.font, title, graphics.guiWidth() / 2, textY, color);
        textY += 12;
        for (Component line : lines) {
            graphics.drawCenteredString(minecraft.font, line, graphics.guiWidth() / 2, textY, WrightsUi.TEXT);
            textY += 12;
        }
    }

    /** Short, least-required blockers for the active mode — empty when the mode can preview/act. */
    private static List<Component> missingVitalOptions(Minecraft minecraft) {
        List<Component> missing = new ArrayList<>(2);
        if (WrightsClientState.mode == WrightsClientState.Mode.CAPTURE
                && WrightsClientState.captureStyle == WrightsClientState.CaptureStyle.MOVE
                && !WrightsClientState.hasBox()) {
            missing.add(Component.translatable("hud.wrights.need_box"));
            return missing;
        }
        if (WrightsClientState.mode != WrightsClientState.Mode.BUILD) {
            return missing;
        }
        if (WrightsClientState.placeToolActive()
                || WrightsClientState.shapeToolActive()
                || WrightsClientState.exchangeToolActive()) {
            if (com.wrights.blueprint.ShapeMaterials.states(WrightsClientConfig.shapeMaterials()).isEmpty()) {
                missing.add(Component.translatable("hud.wrights.need_material"));
            }
            if (WrightsClientState.shapeToolActive()
                    && WrightsConfig.allowShapeAnchor()
                    && WrightsClientConfig.SHAPE_USE_ANCHOR.get()
                    && minecraft.level != null
                    && !WrightsClientConfig.shapePlaced(minecraft.level.dimension().location().toString())) {
                missing.add(Component.translatable("hud.wrights.need_shape_anchor"));
            }
            return missing;
        }
        if (WrightsClientState.mirrorToolActive()) {
            if (minecraft.level == null
                    || !WrightsClientConfig.mirrorPlaced(minecraft.level.dimension().location().toString())) {
                missing.add(Component.translatable("hud.wrights.need_mirror_anchor"));
            } else if (!WrightsClientConfig.mirrorBlocks() && WrightsClientState.buildId == null) {
                missing.add(Component.translatable("hud.wrights.need_blueprint"));
            }
            return missing;
        }
        if (!WrightsClientState.bindSupply && WrightsClientState.buildId == null) {
            missing.add(Component.translatable("hud.wrights.need_blueprint"));
        }
        return missing;
    }

    private static boolean controlDown(Minecraft minecraft) {
        return InputConstants.isKeyDown(minecraft.getWindow().getWindow(), GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(minecraft.getWindow().getWindow(), GLFW.GLFW_KEY_RIGHT_CONTROL);
    }

    /** Ctrl alone — shortcuts for the current capture/build tool. */
    private static boolean showCtrlHelp(Minecraft minecraft) {
        return controlDown(minecraft) && !minecraft.player.isShiftKeyDown() && ctrlHelpKind() != CtrlHelp.NONE;
    }

    private enum CtrlHelp {
        NONE,
        RESIZE,
        ROTATE,
        SIZE
    }

    private static CtrlHelp ctrlHelpKind() {
        if (WrightsClientState.mode == WrightsClientState.Mode.CAPTURE && WrightsClientState.hasBox()) {
            return CtrlHelp.RESIZE;
        }
        if (WrightsClientState.placeToolActive() && WrightsConfig.allowPlaceTool()) {
            return CtrlHelp.SIZE;
        }
        if (WrightsClientState.exchangeToolActive() && WrightsConfig.allowExchange()) {
            return CtrlHelp.SIZE;
        }
        if (WrightsClientState.shapeToolActive() && WrightsConfig.allowShape()) {
            return CtrlHelp.ROTATE;
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.BUILD
                && WrightsClientState.buildId != null
                && !WrightsClientState.bindSupply
                && !(WrightsClientState.mirrorToolActive() && WrightsClientConfig.mirrorBlocks())) {
            return CtrlHelp.ROTATE;
        }
        return CtrlHelp.NONE;
    }

    private static void drawCtrlHelp(GuiGraphics graphics, Minecraft minecraft) {
        CtrlHelp kind = ctrlHelpKind();
        boolean bridgeScroll = kind == CtrlHelp.SIZE
                && WrightsClientState.placeToolActive()
                && (WrightsClientConfig.placePathStyle() || WrightsClientConfig.placeStairsStyle());
        String titleKey = switch (kind) {
            case SIZE -> bridgeScroll ? "hud.wrights.ctrl_bridge_title" : "hud.wrights.ctrl_size_title";
            case ROTATE -> "hud.wrights.ctrl_rotate_title";
            default -> "hud.wrights.ctrl_resize_title";
        };
        String upKey = switch (kind) {
            case SIZE -> bridgeScroll ? "hud.wrights.ctrl_bridge_up" : "hud.wrights.ctrl_size_up";
            case ROTATE -> "hud.wrights.ctrl_rotate_up";
            default -> "hud.wrights.ctrl_resize_up";
        };
        String downKey = switch (kind) {
            case SIZE -> bridgeScroll ? "hud.wrights.ctrl_bridge_down" : "hud.wrights.ctrl_size_down";
            case ROTATE -> "hud.wrights.ctrl_rotate_down";
            default -> "hud.wrights.ctrl_resize_down";
        };
        String tipKey = switch (kind) {
            case SIZE -> bridgeScroll ? "hud.wrights.ctrl_bridge_tip" : "hud.wrights.ctrl_size_tip";
            case ROTATE -> WrightsClientState.shapeToolActive()
                    ? "hud.wrights.ctrl_rotate_shape_tip"
                    : "hud.wrights.ctrl_rotate_tip";
            default -> "hud.wrights.ctrl_resize_tip";
        };
        Component title = Component.translatable(titleKey);
        Component up = Component.translatable(upKey);
        Component down = Component.translatable(downKey);
        Component tip = Component.translatable(tipKey);
        int width = 180;
        width = Math.max(width, minecraft.font.width(title) + 28);
        width = Math.max(width, minecraft.font.width(up) + 28);
        width = Math.max(width, minecraft.font.width(down) + 28);
        width = Math.max(width, minecraft.font.width(tip) + 28);
        int height = 28 + 18 * 2 + 16;
        int x = HudAnchor.modeX(graphics.guiWidth(), width);
        int y = HudAnchor.modeY(graphics.guiHeight(), height);
        WrightsUi.hudPanel(graphics, x, y, width, height);
        graphics.drawString(minecraft.font, title, x + 12, y + 8, WrightsUi.TEXT, false);
        graphics.fill(x + 8, y + 21, x + width - 8, y + 35, 0xA0C47A3A);
        graphics.drawString(minecraft.font, up, x + 14, y + 24, 0xFFFFFFFF, false);
        graphics.drawString(minecraft.font, down, x + 14, y + 42, WrightsUi.MUTED, false);
        graphics.drawString(minecraft.font, tip, x + 12, y + 62, 0xFFF0C14A, false);
    }

    /**
     * True when {@code line} / Info look is live status (shape size, job progress, …).
     * Pure explain tips are not shown — the timed mode window covers those.
     */
    private static boolean liveStatusDetail(Component line, List<Component> look) {
        if (!look.isEmpty()) {
            return true;
        }
        // Wrightport Bind Chest aim is live even before Build mode was already selected.
        if (WrightsClientState.portChestAim()) {
            return line != null;
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.SAVING) {
            return true;
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.JOBS && WrightsClientState.jobAimed() != null) {
            return true;
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.BUILD) {
            if (WrightsClientState.placeToolActive()
                    || WrightsClientState.exchangeToolActive()
                    || WrightsClientState.shapeToolActive()
                    || WrightsClientState.mirrorToolActive()) {
                return line != null;
            }
            if (WrightsClientState.bindSupply) {
                return line != null;
            }
            // Armed blueprint name line is status; "pick a blueprint" is a tip.
            return WrightsClientState.buildId != null && line != null;
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.CAPTURE && WrightsClientState.hasBox()) {
            return line != null;
        }
        // The box size is the status: it is what a right-click will dig.
        if (MineTool.active()) {
            return line != null;
        }
        return false;
    }

    /** Quarry: width × height × depth. Dig with me: ON/OFF, tunnel size and reach. Find ores: marks left, or the scan cost. */
    private static Component mineStatusLine() {
        if (!com.wrights.research.Research.has(Minecraft.getInstance().player, com.wrights.research.ResearchNode.MINING)) {
            return com.wrights.research.Research.needs(com.wrights.research.ResearchNode.MINING).copy().withStyle(ChatFormatting.RED);
        }
        if (MineTool.ores()) {
            Component tunnel = Component.translatable(WrightsClientConfig.oreTunnel() ? "hud.wrights.mine_ores_tunnel" : "hud.wrights.mine_ores_only");
            int marks = OreMap.count();
            if (marks > 0 && !MineTool.scan()) {
                java.util.List<OreMap.Mark> vein = OreMap.target();
                if (vein.isEmpty()) {
                    return Component.translatable("hud.wrights.mine_ores_far");
                }
                Minecraft minecraft = Minecraft.getInstance();
                Component ore = minecraft.level.getBlockState(vein.get(0).pos()).getBlock().getName();
                return OreMap.targetMining()
                        ? Component.translatable("hud.wrights.mine_ores_vein_busy", vein.size(), ore)
                        : Component.translatable("hud.wrights.mine_ores_vein", vein.size(), ore, tunnel);
            }
            if (marks > 0) {
                return Component.translatable("hud.wrights.mine_ores_status", marks, clock(OreMap.secondsLeft()), tunnel);
            }
            if (!MineTool.scan()) {
                return Component.translatable("hud.wrights.mine_ores_none");
            }
            Minecraft minecraft = Minecraft.getInstance();
            int cost = com.wrights.item.FreeWork.of(minecraft.player) ? 0 : WrightsConfig.scanEnergy();
            return Component.translatable("hud.wrights.mine_scan_ready", com.wrights.energy.PortEnergy.fe(cost), WrightsConfig.scanRadius());
        }
        if (MineTool.stairs()) {
            return Component.translatable(
                    MineTool.style() == MineTool.STAIRS_UP ? "hud.wrights.mine_stairs_up_status" : "hud.wrights.mine_stairs_down_status",
                    WrightsClientConfig.stairsSteps(),
                    WrightsClientConfig.stairsWidth(),
                    WrightsClientConfig.stairsHeight());
        }
        if (MineTool.dig()) {
            return Component.translatable(
                    "hud.wrights.mine_dig_status",
                    Component.translatable(MineTool.digActive ? "hud.wrights.mine_dig_state_on" : "hud.wrights.mine_dig_state_off")
                            .withStyle(MineTool.digActive ? ChatFormatting.GREEN : ChatFormatting.RED),
                    WrightsClientConfig.digWidth(),
                    WrightsClientConfig.digHeight(),
                    WrightsClientConfig.digAhead());
        }
        return Component.translatable(
                "hud.wrights.mine_quarry_status",
                WrightsClientConfig.mineWidth(),
                WrightsClientConfig.mineHeight(),
                WrightsClientConfig.mineDepth());
    }

    /** Where mined blocks go: the bound chest, or your inventory. Nothing when Void is on. */
    private static Component mineDropsLine() {
        if (WrightsClientConfig.mineVoid() || MineTool.scan()) {
            return null;
        }
        if (WrightsClientState.supplyBound && WrightsClientState.supplyPos != null) {
            BlockPos chest = WrightsClientState.supplyPos;
            return Component.translatable("hud.wrights.mine_drops_chest", chest.getX(), chest.getY(), chest.getZ());
        }
        return Component.translatable("hud.wrights.mine_drops_inventory");
    }

    /** Seconds as m:ss. */
    static String clock(int seconds) {
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    private static Component taskLine() {
        if (WrightsClientState.portChestAim()) {
            return Component.translatable("hud.wrights.task_build_tool", Component.translatable("hud.wrights.tool_bind"));
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.CAPTURE
                || WrightsClientState.mode == WrightsClientState.Mode.BUILD) {
            return WrightsClientState.shiftTask();
        }
        if (MineTool.active()) {
            return Component.translatable("hud.wrights.task_mine_tool", Component.translatable(MineTool.styleKey()));
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.JOBS) {
            return Component.translatable("hud.wrights.task_jobs");
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.MANAGE) {
            return Component.translatable("hud.wrights.task_manage");
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.INFO) {
            return Component.translatable("hud.wrights.task_info");
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.LINK) {
            return Component.translatable("hud.wrights.task_link");
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.SAVING) {
            return Component.translatable("hud.wrights.task_saving");
        }
        return Component.translatable("hud.wrights.task_ready");
    }

    /** Ctrl+Shift held, or the main mode was just changed by scrolling. */
    private static boolean showMainModes(Minecraft minecraft) {
        return minecraft.player.isShiftKeyDown() && controlDown(minecraft)
                || WrightsClientState.mainPicker && WrightsClientState.styleHudTicks > 0;
    }

    /** Shift held in any main mode, or a tool was just changed by scrolling. */
    private static boolean showModes(Minecraft minecraft) {
        return minecraft.player.isShiftKeyDown() || WrightsClientState.styleHudTicks > 0;
    }

    private record ModeRow(Component label, int depth, boolean on, boolean enabled, Component locked) {
    }

    /**
     * The one Shift list: every main mode is always listed, and the one you are in opens to its
     * tools underneath (Build: Shape & Place, Blueprint, Exchange, Mirror; Mining: its styles).
     */
    private static void drawAllModes(GuiGraphics graphics, Minecraft minecraft) {
        Component title = Component.translatable("hud.wrights.main_modes");
        Component selected = Component.translatable("hud.wrights.mode_selected");
        int current = WrightsClientState.currentMainMode();
        List<ModeRow> rows = new java.util.ArrayList<>();
        for (int id : WrightsClientState.mainModeIds()) {
            boolean on = id == current;
            rows.add(new ModeRow(Component.translatable(mainModeKey(id)), 0, on, true, null));
            if (!on) {
                continue;
            }
            if (id == 0) {
                for (WrightsClientState.ShiftRow entry : WrightsClientState.shiftRows()) {
                    Component locked = !entry.enabled && entry.lockedKey != null ? Component.translatable(entry.lockedKey) : null;
                    rows.add(new ModeRow(Component.translatable(entry.labelKey), entry.depth + 1, entry.on, entry.enabled, locked));
                }
            } else if (id == 4) {
                // Two groups like Build: Dig and Ores. Only the group you are in shows its modes.
                int style = MineTool.style();
                boolean ores = MineTool.oreStyle(style);
                rows.add(new ModeRow(Component.translatable("hud.wrights.mine_group_dig"), 1, !ores, true, null));
                if (!ores) {
                    for (int dig : new int[] {MineTool.QUARRY, MineTool.TUNNEL, MineTool.STAIRS_DOWN, MineTool.STAIRS_UP}) {
                        rows.add(new ModeRow(Component.translatable(MineTool.styleKey(dig)), 2, style == dig, true, null));
                    }
                }
                String locked = MineTool.oresLockedKey();
                rows.add(new ModeRow(Component.translatable("hud.wrights.mine_group_ores"), 1, ores, locked == null,
                        locked == null ? null : Component.translatable(locked)));
                if (ores) {
                    for (int ore : new int[] {MineTool.SCAN, MineTool.MINE_ORES}) {
                        rows.add(new ModeRow(Component.translatable(MineTool.styleKey(ore)), 2, style == ore, true, null));
                    }
                }
            }
        }
        Component how;
        if (WrightsClientState.styleAnnounce && WrightsClientState.styleHudTicks > 0) {
            Component now = WrightsClientState.mainPicker
                    ? Component.translatable(mainModeKey(current))
                    : current == 4 ? Component.translatable(MineTool.styleKey()) : WrightsClientState.shiftAnnounce();
            how = Component.translatable("hud.wrights.mode_now", now);
        } else {
            how = Component.translatable("hud.wrights.modes_how");
        }
        // The crew line only matters where a right-click starts a job.
        Component crew = current == 0 || current == 4 ? buildModesCrewLine() : null;
        int width = 188;
        width = Math.max(width, minecraft.font.width(title) + 28);
        if (crew != null) {
            width = Math.max(width, minecraft.font.width(crew) + 28);
        }
        for (ModeRow entry : rows) {
            Component mark = entry.on() ? selected : entry.locked() == null ? Component.empty() : entry.locked();
            width = Math.max(width, minecraft.font.width(entry.label()) + minecraft.font.width(mark) + 40 + entry.depth() * 16);
        }
        int row = 18;
        int textWidth = width - 24;
        int footer = footerHeight(minecraft, how, textWidth);
        int headerH = crew != null ? 36 : 24;
        int height = headerH + row * Math.max(1, rows.size()) + footer;
        int x = HudAnchor.modeX(graphics.guiWidth(), width);
        int y = HudAnchor.modeY(graphics.guiHeight(), height);
        WrightsUi.hudPanel(graphics, x, y, width, height);
        graphics.drawString(minecraft.font, title, x + 12, y + 6, WrightsUi.TEXT, false);
        if (crew != null) {
            graphics.drawString(minecraft.font, crew, x + 12, y + 18, WrightsUi.MUTED, false);
        }
        int yRow = y + headerH;
        for (int i = 0; i < rows.size(); i++) {
            ModeRow entry = rows.get(i);
            // Shade the open mode's tools as one block under their main mode.
            if (entry.depth() > 0 && (i == 0 || rows.get(i - 1).depth() == 0)) {
                int end = i;
                while (end < rows.size() && rows.get(end).depth() > 0) {
                    end++;
                }
                graphics.fill(x + 14, yRow - 4, x + width - 10, yRow + row * (end - i) - 6, 0x55101822);
            }
            drawShiftRow(graphics, minecraft, x, yRow, width, entry.depth(), entry.on(), entry.enabled(),
                    entry.label(), selected, entry.locked());
            yRow += row;
        }
        int foot = WrightsClientState.styleAnnounce && WrightsClientState.styleHudTicks > 0 ? 0xFFF2C14E : WrightsUi.MUTED;
        drawFooter(graphics, minecraft, how, x + 12, y + height - footer + 4, textWidth, foot);
    }

    private static String mainModeKey(int id) {
        return switch (id) {
            case 1 -> "hud.wrights.main_jobs";
            case 2 -> "hud.wrights.main_info";
            case 3 -> "hud.wrights.main_link";
            case 4 -> "hud.wrights.main_mine";
            default -> "hud.wrights.main_build";
        };
    }

    /** Effective wrights a new job will ask for — always capped by server maxWrightsPerJob. */
    private static Component buildModesCrewLine() {
        int cap = WrightsConfig.maxWrightsPerJob();
        int count = WrightsClientConfig.droneCount();
        if (WrightsClientConfig.DRONE_MAX.get() || count >= cap) {
            return Component.translatable("hud.wrights.build_modes_crew_max", cap);
        }
        return Component.translatable("hud.wrights.build_modes_crew", count, cap);
    }

    private static int footerHeight(Minecraft minecraft, Component text, int width) {
        return 8 + Math.max(1, minecraft.font.split(text, width).size()) * 10;
    }

    private static void drawFooter(GuiGraphics graphics, Minecraft minecraft, Component text, int x, int y, int width, int color) {
        List<FormattedCharSequence> lines = minecraft.font.split(text, width);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(minecraft.font, lines.get(i), x, y + i * 10, color, false);
        }
    }

    /** Signed distance from the mirror anchor to the block under the crosshair. */
    private static Component mirrorOffset(Minecraft minecraft) {
        if (!WrightsClientState.mirrorToolActive() || minecraft.level == null || minecraft.player == null) {
            return null;
        }
        if (!WrightsClientConfig.mirrorPlaced(minecraft.level.dimension().location().toString())) {
            return null;
        }
        if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos anchor = WrightsClientConfig.mirrorAnchor();
        BlockPos at = hit.getBlockPos();
        return Component.translatable(
                "hud.wrights.mirror_offset",
                signed(at.getX() - anchor.getX()),
                signed(at.getY() - anchor.getY()),
                signed(at.getZ() - anchor.getZ()));
    }

    private static String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    /** Title line: kind + size/height so the HUD shows the current Shape setup. */
    private static Component shapeStatusLine() {
        Shapes.Kind kind = Shapes.Kind.byId(WrightsClientConfig.SHAPE_KIND.get());
        Component name = Component.translatable("menu.wrights.shape_kind_" + kind.name().toLowerCase());
        return Component.translatable("hud.wrights.tool_shape_detail", name, shapeDimText(kind));
    }

    /** Title line: form + size so Exchange shows Floor/Wall/Pillar and its length. */
    private static Component exchangeStatusLine() {
        Shapes.ExchangeForm form = WrightsClientConfig.exchangeForm();
        Component name = Component.translatable(form.langKey());
        return Component.translatable("hud.wrights.tool_exchange_detail", name, exchangeDimText(form));
    }

    /** Title line: Place form + Look / To me / Stairs status (Bridge is a Look form). */
    private static Component placeStatusLine() {
        Shapes.ExchangeForm form = WrightsClientConfig.exchangeForm();
        Component name = Component.translatable(form.langKey());
        Component aim = Component.translatable(placeAimKey());
        int style = WrightsClientConfig.placeStyle();
        int offset = WrightsClientConfig.placeBridgeOffset();
        int width = WrightsClientConfig.placeBridgeWidth();
        if (style == 0 || style == 1) {
            return Component.translatable(
                    "hud.wrights.tool_place_to_me_status",
                    name,
                    exchangeDimText(form),
                    aim,
                    width,
                    WrightsClientConfig.placeToMeHeight());
        }
        if (WrightsClientConfig.placeBridgeStyle()) {
            return Component.translatable(
                    "hud.wrights.tool_place_bridge_status",
                    name,
                    pathStateLabel(WrightsClientState.bridgeActive),
                    offset,
                    width);
        }
        if (WrightsClientConfig.placeStairsStyle()) {
            return Component.translatable(
                    "hud.wrights.tool_place_stairs_status",
                    Component.translatable(WrightsClientConfig.placeStairsUp()
                            ? "menu.wrights.place_stairs_up"
                            : "menu.wrights.place_stairs_down"),
                    offset,
                    width);
        }
        return Component.translatable("hud.wrights.tool_place_detail", name, exchangeDimText(form), aim);
    }

    /** Bridge ON in green; Bridge off in red. */
    private static Component pathStateLabel(boolean on) {
        String key = on ? "hud.wrights.place_bridge_state_on" : "hud.wrights.place_bridge_state_off";
        return Component.translatable(key).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private static String placeAimKey() {
        return switch (WrightsClientConfig.placeStyle()) {
            case 2 -> "menu.wrights.place_aim_bridge";
            case 3 -> "menu.wrights.place_aim_stairs";
            default -> "menu.wrights.place_aim_me";
        };
    }

    private static Component placeFooter() {
        int style = WrightsClientConfig.placeStyle();
        if (style == 0 || style == 1) {
            return Component.translatable("hud.wrights.place_me_explain");
        }
        if (WrightsClientConfig.placeStairsStyle()) {
            return Component.translatable("hud.wrights.place_stairs_explain",
                    Component.translatable(WrightsClientConfig.placeStairsUp()
                            ? "menu.wrights.place_stairs_up"
                            : "menu.wrights.place_stairs_down"));
        }
        if (WrightsClientConfig.placeBridgeStyle()) {
            return WrightsClientState.bridgeActive
                    ? Component.translatable(
                            "hud.wrights.place_bridge_ready",
                            Component.translatable("hud.wrights.place_bridge_state_on").withStyle(ChatFormatting.GREEN))
                    : Component.translatable(
                            "hud.wrights.place_bridge_explain",
                            Component.translatable("hud.wrights.place_bridge_state_off").withStyle(ChatFormatting.RED));
        }
        return Component.translatable("hud.wrights.place_look_explain");
    }

    /** Title line: Blocks/Blueprints plus copies or axis mix. */
    private static Component mirrorStatusLine() {
        Component mode = Component.translatable(
                WrightsClientConfig.mirrorBlocks() ? "menu.wrights.mirror_blocks" : "menu.wrights.mirror_blueprints");
        int axes = WrightsConfig.allowedAxes(WrightsClientConfig.MIRROR_AXES.get()) & 7;
        if (axes != 0) {
            return Component.translatable("hud.wrights.tool_mirror_axes", mode, mirrorAxesText(axes));
        }
        int copies = WrightsConfig.allowedPattern(WrightsClientConfig.MIRROR_PATTERN.get());
        Direction face = Direction.from3DDataValue(WrightsClientConfig.MIRROR_FACE.get());
        Component faceName = Component.translatable("menu.wrights.face." + face.getSerializedName());
        return Component.translatable("hud.wrights.tool_mirror_copies", mode, copies, faceName);
    }

    private static Component shapeDimText(Shapes.Kind kind) {
        int size = WrightsClientConfig.SHAPE_SIZE.get();
        int height = WrightsClientConfig.SHAPE_HEIGHT.get();
        int thickness = WrightsClientConfig.SHAPE_THICKNESS.get();
        if (kind.equalSidesOption() && WrightsClientConfig.shapeEqualSides()) {
            return Component.translatable("hud.wrights.dim_size", size);
        }
        return switch (kind) {
            case SQUARE -> Component.translatable("hud.wrights.dim_wh", size, height);
            case BOX -> Component.translatable("hud.wrights.dim_wdh", size, thickness, height);
            case RING -> Component.translatable("hud.wrights.dim_size_band_along", size, thickness, height);
            case CUBE, RECTANGLE, CIRCLE, SPHERE -> Component.translatable("hud.wrights.dim_size", size);
            default -> kind.usesHeight()
                    ? Component.translatable("hud.wrights.dim_size_height", size, height)
                    : Component.translatable("hud.wrights.dim_size", size);
        };
    }

    private static Component exchangeDimText(Shapes.ExchangeForm form) {
        if (form.line()) {
            int length = WrightsClientConfig.exchangeLineLength();
            return form == Shapes.ExchangeForm.PILLAR
                    ? Component.translatable("hud.wrights.dim_height", length)
                    : Component.translatable("hud.wrights.dim_length", length);
        }
        int size = WrightsClientConfig.SHAPE_SIZE.get();
        if (form.plate() && !WrightsClientConfig.exchangeEqualSides()) {
            return Component.translatable("hud.wrights.dim_wh", size, WrightsClientConfig.SHAPE_HEIGHT.get());
        }
        return Component.translatable("hud.wrights.dim_size", size);
    }

    private static Component mirrorAxesText(int axes) {
        StringBuilder bits = new StringBuilder();
        if ((axes & 1) != 0) {
            bits.append('X');
        }
        if ((axes & 2) != 0) {
            bits.append('Y');
        }
        if ((axes & 4) != 0) {
            bits.append('Z');
        }
        return Component.literal(bits.toString());
    }

    private static String mirrorFooter(Minecraft minecraft) {
        boolean placed = minecraft.level != null && WrightsClientConfig.mirrorPlaced(minecraft.level.dimension().location().toString());
        if (WrightsClientConfig.mirrorBlocks()) {
            return placed ? "hud.wrights.mirror_blocks_ready" : "hud.wrights.mirror_blocks_explain";
        }
        return placed ? "hud.wrights.mirror_blueprint_ready" : "hud.wrights.mirror_blueprint_explain";
    }

    private static String shapeFooter(Minecraft minecraft) {
        if (WrightsConfig.allowShapeAnchor() && WrightsClientConfig.SHAPE_USE_ANCHOR.get()) {
            boolean placed = minecraft.level != null && WrightsClientConfig.shapePlaced(minecraft.level.dimension().location().toString());
            return placed ? "hud.wrights.shape_anchor_ready" : "hud.wrights.shape_anchor_explain";
        }
        if (!WrightsClientConfig.SHAPE_LOOK_LOCK.get()) {
            return WrightsClientState.shapeLookSnapActive()
                    ? "hud.wrights.shape_look_snap_ready"
                    : "hud.wrights.shape_look_explain";
        }
        return WrightsClientState.shapeLookSnapActive()
                ? "hud.wrights.shape_look_locked"
                : "hud.wrights.shape_look_lock_explain";
    }

    /** Nested Shift row. Depth 0 is a main mode; deeper rows belong to the open branch. */
    private static void drawShiftRow(
            GuiGraphics graphics,
            Minecraft minecraft,
            int x,
            int y,
            int width,
            int depth,
            boolean on,
            boolean enabled,
            Component label,
            Component selected,
            Component locked) {
        int textX = x + 14 + depth * 16;
        if (depth > 0) {
            graphics.fill(x + 16 + (depth - 1) * 16, y + 3, textX - 4, y + 5, WrightsUi.COPPER_DIM);
        }
        if (on) {
            graphics.fill(textX - 6, y - 3, x + width - 8, y + 11, 0xA0C47A3A);
        }
        int color = on ? 0xFFFFFFFF : (enabled ? WrightsUi.MUTED : 0xFF5C6A74);
        graphics.drawString(minecraft.font, label, textX, y, color, false);
        Component mark = on ? selected : locked;
        if (mark != null) {
            int markWidth = minecraft.font.width(mark);
            graphics.drawString(minecraft.font, mark, x + width - markWidth - 14, y, on ? 0xFFFFFFFF : 0xFF5C6A74, false);
        }
    }


    private static Component supplyChoice(Minecraft minecraft) {
        BlockPos aim = SelectionRenderer.supplyTarget(minecraft);
        if (aim == null || minecraft.level == null) {
            if (WrightsClientState.supplyBound && WrightsClientState.supplyPos != null) {
                BlockPos bound = WrightsClientState.supplyPos;
                return Component.translatable("screen.wrights.supply_at", bound.getX(), bound.getY(), bound.getZ());
            }
            return Component.translatable("screen.wrights.supply_aim");
        }
        return minecraft.level.getBlockState(aim).getBlock().getName();
    }

    private static Component volumeLine() {
        return Component.translatable(
                "screen.wrights.volume",
                BoxEdits.span(WrightsClientState.cornerA, WrightsClientState.cornerB, 0),
                BoxEdits.span(WrightsClientState.cornerA, WrightsClientState.cornerB, 1),
                BoxEdits.span(WrightsClientState.cornerA, WrightsClientState.cornerB, 2),
                BoxEdits.volume(WrightsClientState.cornerA, WrightsClientState.cornerB),
                WrightsClientState.solidSelection());
    }

    private static void drawDockWait(GuiGraphics graphics, Minecraft minecraft) {
        int left = WrightsClientState.dockWaitRemaining;
        if (left <= 0) {
            return;
        }
        Component line = left == 1
                ? Component.translatable("hud.wrights.dock_wait_one")
                : Component.translatable("hud.wrights.dock_wait", left);
        int width = minecraft.font.width(line);
        int x = (minecraft.getWindow().getGuiScaledWidth() - width) / 2;
        int y = minecraft.getWindow().getGuiScaledHeight() / 2 - 12;
        graphics.fill(x - 8, y - 6, x + width + 8, y + 14, 0xAA060C14);
        graphics.drawString(minecraft.font, line, x, y, 0xFFE8DCC8, false);
    }

    /** Short white mid-screen line for no-op tips (nothing to exchange, already built, …). */
    private static void drawCenterTip(GuiGraphics graphics, Minecraft minecraft) {
        if (WrightsClientState.centerTip == null || WrightsClientState.centerTip.getString().isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now >= WrightsClientState.centerTipUntil) {
            WrightsClientState.centerTip = Component.empty();
            return;
        }
        long left = WrightsClientState.centerTipUntil - now;
        int alpha = left > 400L ? 0xFF : Math.max(0, (int) (0xFF * left / 400L));
        int color = (alpha << 24) | 0xFFFFFF;
        graphics.drawCenteredString(
                minecraft.font,
                WrightsClientState.centerTip,
                graphics.guiWidth() / 2,
                graphics.guiHeight() / 2 - 12,
                color);
    }

    private static void drawJobNotices(GuiGraphics graphics, Minecraft minecraft) {
        WrightsClientState.DockNotice dock = WrightsClientState.dockNotice;
        if (WrightsClientState.jobNotices.isEmpty() && dock == null) {
            return;
        }
        int headerH = 18;
        List<Component> dockLines = dockLines(dock);
        int dockHeight = dockLines.isEmpty() ? 0 : headerH + 8 + dockLines.size() * 11;
        int maxWidth = 0;
        int[] widths = new int[WrightsClientState.jobNotices.size()];
        int[] heights = new int[WrightsClientState.jobNotices.size()];
        for (int i = 0; i < WrightsClientState.jobNotices.size(); i++) {
            WrightsClientState.JobNotice notice = WrightsClientState.jobNotices.get(i);
            Component header = noticeHeader(notice);
            Component time = noticeTime(notice);
            int width = minecraft.font.width(header) + 30;
            if (hasName(notice)) {
                width = Math.max(width, minecraft.font.width(notice.name) + 18);
            }
            if (hasDetail(notice)) {
                width = Math.max(width, minecraft.font.width(notice.detail) + 18);
            }
            if (time != null) {
                width = Math.max(width, minecraft.font.width(time) + 18);
            }
            widths[i] = Math.min(280, width);
            heights[i] = noticeHeight(notice);
            maxWidth = Math.max(maxWidth, widths[i]);
        }
        int dockWidth = 0;
        if (!dockLines.isEmpty()) {
            Component header = Component.translatable("hud.wrights.dock_gone");
            dockWidth = minecraft.font.width(header) + 30;
            for (Component line : dockLines) {
                dockWidth = Math.max(dockWidth, minecraft.font.width(line) + 18);
            }
            dockWidth = Math.min(240, dockWidth);
            maxWidth = Math.max(maxWidth, dockWidth);
        }
        int cards = WrightsClientState.jobNotices.size() + (dockLines.isEmpty() ? 0 : 1);
        int total = dockHeight;
        for (int height : heights) {
            total += height;
        }
        total += Math.max(0, cards - 1) * 4;
        int stackX = HudAnchor.toastX(graphics.guiWidth(), maxWidth);
        int y = HudAnchor.toastY(graphics.guiHeight(), total);
        int spot = HudAnchor.toastSpot();
        for (int i = 0; i < WrightsClientState.jobNotices.size(); i++) {
            WrightsClientState.JobNotice notice = WrightsClientState.jobNotices.get(i);
            Component header = noticeHeader(notice);
            Component time = noticeTime(notice);
            List<Component> lines = new java.util.ArrayList<>();
            if (hasName(notice)) {
                lines.add(notice.name);
            }
            if (hasDetail(notice)) {
                lines.add(notice.detail);
            }
            if (time != null) {
                lines.add(time);
            }
            int width = widths[i];
            int x = toastX(spot, stackX, maxWidth, width);
            int alpha = notice.ticks > 20 ? 0xE0 : Math.max(0, 0xE0 * notice.ticks / 20);
            paintToast(graphics, minecraft, x, y, width, heights[i], headerH, alpha, header, lines);
            y += heights[i] + 4;
        }
        if (!dockLines.isEmpty()) {
            int x = toastX(spot, stackX, maxWidth, dockWidth);
            int alpha = dock.ticks > 20 ? 0xE0 : Math.max(0, 0xE0 * dock.ticks / 20);
            paintToast(graphics, minecraft, x, y, dockWidth, dockHeight, headerH, alpha,
                    Component.translatable("hud.wrights.dock_gone"), dockLines);
        }
    }

    private static List<Component> dockLines(WrightsClientState.DockNotice dock) {
        List<Component> lines = new java.util.ArrayList<>();
        if (dock == null) {
            return lines;
        }
        if (dock.docked > 0) {
            if (dock.port == null || dock.port.isBlank()) {
                lines.add(Component.translatable("hud.wrights.dock_toast_port", dock.docked, dock.dx, dock.dy, dock.dz));
            } else {
                lines.add(Component.translatable("hud.wrights.dock_toast_port_named", dock.docked,
                        Component.translatable("block.wrights.wrightport.named", dock.port), dock.dx, dock.dy, dock.dz));
            }
        }
        if (dock.digital > 0) {
            lines.add(Component.translatable("hud.wrights.dock_toast_digital", dock.digital, dock.sx, dock.sy, dock.sz));
        }
        if (dock.dropped > 0) {
            lines.add(Component.translatable("hud.wrights.dock_toast_ground", dock.dropped, dock.gx, dock.gy, dock.gz));
        }
        return lines;
    }

    private static void paintToast(GuiGraphics graphics, Minecraft minecraft, int x, int y, int width, int height, int headerH, int alpha, Component header, List<Component> lines) {
        int panel = (alpha << 24) | 0x101822;
        int toolbar = (alpha << 24) | 0x1C2A36;
        int copper = (alpha << 24) | (WrightsUi.COPPER & 0xFFFFFF);
        int edge = (alpha << 24) | 0x31404E;
        int border = (alpha << 24) | 0x3A4C5C;
        int text = (alpha << 24) | (WrightsUi.TEXT & 0xFFFFFF);
        int muted = (alpha << 24) | (WrightsUi.MUTED & 0xFFFFFF);
        graphics.fill(x, y, x + width, y + height, panel);
        WrightsUi.border(graphics, x, y, width, height, border);
        graphics.fill(x + 1, y + 1, x + width - 1, y + headerH, toolbar);
        graphics.fill(x + 1, y + 1, x + 3, y + headerH, copper);
        graphics.fill(x + 1, y + headerH - 1, x + width - 1, y + headerH, edge);
        drawInfoBubble(graphics, x + 8, y + 5, alpha);
        graphics.drawString(minecraft.font, header, x + 20, y + 5, text, false);
        int lineY = y + headerH + 5;
        for (Component line : lines) {
            graphics.drawString(minecraft.font, minecraft.font.plainSubstrByWidth(line.getString(), width - 16), x + 8, lineY, muted, false);
            lineY += 11;
        }
    }

    private static int toastX(int spot, int stackX, int maxWidth, int width) {
        if (spot == HudAnchor.RIGHT) {
            return stackX + maxWidth - width;
        }
        if (spot == HudAnchor.LEFT) {
            return stackX;
        }
        return stackX + (maxWidth - width) / 2;
    }

    static void drawSampleHint(GuiGraphics graphics, Minecraft minecraft, int x, int y, int width) {
        Component task = Component.translatable("hud.wrights.task_ready");
        Component line = Component.translatable("hud.wrights.task_ready_sub");
        graphics.fill(x, y, x + width, y + 14, 0xC0101822);
        graphics.fill(x, y, x + 2, y + 14, WrightsUi.COPPER);
        graphics.drawString(minecraft.font, task, x + 8, y + 3, WrightsUi.COPPER, false);
        graphics.fill(x, y + 18, x + width, y + 36, 0xC0101822);
        graphics.fill(x, y + 18, x + 2, y + 36, WrightsUi.COPPER);
        graphics.drawString(minecraft.font, line, x + 8, y + 22, WrightsUi.TEXT, false);
    }

    static int sampleHintWidth(Minecraft minecraft) {
        return Math.max(minecraft.font.width(Component.translatable("hud.wrights.task_ready")),
                minecraft.font.width(Component.translatable("hud.wrights.task_ready_sub"))) + 16;
    }

    static void drawSampleToast(GuiGraphics graphics, Minecraft minecraft, int x, int y, int width) {
        Component header = Component.translatable("hud.wrights.job_finished");
        Component name = Component.translatable("hud.wrights.tool_mirror").append(" - ").append(Component.translatable("hud.wrights.task_mine"));
        Component detail = Component.translatable("hud.wrights.done_mined", 4, 0);
        Component time = Component.translatable("hud.wrights.job_time", "12s");
        int height = sampleToastHeight();
        graphics.fill(x, y, x + width, y + height, 0xE0101822);
        WrightsUi.border(graphics, x, y, width, height, 0xFF3A4C5C);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 18, 0xE01C2A36);
        graphics.fill(x + 1, y + 1, x + 3, y + 18, WrightsUi.COPPER);
        graphics.drawString(minecraft.font, header, x + 8, y + 5, WrightsUi.TEXT, false);
        graphics.drawString(minecraft.font, name, x + 8, y + 23, WrightsUi.MUTED, false);
        graphics.drawString(minecraft.font, detail, x + 8, y + 34, WrightsUi.MUTED, false);
        graphics.drawString(minecraft.font, time, x + 8, y + 45, WrightsUi.MUTED, false);
    }

    static int sampleToastHeight() {
        return 18 + 5 + 11 * 3 + 4;
    }

    static int sampleToastWidth(Minecraft minecraft) {
        Component name = Component.translatable("hud.wrights.tool_mirror").append(" - ").append(Component.translatable("hud.wrights.task_mine"));
        Component detail = Component.translatable("hud.wrights.done_mined", 4, 0);
        return Math.min(280, Math.max(
                minecraft.font.width(Component.translatable("hud.wrights.job_finished")) + 30,
                Math.max(minecraft.font.width(name), Math.max(minecraft.font.width(detail),
                        minecraft.font.width(Component.translatable("hud.wrights.job_time", "12s")))) + 18));
    }

    static int sampleModeMenuWidth(Minecraft minecraft) {
        int width = Math.max(188, minecraft.font.width(Component.translatable("hud.wrights.build_modes")) + 28);
        width = Math.max(width, minecraft.font.width(buildModesCrewLine()) + 28);
        width = Math.max(width, minecraft.font.width(Component.translatable("hud.wrights.mode_blueprint")) + 28);
        return width;
    }

    static int sampleModeMenuHeight(Minecraft minecraft) {
        return 36 + 18 * 10 + 28;
    }

    static void drawSampleModeMenu(GuiGraphics graphics, Minecraft minecraft, int x, int y, int width, int height) {
        Component title = Component.translatable("hud.wrights.main_modes");
        Component crew = buildModesCrewLine();
        Component selected = Component.translatable("hud.wrights.mode_selected");
        Component how = Component.translatable("hud.wrights.modes_how");
        WrightsUi.hudPanel(graphics, x, y, width, height);
        graphics.drawString(minecraft.font, title, x + 12, y + 6, WrightsUi.TEXT, false);
        graphics.drawString(minecraft.font, crew, x + 12, y + 18, WrightsUi.MUTED, false);
        graphics.fill(x + 14, y + 50, x + width - 10, y + 36 + 18 * 6 - 6, 0x55101822);
        drawShiftRow(graphics, minecraft, x, y + 36, width, 0, true, true, Component.translatable("hud.wrights.main_build"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 54, width, 1, true, true, Component.translatable("hud.wrights.group_shape_place"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 72, width, 2, true, true, Component.translatable("hud.wrights.tool_shape"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 90, width, 1, false, true, Component.translatable("hud.wrights.mode_blueprint"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 108, width, 1, false, true, Component.translatable("hud.wrights.tool_exchange"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 126, width, 1, false, true, Component.translatable("hud.wrights.tool_mirror"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 144, width, 0, false, true, Component.translatable("hud.wrights.main_mine"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 162, width, 0, false, true, Component.translatable("hud.wrights.main_jobs"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 180, width, 0, false, true, Component.translatable("hud.wrights.main_info"), selected, null);
        drawShiftRow(graphics, minecraft, x, y + 198, width, 0, false, true, Component.translatable("hud.wrights.main_link"), selected, null);
        drawFooter(graphics, minecraft, how, x + 12, y + height - 20, width - 24, WrightsUi.MUTED);
    }
    private static boolean hasName(WrightsClientState.JobNotice notice) {
        return notice.name != null && !notice.name.getString().isEmpty();
    }

    private static boolean hasDetail(WrightsClientState.JobNotice notice) {
        return notice.detail != null && !notice.detail.getString().isEmpty();
    }

    private static Component noticeHeader(WrightsClientState.JobNotice notice) {
        if (notice.header != null && !notice.header.getString().isEmpty()) {
            return notice.header;
        }
        return Component.translatable("hud.wrights.job_finished");
    }

    private static int noticeHeight(WrightsClientState.JobNotice notice) {
        int lines = 0;
        if (hasName(notice)) {
            lines++;
        }
        if (hasDetail(notice)) {
            lines++;
        }
        if (noticeTime(notice) != null) {
            lines++;
        }
        return 18 + 5 + Math.max(0, lines) * 11 + 4;
    }

    /** Null when there is no time line ({@code seconds < 0}) or the job finished in under 2 seconds. */
    private static Component noticeTime(WrightsClientState.JobNotice notice) {
        if (notice.seconds < 2) {
            return null;
        }
        return Component.translatable("hud.wrights.job_time", duration(notice.seconds));
    }

    private static void drawInfoBubble(GuiGraphics graphics, int x, int y, int alpha) {
        int fill = (alpha << 24) | (WrightsUi.BLUE & 0xFFFFFF);
        int ink = (alpha << 24) | 0x101822;
        graphics.fill(x + 1, y, x + 7, y + 8, fill);
        graphics.fill(x, y + 1, x + 8, y + 7, fill);
        graphics.fill(x + 3, y + 1, x + 5, y + 3, ink);
        graphics.fill(x + 3, y + 4, x + 5, y + 7, ink);
    }

    private static String duration(int seconds) {
        int hours = seconds / 3600;
        int minutes = (seconds % 3600) / 60;
        int rest = seconds % 60;
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        if (minutes > 0) {
            return minutes + "m " + rest + "s";
        }
        return rest + "s";
    }
}
