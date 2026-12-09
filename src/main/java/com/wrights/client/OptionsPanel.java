package com.wrights.client;

import com.wrights.network.BlueprintPayloads;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;

/** The Options page: colours, sliders, offsets and message settings, grouped into folding sections. */
final class OptionsPanel {
    private static final String FOLD_HOLOGRAM = "options.hologram";
    private static final String FOLD_BUILDING = "options.building";
    private static final String FOLD_SUPPLY = "options.supply";
    private static final String FOLD_MESSAGES = "options.messages";
    /** Y used for controls that belong to a closed fold, so clicks and EditBoxes miss them. */
    private static final int HIDDEN = -10000;

    private final WrightsMenuScreen s;

    OptionsPanel(WrightsMenuScreen s) {
        this.s = s;
    }

    private int swatchX;
    private int optionViewX;
    private int optionViewW;
    private int hologramHeadY;
    private int buildHeadY;
    private int supplyHeadY;
    private int messageHeadY;
    private int optionPreviewX;
    private int optionPreviewY;
    private int optionPlaceY;
    private int optionOffsetY;
    private int optionShapeAirY;
    private int introAgainY = HIDDEN;
    private int keyHintsY = HIDDEN;
    private int keyHintsX;
    private int keyHintsW;
    private int introAgainX;
    private int introAgainW;
    private Component optionTip;
    private final List<FoldHit> foldHits = new ArrayList<>();

    private record FoldHit(int x, int y, int w, String id) {
    }

    private int optionY(int local) {
        return s.optionViewY + local - s.optionScroll;
    }

    void layoutOptions() {
        optionViewX = s.listX - 2;
        s.optionViewY = s.panelY + 38;
        optionViewW = s.panelX + s.panelW - 16 - optionViewX;
        s.optionViewH = s.panelH - 76;
        int x = optionViewX + 10;
        int controls = optionControlsX(x);
        int local = 2;
        boolean hologramOpen = WrightsClientConfig.foldOpen(FOLD_HOLOGRAM);
        hologramHeadY = optionY(local);
        local += WrightsUi.FOLD_H + 6;
        if (hologramOpen) {
            optionPreviewX = optionViewX + optionViewW - 16 - 48;
            optionPreviewY = optionY(local);
            local += 32;
            s.wallSwatchY = optionY(local - 2);
            local += 20;
            int sliderW = Mth.clamp(optionViewX + optionViewW - 18 - controls - 42, 48, 120);
            s.wallSliderX = controls;
            s.wallSliderY = optionY(local);
            s.wallSliderW = sliderW;
            placeField(s.wallPercent, s.wallSliderX + s.wallSliderW + 8, s.wallSliderY - 4);
            local += 22;
            s.edgeSwatchY = optionY(local - 2);
            local += 20;
            s.edgeSliderX = controls;
            s.edgeSliderY = optionY(local);
            s.edgeSliderW = sliderW;
            placeField(s.edgePercent, s.edgeSliderX + s.edgeSliderW + 8, s.edgeSliderY - 4);
            local += 22;
            s.queueEdgeSwatchY = optionY(local - 2);
            local += 22;
            s.placeEdgeSwatchY = optionY(local - 2);
            local += 20;
            s.ghostSliderX = controls;
            s.ghostSliderY = optionY(local);
            s.ghostSliderW = sliderW;
            placeField(s.ghostPercent, s.ghostSliderX + s.ghostSliderW + 8, s.ghostSliderY - 4);
            local += 24;
            boolean marks = WrightsClientConfig.CORNER_MARKERS.get();
            Component state = Component.translatable(marks ? "menu.wrights.on" : "menu.wrights.off");
            s.markerW = Math.max(36, s.font().width(state) + 16);
            s.markerX = controls;
            s.markerY = optionY(local - 3);
            local += 28;
        } else {
            hideHologram();
        }

        boolean buildingOpen = WrightsClientConfig.foldOpen(FOLD_BUILDING);
        buildHeadY = optionY(local);
        local += WrightsUi.FOLD_H + 6;
        if (buildingOpen) {
            boolean paceChoice = s.creativeVisit();
            boolean instant = paceChoice && WrightsClientConfig.INSTANT_JOBS.get();
            Component pace = Component.translatable(instant ? "menu.wrights.instant" : "menu.wrights.drone_pace");
            s.instantW = Math.max(52, s.font().width(pace) + 16);
            s.instantX = controls;
            s.instantY = optionY(local - 3);
            local += 24;
            s.droneY = optionY(local - 3);
            s.droneMinusX = controls;
            s.dronePlusX = s.droneMinusX + 36;
            Component maxLabel = Component.translatable("menu.wrights.drone_max", WrightsConfig.maxWrightsPerJob(true));
            s.droneW = s.font().width(maxLabel) + 12;
            s.droneX = s.dronePlusX + 22;
            local += 24;
            Component queueState = Component.translatable(WrightsClientConfig.QUEUE_JOBS.get() ? "menu.wrights.on" : "menu.wrights.off");
            s.queueW = Math.max(36, s.font().width(queueState) + 16);
            s.queueX = controls;
            s.queueY = optionY(local - 3);
            local += 24;
            Component youFirst = Component.translatable("menu.wrights.port_player_first");
            Component blockFirst = Component.translatable("menu.wrights.port_block_first");
            s.portOrderW = Math.max(s.font().width(youFirst), s.font().width(blockFirst)) + 16;
            s.portOrderX = controls;
            s.portOrderY = optionY(local - 3);
            local += 24;
            Component menuState = Component.translatable(WrightsClientConfig.BUILD_MENU.get() ? "menu.wrights.on" : "menu.wrights.off");
            s.buildMenuW = Math.max(36, s.font().width(menuState) + 16);
            s.buildMenuX = controls;
            s.buildMenuY = optionY(local - 3);
            local += 24;
            Component dockWatchState = Component.translatable(WrightsClientConfig.DOCK_WATCH.get() ? "menu.wrights.on" : "menu.wrights.off");
            s.dockWatchW = Math.max(36, s.font().width(dockWatchState) + 16);
            s.dockWatchX = controls;
            s.dockWatchY = optionY(local - 3);
            local += 24;
            optionPlaceY = optionY(local);
            local += 16;
            optionOffsetY = optionY(local);
            placeField(s.placeX, x + 12, optionOffsetY);
            placeField(s.placeY, x + 82, optionOffsetY);
            placeField(s.placeZ, x + 152, optionOffsetY);
            local += 22;
            optionShapeAirY = optionY(local - 3);
            placeField(s.shapeAirOffset, controls, optionShapeAirY);
            local += 28;
        } else {
            hideBuilding();
        }

        boolean supplyOpen = WrightsClientConfig.foldOpen(FOLD_SUPPLY);
        supplyHeadY = optionY(local);
        local += WrightsUi.FOLD_H + 6;
        if (supplyOpen) {
            Component editPriority = Component.translatable("menu.wrights.shape_priority_edit");
            s.supplyOrderW = Math.max(88, s.font().width(editPriority) + 16);
            s.supplyOrderX = controls;
            s.supplyOrderY = optionY(local - 3);
            local += 34;
        } else {
            s.supplyOrderY = HIDDEN;
        }

        boolean messagesOpen = WrightsClientConfig.foldOpen(FOLD_MESSAGES);
        messageHeadY = optionY(local);
        local += WrightsUi.FOLD_H + 6;
        if (messagesOpen) {
            s.jobDoneMinY = optionY(local - 3);
            s.jobDoneMinusX = controls;
            s.jobDonePlusX = s.jobDoneMinusX + 36;
            local += 24;
            Component keyHintsState = Component.translatable(WrightsClientConfig.KEY_HINTS.get() ? "menu.wrights.on" : "menu.wrights.off");
            keyHintsW = Math.max(36, s.font().width(keyHintsState) + 16);
            keyHintsX = controls;
            keyHintsY = optionY(local - 3);
            local += 24;
            Component moveMessages = Component.translatable("menu.wrights.hud_place");
            Component moveModes = Component.translatable("menu.wrights.mode_place");
            s.hudPlaceW = Math.max(120, s.font().width(moveMessages) + 16);
            s.modePlaceW = Math.max(120, s.font().width(moveModes) + 16);
            s.hudPlaceX = x;
            s.hudPlaceY = optionY(local);
            s.modePlaceX = x + s.hudPlaceW + 18;
            if (s.modePlaceX + s.modePlaceW > optionViewX + optionViewW - 16) {
                s.modePlaceX = x;
                s.modePlaceY = optionY(local + 20);
                local += 20;
            } else {
                s.modePlaceY = s.hudPlaceY;
            }
            local += 24;
            Component again = Component.translatable("menu.wrights.intro_again");
            introAgainW = Math.max(140, s.font().width(again) + 16);
            introAgainX = x;
            introAgainY = optionY(local);
            local += 24;
        } else {
            s.jobDoneMinY = HIDDEN;
            s.hudPlaceY = HIDDEN;
            s.modePlaceY = HIDDEN;
            introAgainY = HIDDEN;
            keyHintsY = HIDDEN;
        }

        swatchX = controls;
        s.optionContentH = local + 28;
        int maxScroll = Math.max(0, s.optionContentH - s.optionViewH);
        int clamped = Mth.clamp(s.optionScroll, 0, maxScroll);
        if (clamped != s.optionScroll) {
            s.optionScroll = clamped;
            layoutOptions();
            return;
        }
        showOptionBox(s.wallPercent);
        showOptionBox(s.edgePercent);
        showOptionBox(s.ghostPercent);
        showOptionBox(s.placeX);
        showOptionBox(s.placeY);
        showOptionBox(s.placeZ);
        showOptionBox(s.shapeAirOffset);
        if (maxScroll > 0) {
            s.optionThumbH = Math.max(16, s.optionViewH * s.optionViewH / s.optionContentH);
            s.optionThumbY = s.optionViewY + (s.optionViewH - s.optionThumbH) * s.optionScroll / maxScroll;
        } else {
            s.optionThumbH = s.optionViewH;
            s.optionThumbY = s.optionViewY;
        }
    }

    private void hideHologram() {
        optionPreviewY = HIDDEN;
        s.wallSwatchY = HIDDEN;
        s.wallSliderY = HIDDEN;
        s.edgeSwatchY = HIDDEN;
        s.edgeSliderY = HIDDEN;
        s.queueEdgeSwatchY = HIDDEN;
        s.placeEdgeSwatchY = HIDDEN;
        s.ghostSliderY = HIDDEN;
        s.markerY = HIDDEN;
        placeField(s.wallPercent, 0, HIDDEN);
        placeField(s.edgePercent, 0, HIDDEN);
        placeField(s.ghostPercent, 0, HIDDEN);
    }

    private void hideBuilding() {
        s.instantY = HIDDEN;
        s.droneY = HIDDEN;
        s.queueY = HIDDEN;
        s.portOrderY = HIDDEN;
        s.buildMenuY = HIDDEN;
        s.dockWatchY = HIDDEN;
        optionPlaceY = HIDDEN;
        optionOffsetY = HIDDEN;
        optionShapeAirY = HIDDEN;
        placeField(s.placeX, 0, HIDDEN);
        placeField(s.placeY, 0, HIDDEN);
        placeField(s.placeZ, 0, HIDDEN);
        placeField(s.shapeAirOffset, 0, HIDDEN);
    }

    /** Shared left edge for the option controls, past the longest label. */
    private int optionControlsX(int labelX) {
        String[] keys = {
                "menu.wrights.wall_color",
                "menu.wrights.wall_transparency",
                "menu.wrights.edge_color",
                "menu.wrights.queue_edge",
                "menu.wrights.place_edge",
                "menu.wrights.edge_opacity",
                "menu.wrights.ghost_transparency",
                "menu.wrights.corner_markers",
                "menu.wrights.build_speed",
                "menu.wrights.drone_deploy",
                "menu.wrights.queue_jobs",
                "menu.wrights.port_order",
                "menu.wrights.open_build_menu",
                "menu.wrights.dock_watch",
                "menu.wrights.shape_air_offset",
                "menu.wrights.supply_order",
                "menu.wrights.job_done_min"
        };
        int widest = 0;
        for (String key : keys) {
            widest = Math.max(widest, s.font().width(Component.translatable(key)));
        }
        int wanted = labelX + widest + 16;
        int limit = optionViewX + optionViewW - 16 - 168;
        return Math.max(labelX + 108, Math.min(wanted, Math.max(labelX + 108, limit)));
    }

    private void showOptionBox(EditBox box) {
        int top = box.getY();
        int bottom = top + box.getHeight();
        box.visible = s.options && top >= s.optionViewY && bottom <= s.optionViewY + s.optionViewH;
    }

    void renderOptions(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = optionViewX + 10;
        int foldW = Math.max(40, optionViewW - 26);
        foldHits.clear();
        optionTip = null;
        graphics.enableScissor(optionViewX, s.optionViewY, optionViewX + optionViewW - 6, s.optionViewY + s.optionViewH);
        drawFold(graphics, mouseX, mouseY, x, hologramHeadY, foldW, FOLD_HOLOGRAM,
                "menu.wrights.section_hologram", hologramSummary());
        if (WrightsClientConfig.foldOpen(FOLD_HOLOGRAM) && s.wallSwatchY != HIDDEN) {
            int preview = (Math.round(WrightsClientConfig.wallAlpha() * 255.0F) << 24) | WrightsClientConfig.wallRgb();
            graphics.fill(optionPreviewX, optionPreviewY, optionPreviewX + 48, optionPreviewY + 28, preview);
            WrightsUi.border(graphics, optionPreviewX, optionPreviewY, 48, 28, 0xFF000000 | WrightsClientConfig.edgeRgb());
            tipLabel(graphics, mouseX, mouseY, x, s.wallSwatchY + 2, "menu.wrights.wall_color", null);
            drawSwatches(graphics, swatchX, s.wallSwatchY, WrightsClientConfig.wallRgb());
            tipLabel(graphics, mouseX, mouseY, x, s.wallSliderY, "menu.wrights.wall_transparency", null);
            s.drawSlider(graphics, x, s.wallSliderY, s.wallSliderX, s.wallSliderW, WrightsClientConfig.WALL_TRANSPARENCY.get(), 100, Component.empty());
            graphics.drawString(s.font(), "%", s.wallPercent.getX() + 34, s.wallSliderY, WrightsUi.TEXT, false);
            tipLabel(graphics, mouseX, mouseY, x, s.edgeSwatchY + 2, "menu.wrights.edge_color", null);
            drawSwatches(graphics, swatchX, s.edgeSwatchY, WrightsClientConfig.edgeRgb());
            tipLabel(graphics, mouseX, mouseY, x, s.queueEdgeSwatchY + 2, "menu.wrights.queue_edge", null);
            drawSwatches(graphics, swatchX, s.queueEdgeSwatchY, WrightsClientConfig.queueEdgeRgb());
            tipLabel(graphics, mouseX, mouseY, x, s.placeEdgeSwatchY + 2, "menu.wrights.place_edge", null);
            drawSwatches(graphics, swatchX, s.placeEdgeSwatchY, WrightsClientConfig.placeEdgeRgb());
            tipLabel(graphics, mouseX, mouseY, x, s.edgeSliderY, "menu.wrights.edge_opacity", null);
            s.drawSlider(graphics, x, s.edgeSliderY, s.edgeSliderX, s.edgeSliderW, WrightsClientConfig.EDGE_OPACITY.get(), 100, Component.empty());
            graphics.drawString(s.font(), "%", s.edgePercent.getX() + 34, s.edgeSliderY, WrightsUi.TEXT, false);
            tipLabel(graphics, mouseX, mouseY, x, s.ghostSliderY, "menu.wrights.ghost_transparency", "menu.wrights.ghost_hint");
            s.drawSlider(graphics, x, s.ghostSliderY, s.ghostSliderX, s.ghostSliderW, WrightsClientConfig.GHOST_TRANSPARENCY.get(), 100, Component.empty());
            graphics.drawString(s.font(), "%", s.ghostPercent.getX() + 34, s.ghostSliderY, WrightsUi.TEXT, false);
            tipLabel(graphics, mouseX, mouseY, x, s.markerY + 3, "menu.wrights.corner_markers", null);
            boolean marks = WrightsClientConfig.CORNER_MARKERS.get();
            Component state = Component.translatable(marks ? "menu.wrights.on" : "menu.wrights.off");
            WrightsUi.choice(graphics, s.markerX, s.markerY, s.markerW, 16, marks, false);
            graphics.drawCenteredString(s.font(), state, s.markerX + s.markerW / 2, s.markerY + 4, WrightsUi.TEXT);
        }

        drawFold(graphics, mouseX, mouseY, x, buildHeadY, foldW, FOLD_BUILDING,
                "menu.wrights.section_building", buildingSummary());
        if (WrightsClientConfig.foldOpen(FOLD_BUILDING) && s.instantY != HIDDEN) {
            boolean paceChoice = s.creativeVisit();
            boolean instant = paceChoice && WrightsClientConfig.INSTANT_JOBS.get();
            tipLabel(graphics, mouseX, mouseY, x, s.instantY + 3, "menu.wrights.build_speed",
                    paceChoice ? "menu.wrights.build_speed_hint" : "menu.wrights.build_speed_locked");
            Component pace = Component.translatable(instant ? "menu.wrights.instant" : "menu.wrights.drone_pace");
            int text = paceChoice ? WrightsUi.TEXT : WrightsUi.DISABLED;
            if (paceChoice) {
                WrightsUi.choice(graphics, s.instantX, s.instantY, s.instantW, 16, instant, false);
            } else {
                graphics.fill(s.instantX, s.instantY, s.instantX + s.instantW, s.instantY + 16, 0xFF141C24);
                graphics.fill(s.instantX, s.instantY, s.instantX + s.instantW, s.instantY + 2, WrightsUi.LINE);
            }
            graphics.drawCenteredString(s.font(), pace, s.instantX + s.instantW / 2, s.instantY + 4, text);
            tipLabel(graphics, mouseX, mouseY, x, s.droneY + 3, "menu.wrights.drone_deploy", "menu.wrights.drone_fixed_hint");
            WrightsUi.stepBox(graphics, s.font(), s.droneMinusX, s.droneY, 16, 16, "-", false, true);
            int droneCap = WrightsConfig.maxWrightsPerJob(true);
            String count = Integer.toString(WrightsClientConfig.DRONE_MAX.get()
                    ? WrightsConfig.maxWrightsPerJob()
                    : WrightsClientConfig.droneCount());
            graphics.drawCenteredString(s.font(), count, s.droneMinusX + 26, s.droneY + 4, WrightsUi.TEXT);
            WrightsUi.stepBox(graphics, s.font(), s.dronePlusX, s.droneY, 16, 16, "+", false, true);
            boolean atMax = WrightsClientConfig.DRONE_MAX.get();
            WrightsUi.choice(graphics, s.droneX, s.droneY, s.droneW, 16, atMax, false);
            graphics.drawCenteredString(s.font(), Component.translatable("menu.wrights.drone_max", droneCap), s.droneX + s.droneW / 2, s.droneY + 4, WrightsUi.TEXT);
            tipLabel(graphics, mouseX, mouseY, x, s.queueY + 3, "menu.wrights.queue_jobs", "menu.wrights.queue_jobs_hint");
            boolean queueJobs = WrightsClientConfig.QUEUE_JOBS.get();
            Component queueState = Component.translatable(queueJobs ? "menu.wrights.on" : "menu.wrights.off");
            WrightsUi.choice(graphics, s.queueX, s.queueY, s.queueW, 16, queueJobs, false);
            graphics.drawCenteredString(s.font(), queueState, s.queueX + s.queueW / 2, s.queueY + 4, WrightsUi.TEXT);
            boolean youFirst = WrightsClientConfig.PORT_PLAYER_FIRST.get();
            tipLabel(graphics, mouseX, mouseY, x, s.portOrderY + 3, "menu.wrights.port_order",
                    youFirst ? "menu.wrights.port_order_player_hint" : "menu.wrights.port_order_block_hint");
            Component portOrder = Component.translatable(youFirst ? "menu.wrights.port_player_first" : "menu.wrights.port_block_first");
            WrightsUi.choice(graphics, s.portOrderX, s.portOrderY, s.portOrderW, 16, youFirst, false);
            graphics.drawCenteredString(s.font(), portOrder, s.portOrderX + s.portOrderW / 2, s.portOrderY + 4, WrightsUi.TEXT);
            tipLabel(graphics, mouseX, mouseY, x, s.buildMenuY + 3, "menu.wrights.open_build_menu", "menu.wrights.open_build_menu_hint");
            boolean openMenu = WrightsClientConfig.BUILD_MENU.get();
            Component menuState = Component.translatable(openMenu ? "menu.wrights.on" : "menu.wrights.off");
            WrightsUi.choice(graphics, s.buildMenuX, s.buildMenuY, s.buildMenuW, 16, openMenu, false);
            graphics.drawCenteredString(s.font(), menuState, s.buildMenuX + s.buildMenuW / 2, s.buildMenuY + 4, WrightsUi.TEXT);
            tipLabel(graphics, mouseX, mouseY, x, s.dockWatchY + 3, "menu.wrights.dock_watch", "menu.wrights.dock_watch_hint");
            boolean dockWatch = WrightsClientConfig.DOCK_WATCH.get();
            Component dockWatchState = Component.translatable(dockWatch ? "menu.wrights.on" : "menu.wrights.off");
            WrightsUi.choice(graphics, s.dockWatchX, s.dockWatchY, s.dockWatchW, 16, dockWatch, false);
            graphics.drawCenteredString(s.font(), dockWatchState, s.dockWatchX + s.dockWatchW / 2, s.dockWatchY + 4, WrightsUi.TEXT);
            String placeLabel = Component.translatable("menu.wrights.place_offset").getString();
            if (WrightsUi.tipLabel(graphics, s.font(), x, optionPlaceY, placeLabel, WrightsUi.TEXT, mouseX, mouseY, true)) {
                optionTip = Component.translatable("menu.wrights.place_hint")
                        .append("\n")
                        .append(Component.translatable("menu.wrights.place_axes"));
            }
            graphics.drawString(s.font(), "X", x, optionOffsetY + 3, WrightsUi.MUTED, false);
            graphics.drawString(s.font(), "Y", x + 70, optionOffsetY + 3, WrightsUi.MUTED, false);
            graphics.drawString(s.font(), "Z", x + 140, optionOffsetY + 3, WrightsUi.MUTED, false);
            tipLabel(graphics, mouseX, mouseY, x, optionShapeAirY + 3, "menu.wrights.shape_air_offset", "menu.wrights.shape_air_offset_hint");
        }

        drawFold(graphics, mouseX, mouseY, x, supplyHeadY, foldW, FOLD_SUPPLY,
                "menu.wrights.section_supply", supplySummary());
        if (WrightsClientConfig.foldOpen(FOLD_SUPPLY) && s.supplyOrderY != HIDDEN) {
            tipLabel(graphics, mouseX, mouseY, x, s.supplyOrderY + 3, "menu.wrights.supply_order", "menu.wrights.supply_order_hint");
            WrightsUi.choice(graphics, s.supplyOrderX, s.supplyOrderY, s.supplyOrderW, 16, false, false);
            graphics.drawCenteredString(s.font(), Component.translatable("menu.wrights.shape_priority_edit"), s.supplyOrderX + s.supplyOrderW / 2, s.supplyOrderY + 4, WrightsUi.TEXT);
            String summary = WrightsClientConfig.supplyOrderSummary();
            graphics.drawString(s.font(), s.font().plainSubstrByWidth(summary, Math.max(40, optionViewW - 28)),
                    x, s.supplyOrderY + 20, WrightsUi.MUTED, false);
        }

        drawFold(graphics, mouseX, mouseY, x, messageHeadY, foldW, FOLD_MESSAGES,
                "menu.wrights.section_messages", messagesSummary());
        if (WrightsClientConfig.foldOpen(FOLD_MESSAGES) && s.jobDoneMinY != HIDDEN) {
            tipLabel(graphics, mouseX, mouseY, x, s.jobDoneMinY + 3, "menu.wrights.job_done_min", "menu.wrights.job_done_min_hint");
            WrightsUi.stepBox(graphics, s.font(), s.jobDoneMinusX, s.jobDoneMinY, 16, 16, "-", false, true);
            String jobDoneCount = Integer.toString(WrightsClientConfig.jobDoneMinSeconds());
            graphics.drawCenteredString(s.font(), jobDoneCount, s.jobDoneMinusX + 26, s.jobDoneMinY + 4, WrightsUi.TEXT);
            WrightsUi.stepBox(graphics, s.font(), s.jobDonePlusX, s.jobDoneMinY, 16, 16, "+", false, true);
            graphics.drawString(s.font(), Component.translatable("menu.wrights.job_done_min_unit"), s.jobDonePlusX + 22, s.jobDoneMinY + 4, WrightsUi.MUTED, false);
            if (keyHintsY != HIDDEN) {
                tipLabel(graphics, mouseX, mouseY, x, keyHintsY + 3, "menu.wrights.key_hints", "menu.wrights.key_hints_hint");
                boolean keyHints = WrightsClientConfig.KEY_HINTS.get();
                WrightsUi.choice(graphics, keyHintsX, keyHintsY, keyHintsW, 16, keyHints, false);
                graphics.drawCenteredString(s.font(), Component.translatable(keyHints ? "menu.wrights.on" : "menu.wrights.off"),
                        keyHintsX + keyHintsW / 2, keyHintsY + 4, WrightsUi.TEXT);
            }
            WrightsUi.choice(graphics, s.hudPlaceX, s.hudPlaceY, s.hudPlaceW, 16, true, false);
            graphics.drawCenteredString(s.font(), Component.translatable("menu.wrights.hud_place"), s.hudPlaceX + s.hudPlaceW / 2, s.hudPlaceY + 4, WrightsUi.TEXT);
            if (WrightsUi.tipMark(graphics, s.hudPlaceX, s.hudPlaceY + 4, s.hudPlaceW, mouseX, mouseY)) {
                optionTip = Component.translatable("menu.wrights.hud_place_hint");
            }
            WrightsUi.choice(graphics, s.modePlaceX, s.modePlaceY, s.modePlaceW, 16, true, false);
            graphics.drawCenteredString(s.font(), Component.translatable("menu.wrights.mode_place"), s.modePlaceX + s.modePlaceW / 2, s.modePlaceY + 4, WrightsUi.TEXT);
            if (WrightsUi.tipMark(graphics, s.modePlaceX, s.modePlaceY + 4, s.modePlaceW, mouseX, mouseY)) {
                optionTip = Component.translatable("menu.wrights.mode_place_hint");
            }
            if (introAgainY != HIDDEN) {
                boolean hover = WrightsUi.over(mouseX, mouseY, introAgainX, introAgainY, introAgainW, 16);
                WrightsUi.choice(graphics, introAgainX, introAgainY, introAgainW, 16, false, hover);
                graphics.drawCenteredString(s.font(), Component.translatable("menu.wrights.intro_again"),
                        introAgainX + introAgainW / 2, introAgainY + 4, WrightsUi.TEXT);
            }
        }
        graphics.disableScissor();
        if (optionTip != null) {
            WrightsUi.tooltip(graphics, s.font(), optionTip, mouseX, mouseY);
        }
        if (s.optionContentH > s.optionViewH) {
            WrightsUi.scrollBar(graphics, optionViewX + optionViewW - 5, s.optionViewY, s.optionViewH, s.optionScroll, s.optionContentH);
        }
    }

    private void drawFold(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w, String id, String title, Component summary) {
        if (y == HIDDEN || y + WrightsUi.FOLD_H <= s.optionViewY || y >= s.optionViewY + s.optionViewH) {
            return;
        }
        boolean open = WrightsClientConfig.foldOpen(id);
        boolean hover = WrightsUi.over(mouseX, mouseY, x, y, w, WrightsUi.FOLD_H);
        WrightsUi.fold(graphics, s.font(), x, y, w, Component.translatable(title), open ? null : summary, open, hover);
        foldHits.add(new FoldHit(x, y, w, id));
    }

    private void tipLabel(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, String labelKey, String hintKey) {
        String text = Component.translatable(labelKey).getString();
        boolean hasTip = hintKey != null;
        if (WrightsUi.tipLabel(graphics, s.font(), x, y, text, WrightsUi.MUTED, mouseX, mouseY, hasTip) && hasTip) {
            optionTip = Component.translatable(hintKey);
        }
    }

    private Component hologramSummary() {
        return Component.literal(Component.translatable("menu.wrights.wall_color").getString()
                + ", " + WrightsClientConfig.WALL_TRANSPARENCY.get() + "%");
    }

    private Component buildingSummary() {
        boolean instant = s.creativeVisit() && WrightsClientConfig.INSTANT_JOBS.get();
        return Component.translatable(instant ? "menu.wrights.instant" : "menu.wrights.drone_pace");
    }

    private Component supplySummary() {
        return Component.literal(s.font().plainSubstrByWidth(WrightsClientConfig.supplyOrderSummary(), 48));
    }

    private Component messagesSummary() {
        return Component.translatable("menu.wrights.job_done_min_unit")
                .copy()
                .append(": " + WrightsClientConfig.jobDoneMinSeconds());
    }

    private void drawSwatches(GuiGraphics graphics, int x, int y, int selected) {
        for (int i = 0; i < WrightsClientConfig.COLORS.length; i++) {
            int color = WrightsClientConfig.COLORS[i];
            int sx = x + i * 16;
            graphics.fill(sx, y, sx + 12, y + 12, 0xFF000000 | color);
            if (color == selected) {
                WrightsUi.border(graphics, sx - 1, y - 1, 14, 14, WrightsUi.TEXT);
            }
        }
    }

    private void placeField(EditBox box, int x, int y) {
        box.setX(x);
        box.setY(y);
        box.setWidth(28);
        box.setHeight(14);
    }

    boolean insideOptionView(double mouseX, double mouseY) {
        return mouseX >= optionViewX && mouseX < optionViewX + optionViewW && mouseY >= s.optionViewY && mouseY < s.optionViewY + s.optionViewH;
    }

    boolean hitOptionBar(double mouseX, double mouseY) {
        if (s.optionContentH <= s.optionViewH) {
            return false;
        }
        int barX = optionViewX + optionViewW - 8;
        return mouseX >= barX && mouseX < optionViewX + optionViewW && mouseY >= s.optionViewY && mouseY < s.optionViewY + s.optionViewH;
    }

    boolean pickSwatch(double mouseX, double mouseY, int y, int which) {
        if (y == HIDDEN || mouseY < y || mouseY >= y + 12) {
            return false;
        }
        for (int i = 0; i < WrightsClientConfig.COLORS.length; i++) {
            int x = swatchX + i * 16;
            if (mouseX >= x && mouseX < x + 12) {
                int color = WrightsClientConfig.COLORS[i];
                if (which == 0) {
                    WrightsClientConfig.setWallRgb(color);
                } else if (which == 1) {
                    WrightsClientConfig.setEdgeRgb(color);
                } else if (which == 2) {
                    WrightsClientConfig.setQueueEdgeRgb(color);
                } else {
                    WrightsClientConfig.setPlaceEdgeRgb(color);
                }
                return true;
            }
        }
        return false;
    }

    void applyOffset(int axis, String value) {
        if (s.suppressOptions || value.isEmpty() || value.equals("-")) {
            return;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return;
        }
        int x = axis == 0 ? parsed : WrightsClientConfig.PLACE_X.get();
        int y = axis == 1 ? parsed : WrightsClientConfig.PLACE_Y.get();
        int z = axis == 2 ? parsed : WrightsClientConfig.PLACE_Z.get();
        WrightsClientConfig.setPlace(x, y, z);
    }

    void showPercent(EditBox box, int value) {
        if (box.isFocused()) {
            return;
        }
        s.suppressOptions = true;
        box.setValue(Integer.toString(value));
        s.suppressOptions = false;
    }

    void showOffset(EditBox box, int value) {
        if (box.isFocused()) {
            return;
        }
        s.suppressOptions = true;
        box.setValue(Integer.toString(value));
        s.suppressOptions = false;
    }

    boolean click(double mouseX, double mouseY) {
        layoutOptions();
        if (hitOptionBar(mouseX, mouseY)) {
            s.optionDragging = true;
            s.optionDragGrab = (int) mouseY - s.optionThumbY;
            return true;
        }
        if (!insideOptionView(mouseX, mouseY)) {
            return false;
        }
        int foldW = Math.max(40, optionViewW - 26);
        int foldX = optionViewX + 10;
        if (hitFold(mouseX, mouseY, foldX, hologramHeadY, foldW, FOLD_HOLOGRAM)
                || hitFold(mouseX, mouseY, foldX, buildHeadY, foldW, FOLD_BUILDING)
                || hitFold(mouseX, mouseY, foldX, supplyHeadY, foldW, FOLD_SUPPLY)
                || hitFold(mouseX, mouseY, foldX, messageHeadY, foldW, FOLD_MESSAGES)) {
            return true;
        }
        if (pickSwatch(mouseX, mouseY, s.wallSwatchY, 0) || pickSwatch(mouseX, mouseY, s.edgeSwatchY, 1)
                || pickSwatch(mouseX, mouseY, s.queueEdgeSwatchY, 2) || pickSwatch(mouseX, mouseY, s.placeEdgeSwatchY, 3)) {
            return true;
        }
        if (visible(s.markerY) && mouseX >= s.markerX && mouseX < s.markerX + s.markerW && mouseY >= s.markerY && mouseY < s.markerY + 16) {
            WrightsClientConfig.setCornerMarkers(!WrightsClientConfig.CORNER_MARKERS.get());
            return true;
        }
        if (visible(s.instantY) && mouseX >= s.instantX && mouseX < s.instantX + s.instantW && mouseY >= s.instantY && mouseY < s.instantY + 16) {
            if (s.creativeVisit()) {
                boolean next = !WrightsClientConfig.INSTANT_JOBS.get();
                WrightsClientConfig.setInstantJobs(next);
                PacketDistributor.sendToServer(new BlueprintPayloads.SetPace(next));
            }
            return true;
        }
        if (visible(s.droneY) && mouseY >= s.droneY && mouseY < s.droneY + 16) {
            if (mouseX >= s.droneX && mouseX < s.droneX + s.droneW) {
                WrightsClientState.deployChosen = false;
                WrightsClientConfig.setDroneMax(true);
                WrightsClientState.applyDeploy();
                return true;
            }
            int step = 0;
            if (mouseX >= s.droneMinusX && mouseX < s.droneMinusX + 16) {
                step = -1;
            } else if (mouseX >= s.dronePlusX && mouseX < s.dronePlusX + 16) {
                step = 1;
            }
            if (step != 0) {
                WrightsClientState.deployChosen = false;
                int droneCap = WrightsConfig.maxWrightsPerJob(true);
                int current = WrightsClientConfig.DRONE_MAX.get()
                        ? WrightsConfig.maxWrightsPerJob()
                        : WrightsClientConfig.droneCount();
                WrightsClientConfig.setDroneCount(WrightsClientState.stepped(current, step, 1, droneCap));
                WrightsClientState.applyDeploy();
                return true;
            }
        }
        if (visible(s.queueY) && mouseX >= s.queueX && mouseX < s.queueX + s.queueW && mouseY >= s.queueY && mouseY < s.queueY + 16) {
            WrightsClientConfig.setQueueJobs(!WrightsClientConfig.QUEUE_JOBS.get());
            return true;
        }
        if (visible(s.portOrderY) && mouseX >= s.portOrderX && mouseX < s.portOrderX + s.portOrderW && mouseY >= s.portOrderY && mouseY < s.portOrderY + 16) {
            boolean next = !WrightsClientConfig.PORT_PLAYER_FIRST.get();
            WrightsClientConfig.setPortPlayerFirst(next);
            PacketDistributor.sendToServer(new BlueprintPayloads.SetPortOrder(next));
            return true;
        }
        if (visible(s.buildMenuY) && mouseX >= s.buildMenuX && mouseX < s.buildMenuX + s.buildMenuW && mouseY >= s.buildMenuY && mouseY < s.buildMenuY + 16) {
            WrightsClientConfig.setBuildMenu(!WrightsClientConfig.BUILD_MENU.get());
            return true;
        }
        if (visible(s.dockWatchY) && mouseX >= s.dockWatchX && mouseX < s.dockWatchX + s.dockWatchW && mouseY >= s.dockWatchY && mouseY < s.dockWatchY + 16) {
            WrightsClientConfig.setDockWatch(!WrightsClientConfig.DOCK_WATCH.get());
            return true;
        }
        if (visible(s.supplyOrderY) && mouseX >= s.supplyOrderX && mouseX < s.supplyOrderX + s.supplyOrderW && mouseY >= s.supplyOrderY && mouseY < s.supplyOrderY + 16) {
            s.minecraft().setScreen(new ShapePriorityScreen(s));
            return true;
        }
        if (visible(s.jobDoneMinY) && mouseY >= s.jobDoneMinY && mouseY < s.jobDoneMinY + 16) {
            int step = 0;
            if (mouseX >= s.jobDoneMinusX && mouseX < s.jobDoneMinusX + 16) {
                step = -1;
            } else if (mouseX >= s.jobDonePlusX && mouseX < s.jobDonePlusX + 16) {
                step = 1;
            }
            if (step != 0) {
                int current = WrightsClientConfig.jobDoneMinSeconds();
                WrightsClientConfig.setJobDoneMinSeconds(WrightsClientState.stepped(current, step, 0, 120));
                return true;
            }
        }
        if (visible(s.hudPlaceY) && mouseX >= s.hudPlaceX && mouseX < s.hudPlaceX + s.hudPlaceW && mouseY >= s.hudPlaceY && mouseY < s.hudPlaceY + 16) {
            s.minecraft().setScreen(new HudPlaceScreen());
            return true;
        }
        if (visible(s.modePlaceY) && mouseX >= s.modePlaceX && mouseX < s.modePlaceX + s.modePlaceW && mouseY >= s.modePlaceY && mouseY < s.modePlaceY + 16) {
            s.minecraft().setScreen(new ModePlaceScreen());
            return true;
        }
        if (visible(keyHintsY) && WrightsUi.over(mouseX, mouseY, keyHintsX, keyHintsY, keyHintsW, 16)) {
            WrightsClientConfig.setKeyHints(!WrightsClientConfig.KEY_HINTS.get());
            return true;
        }
        if (visible(introAgainY) && WrightsUi.over(mouseX, mouseY, introAgainX, introAgainY, introAgainW, 16)) {
            WrightsClientConfig.setMenuIntroSeen(false);
            return true;
        }
        if (visible(s.wallSliderY) && s.hitSlider(mouseX, mouseY, s.wallSliderX, s.wallSliderY, s.wallSliderW)) {
            s.drag = 1;
            s.applyDrag(mouseX);
            return true;
        }
        if (visible(s.edgeSliderY) && s.hitSlider(mouseX, mouseY, s.edgeSliderX, s.edgeSliderY, s.edgeSliderW)) {
            s.drag = 2;
            s.applyDrag(mouseX);
            return true;
        }
        if (visible(s.ghostSliderY) && s.hitSlider(mouseX, mouseY, s.ghostSliderX, s.ghostSliderY, s.ghostSliderW)) {
            s.drag = 3;
            s.applyDrag(mouseX);
            return true;
        }
        return false;
    }

    private boolean hitFold(double mouseX, double mouseY, int x, int y, int w, String id) {
        if (y == HIDDEN || !WrightsUi.over(mouseX, mouseY, x, y, w, WrightsUi.FOLD_H)) {
            return false;
        }
        WrightsClientConfig.toggleFold(id);
        layoutOptions();
        return true;
    }

    private static boolean visible(int y) {
        return y != HIDDEN;
    }
}
