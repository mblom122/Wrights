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
import com.wrights.platform.Ids;
import com.wrights.platform.client.Draw;

import net.minecraft.core.Direction;

@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class WrightsHud {
    private WrightsHud() {
    }

    /** Top and bottom of the panel over the hotbar as it was last drawn, or -1. */
    private static int panelTop = -1;
    private static int panelBottom = -1;
    private static int panelLeft;
    private static int panelRight;
    private static int heightBefore = -1;

    /** The game writes the name of what is taken in the hand where the tool of the controller stands, and in Storage mode the types. */
    @SubscribeEvent
    public static void onItemName(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.SELECTED_ITEM_NAME) && minecraft.player != null
                && (minecraft.player.getMainHandItem().getItem() instanceof com.wrights.item.ControllerItem || StorageTool.aimed(minecraft) != null)) {
            event.setCanceled(true);
        }
    }

    private static final java.lang.reflect.Field MESSAGE = net.neoforged.fml.util.ObfuscationReflectionHelper.findField(net.minecraft.client.gui.Gui.class, "overlayMessageString");
    private static final java.lang.reflect.Field MESSAGE_TIME = net.neoforged.fml.util.ObfuscationReflectionHelper.findField(net.minecraft.client.gui.Gui.class, "overlayMessageTime");
    /** Where the game's short message stands in this picture. */
    private static int[] spoken = {0, 0, 0, 0};

    private static int[] spoken(Minecraft minecraft, int width, int height) {
        try {
            if (MESSAGE_TIME.getInt(minecraft.gui) <= 0 || !(MESSAGE.get(minecraft.gui) instanceof Component text)) {
                return NOTHING;
            }
            int half = minecraft.font.width(text) / 2 + 2;
            int middle = height - Math.max(Math.max(minecraft.gui.leftHeight, minecraft.gui.rightHeight) + 9, 68);
            return new int[] {width / 2 - half, middle - 6, width / 2 + half, middle + 6};
        } catch (IllegalAccessException e) {
            return NOTHING;
        }
    }

    /** The game writes its short messages where that panel is. While the panel shows, they go right above it. */
    @SubscribeEvent
    public static void onMessage(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.OVERLAY_MESSAGE)) {
            Minecraft minecraft = Minecraft.getInstance();
            spoken = NOTHING;
            if (menuShown(minecraft)) {
                // The Shift menu covers that place, so it writes the message under its title.
                messageLayer = event.getLayer();
                messageTime = event.getPartialTick();
                event.setCanceled(true);
                return;
            }
            var gui = minecraft.gui;
            heightBefore = gui.leftHeight;
            gui.leftHeight = HudAnchor.messageHeight(event.getGuiGraphics().guiHeight(), Math.max(gui.leftHeight, gui.rightHeight), panelTop, panelBottom);
            spoken = spoken(minecraft, event.getGuiGraphics().guiWidth(), event.getGuiGraphics().guiHeight());
        }
    }

    @SubscribeEvent
    public static void afterMessage(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Post event) {
        if (heightBefore >= 0 && event.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.OVERLAY_MESSAGE)) {
            Minecraft.getInstance().gui.leftHeight = heightBefore;
            heightBefore = -1;
        }
    }

    @org.jetbrains.annotations.Nullable
    private static net.minecraft.client.gui.LayeredDraw.Layer messageLayer;
    private static net.minecraft.client.DeltaTracker messageTime;

    private static boolean menuShown(Minecraft minecraft) {
        return minecraft.player != null && !minecraft.options.hideGui && minecraft.screen == null
                && com.wrights.item.ControllerItem.isHeld(minecraft.player) && WrightsInput.HOLD_MENU.isOpen();
    }

    /** Draws the game's short message, when there is one, with its middle at a place on the canvas in use. */
    static void message(GuiGraphics graphics, float x, float y) {
        if (messageLayer == null) {
            return;
        }
        var gui = Minecraft.getInstance().gui;
        int before = gui.leftHeight;
        // With no bars under it the game writes 68 over the bottom.
        gui.leftHeight = 0;
        Draw.push(graphics);
        Draw.move(graphics, x - graphics.guiWidth() / 2, y - (graphics.guiHeight() - 68), 0F);
        messageLayer.render(graphics, messageTime);
        Draw.pop(graphics);
        gui.leftHeight = before;
    }

    /** What is drawn over the hotbar now, in GUI pixels, so that messages keep clear of it. */
    static void panel(int left, int top, int right, int bottom) {
        panelLeft = left;
        panelTop = top;
        panelRight = right;
        panelBottom = bottom;
    }

    private static final int[] NOTHING = {0, 0, 0, 0};
    /** Left, top, right and bottom of the words in the middle of the screen, now and in the picture before. */
    private static int[] middle = NOTHING;
    private static int[] middleBefore = NOTHING;
    /** The same for the messages about jobs and docks. */
    private static int[] messages = NOTHING;

    /** The same for the box beside the hotbar. */
    private static int[] mode = NOTHING;

    /** Where the mod's own words stand in this picture, so that nothing else is drawn on them. */
    static List<int[]> taken() {
        return List.of(middle, messages, mode, panelTop < 0 ? NOTHING : new int[] {panelLeft, panelTop, panelRight, panelBottom});
    }

    private static boolean meet(int[] box, int x, int y, int width, int height) {
        return x < box[2] && x + width > box[0] && y < box[3] && y + height > box[1];
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        // The help lines are listed after the messages, so the messages go by where they were in the picture before.
        int[] before = {panelLeft, panelTop, panelRight, panelBottom};
        panelTop = -1;
        panelBottom = -1;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        middleBefore = middle;
        middle = NOTHING;
        messages = NOTHING;
        mode = NOTHING;
        drawJobNotices(event.getGuiGraphics(), minecraft, before);
        LessonCard.draw(event.getGuiGraphics(), minecraft);
        drawCenterTip(event.getGuiGraphics(), minecraft);
        if (PortHud.drawHeld(event.getGuiGraphics(), minecraft) || minecraft.screen != null || !com.wrights.item.ControllerItem.isHeld(minecraft.player)) {
            return;
        }
        if (WrightsInput.HOLD_MENU.isOpen()) {
            HoldMenuHud.draw(event.getGuiGraphics(), WrightsInput.HOLD_MENU);
            messageLayer = null;
            return;
        }
        if (StorageHud.draw(event.getGuiGraphics(), minecraft)) {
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
            sub = ToolClicks.left();
        } else if (RouteAim.active()) {
            line = RouteAim.line();
            sub = RouteAim.done();
        } else if (WrightsClientState.mode == WrightsClientState.Mode.CAPTURE) {
            boolean box = WrightsClientState.captureStyle == WrightsClientState.CaptureStyle.BOX;
            boolean move = WrightsClientState.captureStyle == WrightsClientState.CaptureStyle.MOVE;
            // Each line says what the next click does, and what a left-click takes back.
            boolean quick = WrightsClientState.quickCopies();
            if (move && WrightsClientState.moveGrabbed && WrightsClientState.hasBox()) {
                line = volumeLine();
                sub = Component.translatable(quick ? "hud.wrights.move_drop" : "hud.wrights.move_sub");
                note = Component.translatable("hud.wrights.resize_side");
            } else if (move) {
                line = Component.translatable(WrightsClientState.hasBox() ? "hud.wrights.move_aim" : "hud.wrights.mode_move_need");
                sub = Component.translatable("hud.wrights.mode_how");
                if (WrightsClientState.hasBox()) {
                    note = Component.translatable("hud.wrights.resize_side");
                }
            } else if (box && WrightsClientState.boxDragging && WrightsClientState.hasBox()) {
                line = volumeLine();
                sub = Component.translatable(quick ? "hud.wrights.box_set" : "hud.wrights.box_sub");
            } else if (box && WrightsClientState.cornerA != null) {
                if (WrightsClientState.hasBox()) {
                    line = volumeLine();
                    sub = Component.translatable(quick ? "hud.wrights.copy_it" : "hud.wrights.shape_open");
                    note = Component.translatable("hud.wrights.resize_side");
                } else {
                    line = Component.translatable("hud.wrights.box_idle");
                    sub = Component.translatable("hud.wrights.mode_how");
                }
            } else if (WrightsClientState.cornerA == null) {
                line = Component.translatable("hud.wrights.capture");
            } else if (WrightsClientState.cornerB == null) {
                line = Component.translatable("hud.wrights.capture_second");
                sub = quick ? Component.translatable("hud.wrights.capture_undo") : null;
            } else {
                line = volumeLine();
                sub = Component.translatable(quick ? "hud.wrights.copy_it" : "hud.wrights.shape_open");
                note = Component.translatable("hud.wrights.resize_side");
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.SAVING) {
            line = WrightsClientState.quickCopies() ? Component.translatable("hud.wrights.copying")
                    : Component.translatable("hud.wrights.saving", WrightsClientState.name);
        } else if (WrightsClientState.mode == WrightsClientState.Mode.BUILD) {
            if (WrightsClientState.placeToolActive()) {
                line = placeStatusLine();
                sub = ToolClicks.hint();
                if (WrightsClientConfig.shapeMaterials().isEmpty()) {
                    note = materialNote();
                }
            } else if (WrightsClientState.exchangeToolActive()) {
                line = exchangeStatusLine();
                sub = ToolClicks.hint();
                if (WrightsClientConfig.shapeMaterials().isEmpty()) {
                    note = materialNote();
                }
            } else if (WrightsClientState.shapeToolActive()) {
                line = shapeStatusLine();
                sub = ToolClicks.hint();
                if (WrightsClientConfig.shapeMaterials().isEmpty()) {
                    note = materialNote();
                }
            } else if (WrightsClientState.mirrorToolActive()) {
                line = mirrorStatusLine();
                sub = ToolClicks.hint();
            } else if (WrightsClientState.bindSupply) {
                // Must run before buildId == null — Bind inventory does not need a blueprint.
                line = Component.translatable("hud.wrights.bind_explain");
                sub = supplyChoice(minecraft);
                note = ToolClicks.left();
            } else if (WrightsClientState.buildId == null) {
                line = Component.translatable("hud.wrights.pick_blueprint");
            } else if (WrightsClientState.copyInHand()) {
                line = WrightsClientState.copyUnsaved() ? Component.translatable("hud.wrights.copy_held", WrightsClientState.blockCount)
                        : Component.translatable("hud.wrights.build", WrightsClientState.buildName);
                sub = Component.translatable(WrightsClientState.pinned() ? "hud.wrights.copy_place_pinned" : "hud.wrights.copy_place");
                Component save = WrightsClientState.copyUnsaved() ? WrightsInput.pickKey() : null;
                note = save == null ? Component.translatable("hud.wrights.rotate_scroll") : Component.translatable("hud.wrights.copy_turn_save", save);
            } else {
                line = Component.translatable("hud.wrights.build", WrightsClientState.buildName);
                sub = Component.translatable(WrightsClientState.supplyBound ? "hud.wrights.build_chest" : "hud.wrights.build_inventory");
                if (WrightsClientState.pinned()) {
                    sub = ToolClicks.lines(sub, ToolClicks.left());
                }
                note = Component.translatable("hud.wrights.rotate_scroll");
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.MANAGE) {
            line = Component.translatable("hud.wrights.manage_explain");
        } else if (MineTool.active()) {
            if (MineTool.bindAim) {
                line = Component.translatable("hud.wrights.mine_bind_aim");
                sub = supplyChoice(minecraft);
                note = ToolClicks.left();
            } else {
                line = mineStatusLine();
                sub = mineDropsLine();
                // A side can be moved when both corners are there.
                boolean corners = HarvestZone.active();
                note = corners && HarvestZone.step() < 3 ? null : Component.translatable(switch (MineTool.style()) {
                    case MineTool.SCAN -> "hud.wrights.mine_scan_note";
                    case MineTool.LOOK -> "hud.wrights.mine_look_ore_note";
                    case MineTool.MINE_ORES -> OreMap.count() > 0 ? "hud.wrights.mine_ores_scroll" : "hud.wrights.mine_ores_scan";
                    case MineTool.HARVEST -> corners ? "hud.wrights.mine_harvest_side" : "hud.wrights.mine_harvest_scroll";
                    case MineTool.TUNNEL -> "hud.wrights.mine_dig_scroll";
                    case MineTool.STAIRS_DOWN, MineTool.STAIRS_UP -> "hud.wrights.mine_stairs_scroll";
                    default -> "hud.wrights.mine_quarry_scroll";
                });
                Component clicks = ToolClicks.hint();
                if (clicks != null) {
                    // A short right-click has room for the scroll beside it. With a left-click each has its own line.
                    note = note == null ? clicks : ToolClicks.left() != null ? ToolClicks.lines(clicks, note) : Component.translatable("hud.wrights.two_clicks", clicks, note);
                }
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.INFO) {
            look = InfoLook.describe(minecraft);
            if (look.isEmpty()) {
                line = Component.translatable("hud.wrights.info_explain");
            } else {
                offset = null;
            }
        } else if (CarryTool.active()) {
            CarryTool.Aim aim = CarryTool.aim();
            if (aim == null) {
                line = Component.translatable(CarryTool.carrying() ? "hud.wrights.carry_drop_explain" : "hud.wrights.carry_explain");
            } else if (aim.refusal() != null) {
                line = aim.refusal().copy().withStyle(ChatFormatting.RED);
            } else {
                line = Component.translatable(CarryTool.carrying() ? "hud.wrights.carry_drop_here" : "hud.wrights.carry_lift",
                        CarryTool.carrying() ? CarryTool.name() : aim.state().getBlock().getName());
            }
            if (CarryTool.carrying()) {
                note = Component.translatable("hud.wrights.rotate_scroll");
            }
        } else if (WrightsClientState.mode == WrightsClientState.Mode.LINK) {
            if (ToolClicks.beam()) {
                line = Component.translatable("hud.wrights.two_clicks", Component.translatable("hud.wrights.link_beam"), ToolClicks.left());
            } else {
                line = Component.translatable("hud.wrights.link_explain");
                sub = Component.translatable("hud.wrights.link_targets");
            }
            Component clear = WrightsInput.materialKey();
            note = clear == null ? null : Component.translatable("hud.wrights.link_clear", clear);
        } else if (StorageTool.active()) {
            line = Component.translatable("hud.wrights.storage_explain");
            sub = Component.translatable("hud.wrights.storage_filter_hint");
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
            }
        }
        net.minecraft.core.BlockPos resting = ControllerAim.resting();
        if (resting != null) {
            // The tool does nothing on this block, so its own lines would be wrong.
            line = ControllerAim.why(minecraft.level, resting);
            sub = null;
            note = null;
        }
        String away = ControllerAim.menuAway(minecraft.player.isShiftKeyDown(), WrightsInput.overBlockOfItsOwn(minecraft), ControllerAim.choosing(),
                net.minecraft.client.gui.screens.Screen.hasControlDown());
        if (away != null) {
            line = Component.translatable(away);
            look = List.of();
            sub = null;
            note = null;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int taskWidth = minecraft.font.width(task) + 16;
        // Every line of help with its colour. A long one goes on below, so nothing is cut on a small screen.
        List<FormattedCharSequence> help = new java.util.ArrayList<>();
        List<Integer> colors = new java.util.ArrayList<>();
        int room = HudAnchor.lineWidth(graphics.guiWidth());
        if (!look.isEmpty()) {
            for (int i = 0; i < look.size(); i++) {
                addHelp(minecraft, help, colors, look.get(i), i == 0 ? HoloStyle.TEXT : HoloStyle.MUTED, room);
            }
        } else if (line != null) {
            addHelp(minecraft, help, colors, line, HoloStyle.TEXT, room);
            addHelp(minecraft, help, colors, sub, HoloStyle.MUTED, room);
            // Hide the one-line Ctrl tip while the full Ctrl hold panel is open.
            addHelp(minecraft, help, colors, showCtrlHelp(minecraft) ? null : note, HoloStyle.NOTE, room);
            addHelp(minecraft, help, colors, offset, WrightsUi.TEAL, room);
        }
        int detailWidth = help.isEmpty() ? 0 : help.stream().mapToInt(minecraft.font::width).max().getAsInt() + 16;
        int detailHeight = help.isEmpty() ? 0 : 6 + help.size() * 12;
        // Mode title + timed help use Options → Move messages (default: Bottom = above hotbar / hearts).
        int taskH = 14;
        int stackWidth = Math.max(taskWidth, Math.max(detailWidth, 1));
        int stackHeight = taskH + (detailHeight == 0 ? 0 : 4 + detailHeight);
        int stackX = HudAnchor.hintX(graphics.guiWidth(), stackWidth);
        int stackY = HudAnchor.overBars(stackX, HudAnchor.hintY(graphics.guiHeight(), stackHeight), stackWidth, stackHeight, graphics.guiWidth(), graphics.guiHeight());
        int center = stackX + stackWidth / 2;
        int taskX = center - taskWidth / 2;
        // Near the bottom (default), keep the mode title closest to the hotbar and stack help above.
        boolean helpAbove = detailHeight > 0 && (HudAnchor.hintSpot() == HudAnchor.BOTTOM
                || stackY + stackHeight / 2 > graphics.guiHeight() / 2);
        int taskY = helpAbove ? stackY + detailHeight + 4 : stackY;
        int detailTop = helpAbove ? stackY : stackY + taskH + 4;
        panelTop = stackY;
        panelBottom = stackY + stackHeight;
        panelLeft = center - stackWidth / 2;
        panelRight = panelLeft + stackWidth;
        WrightsUi.hudPanel(graphics, taskX, taskY, taskWidth, taskH);
        Draw.text(graphics, minecraft.font, task, taskX + 8, taskY + 3, HoloStyle.CYAN, false);
        if (line == null && look.isEmpty() && !showChange(minecraft) && !showCtrlHelp(minecraft) && !keyHintsShown()) {
            return;
        }
        if (!help.isEmpty()) {
            int x = center - detailWidth / 2;
            WrightsUi.hudPanel(graphics, x, detailTop, detailWidth, detailHeight, HoloStyle.EDGE, 1F);
            for (int i = 0; i < help.size(); i++) {
                Draw.text(graphics, minecraft.font, help.get(i), x + 8, detailTop + 4 + i * 12, colors.get(i), false);
            }
        }
        if (WrightsClientState.placeToolActive() && WrightsClientConfig.placePathStyle()) {
            drawPathModeBanner(graphics, minecraft);
        } else if (MineTool.active() && MineTool.dig()) {
            drawStateBanner(graphics, minecraft, MineTool.digActive,
                    MineTool.digActive ? "hud.wrights.mine_dig_banner_on" : "hud.wrights.mine_dig_banner_off");
        }
        if (!showCtrlHelp(minecraft) && !showChange(minecraft)) {
            drawMissingSetupBanner(graphics, minecraft);
        }
        // Boxes beside the hotbar keep clear of the mode title and its help lines.
        int[] avoid = {taskX, taskY, taskX + taskWidth, taskY + taskH};
        if (!help.isEmpty()) {
            avoid = new int[] {Math.min(taskX, center - detailWidth / 2), stackY,
                    Math.max(taskX + taskWidth, center - detailWidth / 2 + detailWidth), stackY + stackHeight};
        }
        if (showChange(minecraft)) {
            drawChange(graphics, minecraft, avoid);
        } else if (showCtrlHelp(minecraft)) {
            drawCtrlHelp(graphics, minecraft, avoid);
        } else if (keyHintsShown()) {
            int[] bar = hotbar(graphics, minecraft);
            drawKeyHints(graphics, minecraft, new int[] {Math.min(avoid[0], bar[0]), avoid[1], Math.max(avoid[2], bar[1]), graphics.guiHeight()});
        }
    }

    /** The hotbar, and the slot beside it while something is in the other hand. */
    private static int[] hotbar(GuiGraphics graphics, Minecraft minecraft) {
        boolean slot = !minecraft.player.getOffhandItem().isEmpty();
        boolean left = minecraft.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        return HudAnchor.hotbar(graphics.guiWidth(), slot && left, slot && !left);
    }

    /** How to set a material, or null when the pick key does not do it now. */
    private static Component materialNote() {
        Component key = WrightsInput.materialKey();
        return key == null ? null : Component.translatable("hud.wrights.shape_pick_material", key);
    }

    /** A row for the pick key, as it is bound. None when it does nothing. */
    private static void pickRow(List<Component[]> rows, Component key, String does) {
        if (key != null) {
            rows.add(new Component[] {key, Component.translatable(does)});
        }
    }

    /** Nothing is added for a line that is not there. */
    private static void addHelp(Minecraft minecraft, List<FormattedCharSequence> help, List<Integer> colors, Component text, int color, int room) {
        if (text != null) {
            for (FormattedCharSequence row : minecraft.font.split(text, room)) {
                help.add(row);
                colors.add(color);
            }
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
        return WrightsClientConfig.KEY_HINTS.get() && keyHintTicks > 0 && !LessonCard.shown(Minecraft.getInstance());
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
        boolean build = WrightsClientState.mode == WrightsClientState.Mode.CAPTURE
                || WrightsClientState.mode == WrightsClientState.Mode.BUILD;
        keyRow(rows, "hud.wrights.keys_shift", "hud.wrights.keys_shift_do");
        if (!WrightsInput.UNDO.isUnbound()) {
            UndoHistory history = UndoHistory.from(WrightsClientState.jobs);
            if (history.next() != null) {
                rows.add(new Component[] {WrightsInput.UNDO.getTranslatedKeyMessage(), history.label(minecraft.font)});
            }
        }
        keyRow(rows, "hud.wrights.keys_shift_scroll", "hud.wrights.keys_shift_scroll_do");
        keyRow(rows, "hud.wrights.keys_ctrl_shift", "hud.wrights.keys_ctrl_shift_do");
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
            pickRow(rows, WrightsInput.materialKey(), "hud.wrights.keys_pick_do");
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.LINK) {
            pickRow(rows, WrightsInput.materialKey(), "hud.wrights.keys_pick_unlink");
        }
        if (ToolClicks.back() != ToolClicks.Back.NONE) {
            keyRow(rows, "hud.wrights.keys_attack", "hud.wrights.keys_attack_back");
        }
        if (WrightsClientState.copyUnsaved()) {
            pickRow(rows, WrightsInput.pickKey(), "hud.wrights.keys_pick_save");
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
                scale = HudAnchor.besideMiddle(graphics.guiWidth(), width);
                x = leftSide ? 2 : graphics.guiWidth() - 2 - Math.round(width * scale);
                y = Math.max(2, avoid[1] - 4 - Math.round(height * scale));
            }
        }
        if (meet(middleBefore, x, y, Math.round(width * scale), Math.round(height * scale))) {
            // A small window: over the words in the middle.
            y = Math.max(2, middleBefore[1] - 4 - Math.round(height * scale));
        }
        if (meet(spoken, x, y, Math.round(width * scale), Math.round(height * scale))) {
            y = Math.max(2, spoken[1] - 2 - Math.round(height * scale));
        }
        mode = new int[] {x, y, x + Math.round(width * scale), y + Math.round(height * scale)};
        float fade = Math.min(1.0F, keyHintTicks / (float) KEY_HINT_FADE);
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        WrightsUi.hudPanel(graphics, 0, 0, width, height, HoloStyle.EDGE, fade);
        Draw.text(graphics, minecraft.font, title, 10, 5, faded(HoloStyle.TEXT, fade), false);
        int rowY = 18;
        for (Component[] row : rows) {
            Draw.text(graphics, minecraft.font, row[0], 10, rowY, faded(HoloStyle.NOTE, fade), false);
            Draw.text(graphics, minecraft.font, row[1], 20 + keyWidth, rowY, faded(HoloStyle.TEXT, fade), false);
            rowY += 11;
        }
        Draw.text(graphics, minecraft.font, off, 10, height - 11, faded(HoloStyle.MUTED, fade), false);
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
        int color = on ? MenuParts.GOOD : MenuParts.BAD;
        int width = minecraft.font.width(label) + 20;
        int height = 16;
        int x = (graphics.guiWidth() - width) / 2;
        int y = graphics.guiHeight() / 2 - 36;
        WrightsUi.hudPanel(graphics, x, y, width, height, color, 1F);
        Draw.centered(graphics, minecraft.font, label, graphics.guiWidth() / 2, y + 4, color);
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
        int color = HoloStyle.NOTE;
        int width = minecraft.font.width(title) + 20;
        for (Component line : lines) {
            width = Math.max(width, minecraft.font.width(line) + 20);
        }
        int height = 10 + (1 + lines.size()) * 12;
        int x = (graphics.guiWidth() - width) / 2;
        int y = graphics.guiHeight() / 2 - 28;
        middle = new int[] {x, y, x + width, y + height};
        WrightsUi.hudPanel(graphics, x, y, width, height, color, 1F);
        int textY = y + 6;
        Draw.centered(graphics, minecraft.font, title, graphics.guiWidth() / 2, textY, color);
        textY += 12;
        for (Component line : lines) {
            Draw.centered(graphics, minecraft.font, line, graphics.guiWidth() / 2, textY, HoloStyle.TEXT);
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
                    && !WrightsClientConfig.shapePlaced(Ids.of(minecraft.level.dimension()).toString())) {
                missing.add(Component.translatable("hud.wrights.need_shape_anchor"));
            }
            return missing;
        }
        if (WrightsClientState.mirrorToolActive()) {
            if (minecraft.level == null
                    || !WrightsClientConfig.mirrorPlaced(Ids.of(minecraft.level.dimension()).toString())) {
                missing.add(Component.translatable("hud.wrights.need_mirror_anchor"));
            } else if (!WrightsClientConfig.mirrorBlocks() && WrightsClientState.buildId == null) {
                missing.add(Component.translatable("hud.wrights.need_blueprint"));
            }
            return missing;
        }
        if (!WrightsClientState.bindSupply && !WrightsClientState.portChestAim() && WrightsClientState.buildId == null) {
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
        if (CarryTool.active() && CarryTool.carrying()) {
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

    private static void drawCtrlHelp(GuiGraphics graphics, Minecraft minecraft, int[] avoid) {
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
                    : CarryTool.active() ? "hud.wrights.ctrl_rotate_carry_tip"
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
        int[] at = HudAnchor.modeBox(graphics.guiWidth(), graphics.guiHeight(), width, height, avoid, hotbar(graphics, minecraft));
        int x = at[0];
        int y = at[1];
        mode = new int[] {x, y, x + width, y + height};
        WrightsUi.hudPanel(graphics, x, y, width, height);
        Draw.text(graphics, minecraft.font, title, x + 12, y + 8, HoloStyle.TEXT, false);
        WrightsUi.choice(graphics, x + 8, y + 20, width - 16, 16, true, false);
        Draw.text(graphics, minecraft.font, up, x + 14, y + 24, HoloStyle.TEXT, false);
        Draw.text(graphics, minecraft.font, down, x + 14, y + 42, HoloStyle.MUTED, false);
        Draw.text(graphics, minecraft.font, tip, x + 12, y + 62, HoloStyle.NOTE, false);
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
        if (WrightsClientState.mode == WrightsClientState.Mode.LINK
                || WrightsClientState.mode == WrightsClientState.Mode.INFO) {
            return line != null;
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
            return line != null;
        }
        // Two corners always says which corner the next click sets.
        if (WrightsClientState.mode == WrightsClientState.Mode.CAPTURE
                && (WrightsClientState.hasBox() || WrightsClientState.captureStyle == WrightsClientState.CaptureStyle.CORNERS)) {
            return line != null;
        }
        if (CarryTool.active()) {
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
                Component ore = vein.get(0).name();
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
            int cost = com.wrights.blueprint.OreScan.cost(minecraft.player);
            return Component.translatable("hud.wrights.mine_scan_ready", com.wrights.energy.PortEnergy.fe(cost), MineTool.scanReach());
        }
        if (MineTool.stairs()) {
            return Component.translatable(
                    MineTool.style() == MineTool.STAIRS_UP ? "hud.wrights.mine_stairs_up_status" : "hud.wrights.mine_stairs_down_status",
                    WrightsClientConfig.stairsSteps(),
                    WrightsClientConfig.stairsWidth(),
                    WrightsClientConfig.stairsHeight());
        }
        if (MineTool.style() == MineTool.LOOK) {
            return Component.translatable("hud.wrights.mine_look_ore_status");
        }
        if (MineTool.style() == MineTool.HARVEST) {
            return HarvestZone.active() ? HarvestZone.status(Minecraft.getInstance().level)
                    : Component.translatable("hud.wrights.mine_harvest_area", Component.translatable("hud.wrights.mine_harvest"), ToolViews.around(WrightsClientConfig.harvestReach()));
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
        if (WrightsClientConfig.mineVoid() && MineTool.style() != MineTool.HARVEST || MineTool.finds(MineTool.style())) {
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

    /** What the controller does now, with the names of the menu. */
    private static Component taskLine() {
        if (RouteAim.active()) {
            return Component.translatable("hud.wrights.task_route");
        }
        if (WrightsClientState.portChestAim() || WrightsClientState.bindSupply && WrightsClientState.mode == WrightsClientState.Mode.BUILD) {
            return Component.translatable("hud.wrights.tool_bind");
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.MANAGE) {
            return Component.translatable("hud.wrights.task_manage");
        }
        if (WrightsClientState.mode == WrightsClientState.Mode.SAVING) {
            return Component.translatable("hud.wrights.task_saving");
        }
        Component tool = HoldMenuTree.name();
        return tool.getSiblings().isEmpty() ? Component.translatable("hud.wrights.task_ready") : tool;
    }

    /** The mode was just changed from a menu or with Ctrl+Shift+scroll. */
    private static boolean showChange(Minecraft minecraft) {
        return WrightsClientState.styleAnnounce && WrightsClientState.styleHudTicks > 0 && !minecraft.player.isShiftKeyDown();
    }

    /** One line that says which mode the controller is on now. */
    private static void drawChange(GuiGraphics graphics, Minecraft minecraft, int[] avoid) {
        Component text = Component.translatable("hud.wrights.mode_now", taskLine());
        int width = minecraft.font.width(text) + 24;
        int height = 22;
        int[] at = HudAnchor.modeBox(graphics.guiWidth(), graphics.guiHeight(), width, height, avoid, hotbar(graphics, minecraft));
        int x = at[0];
        int y = at[1];
        mode = new int[] {x, y, x + width, y + height};
        WrightsUi.hudPanel(graphics, x, y, width, height);
        Draw.text(graphics, minecraft.font, text, x + 12, y + 7, HoloStyle.NOTE, false);
    }

    /** Effective wrights a new job will ask for — always capped by server maxWrightsPerJob. */
    static Component buildModesCrewLine() {
        int cap = WrightsConfig.maxWrightsPerJob();
        int count = WrightsClientConfig.droneCount();
        if (WrightsClientConfig.DRONE_MAX.get() || count >= cap) {
            return Component.translatable("hud.wrights.build_modes_crew_max", cap);
        }
        return Component.translatable("hud.wrights.build_modes_crew", count, cap);
    }

    private static void drawFooter(GuiGraphics graphics, Minecraft minecraft, Component text, int x, int y, int width, int color) {
        List<FormattedCharSequence> lines = minecraft.font.split(text, width);
        for (int i = 0; i < lines.size(); i++) {
            Draw.text(graphics, minecraft.font, lines.get(i), x, y + i * 10, color, false);
        }
    }

    /** Signed distance from the mirror anchor to the block under the crosshair. */
    private static Component mirrorOffset(Minecraft minecraft) {
        if (!WrightsClientState.mirrorToolActive() || minecraft.level == null || minecraft.player == null) {
            return null;
        }
        if (!WrightsClientConfig.mirrorPlaced(Ids.of(minecraft.level.dimension()).toString())) {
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
            graphics.fill(x + 16 + (depth - 1) * 16, y + 3, textX - 4, y + 5, HoloStyle.EDGE);
        }
        if (on) {
            WrightsUi.choice(graphics, textX - 6, y - 3, x + width - 2 - textX, 14, true, false);
        }
        int color = on ? HoloStyle.TEXT : (enabled ? HoloStyle.MUTED : HoloStyle.OFF_TEXT);
        Draw.text(graphics, minecraft.font, label, textX, y, color, false);
        Component mark = on ? selected : locked;
        if (mark != null) {
            int markWidth = minecraft.font.width(mark);
            Draw.text(graphics, minecraft.font, mark, x + width - markWidth - 14, y, on ? HoloStyle.TEXT : HoloStyle.OFF_TEXT, false);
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
        int width = minecraft.font.width(WrightsClientState.centerTip) + 12;
        int x = (graphics.guiWidth() - width) / 2;
        int y = graphics.guiHeight() / 2 - 17;
        middle = new int[] {x, y, x + width, y + 18};
        if (meet(messages, x, y, width, 18)) {
            // No room for the messages beside it: a box of its own keeps it readable.
            graphics.fill(x + 4, y + 1, x + width - 4, y + 17, (alpha << 24) | 0x080B14);
            WrightsUi.hudPanel(graphics, x, y, width, 18, HoloStyle.EDGE, alpha / 255F);
        }
        Draw.centered(graphics, 
                minecraft.font,
                WrightsClientState.centerTip,
                graphics.guiWidth() / 2,
                graphics.guiHeight() / 2 - 12,
                color);
    }

    private static void drawJobNotices(GuiGraphics graphics, Minecraft minecraft, int[] help) {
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
            widths[i] = Math.min(widest(graphics, 280), width);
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
            dockWidth = Math.min(widest(graphics, 240), dockWidth);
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
        if (meet(middleBefore, stackX, y, maxWidth, total)) {
            y = HudAnchor.apart(y, total, graphics.guiHeight(), middleBefore[1], middleBefore[3]);
        }
        if (stackX < help[2] && stackX + maxWidth > help[0]) {
            y = HudAnchor.apart(y, total, graphics.guiHeight(), help[1], help[3]);
        }
        messages = new int[] {stackX, y, stackX + maxWidth, y + total};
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
            float fade = Math.clamp(notice.ticks / 20F, 0F, 1F);
            paintToast(graphics, minecraft, x, y, width, heights[i], headerH, fade, header, lines);
            y += heights[i] + 4;
        }
        if (!dockLines.isEmpty()) {
            int x = toastX(spot, stackX, maxWidth, dockWidth);
            float fade = Math.clamp(dock.ticks / 20F, 0F, 1F);
            paintToast(graphics, minecraft, x, y, dockWidth, dockHeight, headerH, fade,
                    Component.translatable("hud.wrights.dock_gone"), dockLines);
        }
    }

    private static boolean atSide() {
        return HudAnchor.toastSpot() == HudAnchor.LEFT || HudAnchor.toastSpot() == HudAnchor.RIGHT;
    }

    private static int widest(GuiGraphics graphics, int most) {
        return atSide() ? HudAnchor.messageWidth(graphics.guiWidth(), most) : most;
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

    private static void paintToast(GuiGraphics graphics, Minecraft minecraft, int x, int y, int width, int height, int headerH, float fade, Component header, List<Component> lines) {
        toastFrame(graphics, x, y, width, height, headerH, fade);
        drawInfoBubble(graphics, x + 8, y + 5, fade);
        HoloDraw draw = new HoloDraw(graphics);
        draw.fade = fade;
        draw.text(header, x + 20, y + 5, width - 28, 1F, HoloStyle.TEXT);
        int lineY = y + headerH + 5;
        for (Component line : lines) {
            draw.text(line, x + 8, lineY, width - 16, 1F, HoloStyle.MUTED);
            lineY += 11;
        }
    }

    /** The box of a message, with a line under its heading. */
    private static void toastFrame(GuiGraphics graphics, int x, int y, int width, int height, int headerH, float fade) {
        WrightsUi.hudPanel(graphics, x, y, width, height, HoloStyle.CYAN, fade);
        graphics.fill(x + 1, y + headerH - 1, x + width - 1, y + headerH, HoloDraw.alpha(HoloStyle.CYAN, 0.5F * fade));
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
        WrightsUi.hudPanel(graphics, x, y, width, 14);
        Draw.text(graphics, minecraft.font, task, x + 8, y + 3, HoloStyle.CYAN, false);
        WrightsUi.hudPanel(graphics, x, y + 18, width, 18, HoloStyle.EDGE, 1F);
        Draw.text(graphics, minecraft.font, line, x + 8, y + 22, HoloStyle.TEXT, false);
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
        toastFrame(graphics, x, y, width, height, 18, 1F);
        Draw.text(graphics, minecraft.font, header, x + 8, y + 5, HoloStyle.TEXT, false);
        Draw.text(graphics, minecraft.font, name, x + 8, y + 23, HoloStyle.MUTED, false);
        Draw.text(graphics, minecraft.font, detail, x + 8, y + 34, HoloStyle.MUTED, false);
        Draw.text(graphics, minecraft.font, time, x + 8, y + 45, HoloStyle.MUTED, false);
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
        return width;
    }

    /** Every entry of the Shift menu in its order: the group it is in, or null, and the entry. Only Build is shown open. */
    private static List<HoldMenu.Entry[]> sampleModes() {
        List<HoldMenu.Entry[]> rows = new ArrayList<>();
        for (HoldMenu.Entry group : HoldMenuTree.build()) {
            rows.add(new HoldMenu.Entry[] {null, group});
            if (group.id().equals("build")) {
                group.children().forEach(entry -> rows.add(new HoldMenu.Entry[] {group, entry}));
            }
        }
        return rows;
    }

    static int sampleModeMenuHeight(Minecraft minecraft) {
        return 36 + 18 * sampleModes().size() + 28;
    }

    static void drawSampleModeMenu(GuiGraphics graphics, Minecraft minecraft, int x, int y, int width, int height) {
        Component title = Component.translatable("hud.wrights.main_modes");
        Component crew = buildModesCrewLine();
        Component selected = Component.translatable("hud.wrights.mode_selected");
        Component how = Component.translatable("hud.wrights.modes_how");
        WrightsUi.hudPanel(graphics, x, y, width, height);
        Draw.text(graphics, minecraft.font, title, x + 12, y + 6, HoloStyle.TEXT, false);
        Draw.text(graphics, minecraft.font, crew, x + 12, y + 18, HoloStyle.MUTED, false);
        int row = y + 36;
        for (HoldMenu.Entry[] entry : sampleModes()) {
            boolean inside = entry[0] != null;
            drawShiftRow(graphics, minecraft, x, row, width, inside ? 1 : 0, false, !entry[1].locked(), Component.translatable(entry[1].labelKey()), selected, null);
            row += 18;
        }
        drawFooter(graphics, minecraft, how, x + 12, y + height - 20, width - 24, HoloStyle.MUTED);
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

    private static void drawInfoBubble(GuiGraphics graphics, int x, int y, float fade) {
        int fill = HoloDraw.alpha(HoloStyle.CYAN, fade);
        int ink = HoloDraw.alpha(HoloStyle.DARK_TEXT, fade);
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
