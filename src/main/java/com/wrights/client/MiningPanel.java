package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ControllerModules;
import com.wrights.item.CreativeControllerItem;
import com.wrights.item.FreeWork;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The Mining page: the controller's module slots, style, box size or scan, and the switches for Mining mode. */
final class MiningPanel {
    private static final String FOLD_MORE = "mining.more";
    private static final int STEP_BOX = 14;
    private static final int SLOT = 18;
    private static final int SLOT_GAP = 3;
    private static final int STYLE_GAP = 6;
    private static final int STYLE_H = 28;

    private final WrightsMenuScreen s;

    /** One clickable -/+ pair drawn this frame. */
    private record Stepper(int minusX, int plusX, int y, int value, IntConsumer set) {
    }

    private final List<Stepper> steppers = new ArrayList<>();
    private int bodyX;
    private int bodyW;
    private int styleY = -1;
    private int voidY = -1;
    private int tunnelY = -1;
    private int foldY = -1;
    /** Left edge of the first module slot, or -1 when the slots are not drawn. */
    private int slotsX = -1;
    private int slotsY;
    /** Modules on the held controller this frame; a click on one of these slots takes it out. */
    private int fitted;
    /** Hover text for this frame, drawn by the screen above everything else. */
    private Component tip;

    MiningPanel(WrightsMenuScreen s) {
        this.s = s;
    }

    /** The hover text from the last render, or null. */
    Component tip() {
        return tip;
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        steppers.clear();
        voidY = -1;
        tunnelY = -1;
        foldY = -1;
        slotsX = -1;
        fitted = 0;
        tip = null;
        int x = s.listX + 8;
        int w = Math.max(120, s.panelX + s.panelW - 28 - s.listX);
        bodyX = x;
        bodyW = w;
        int lineEnd = x + w;
        int y = s.panelY + 40;
        boolean scanner = MineTool.scannerReady();
        int style = MineTool.style();
        Component title = Component.translatable("menu.wrights.mining");
        graphics.drawString(s.font(), title, x, y + 5, WrightsUi.COPPER, false);
        if (!Research.has(s.minecraft().player, ResearchNode.MINING)) {
            // The page stays readable while the mode is locked, so the player can see what the research gives.
            graphics.drawString(s.font(), Research.needs(ResearchNode.MINING), x + s.font().width(title) + 8, y + 5, WrightsUi.RED, false);
        }
        drawModules(graphics, mouseX, mouseY, lineEnd, y);
        y += 24;

        WrightsUi.section(graphics, s.font(), x, y, "menu.wrights.mine_style", lineEnd);
        y += 12;
        styleY = y;
        drawChoice(graphics, mouseX, mouseY, 0, style == MineTool.QUARRY, true, "hud.wrights.mine_quarry");
        drawChoice(graphics, mouseX, mouseY, 1, style == MineTool.DIG, true, "hud.wrights.mine_dig");
        drawChoice(graphics, mouseX, mouseY, 2, style == MineTool.ORES, scanner, "hud.wrights.mine_ores");
        if (!scanner && styleAt(mouseX, mouseY) == 2) {
            if (!WrightsConfig.allowScan()) {
                tip = Component.translatable("message.wrights.feature_off");
            } else if (!Research.has(s.minecraft().player, ResearchNode.SCANNING)) {
                tip = Research.needs(ResearchNode.SCANNING);
            } else {
                tip = Component.translatable("menu.wrights.mine_ores_locked");
            }
        }
        y += STYLE_H + 6;
        String explain = switch (style) {
            case MineTool.DIG -> "menu.wrights.mine_dig_explain";
            case MineTool.ORES -> "menu.wrights.mine_ores_explain";
            default -> "menu.wrights.mine_quarry_explain";
        };
        y = drawWrapped(graphics, Component.translatable(explain), x, y, w, WrightsUi.MUTED);
        y += 6;

        WrightsUi.sectionBreak(graphics, x, y, w);
        y += 8;
        if (style == MineTool.ORES) {
            y = drawScan(graphics, mouseX, mouseY, x, y, w, lineEnd);
        } else {
            y = drawSize(graphics, mouseX, mouseY, x, y, w, lineEnd, style == MineTool.DIG);
        }

        if (WrightsConfig.allowMineVoid()) {
            y = drawMore(graphics, mouseX, mouseY, x, y, w);
        }

        // The key reminder is the first thing to go on a short window; it must not run under Use and Close.
        Component how = Component.translatable(style == MineTool.ORES ? "menu.wrights.mine_how_ores" : "menu.wrights.mine_how");
        int closeTop = s.closeButton != null && s.closeButton.visible ? s.closeButton.getY() - 6 : s.panelY + s.panelH - 28;
        if (y + 8 + s.font().split(how, Math.max(20, w)).size() * 10 <= closeTop) {
            WrightsUi.sectionBreak(graphics, x, y, w);
            y += 8;
            drawWrapped(graphics, how, x, y, w, WrightsUi.MUTED);
        }
    }

    /** Void mined blocks, folded away so the main page stays short. */
    private int drawMore(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w) {
        boolean voidOn = WrightsClientConfig.mineVoid();
        Component summary = voidOn
                ? Component.translatable("menu.wrights.mine_void")
                : Component.translatable("menu.wrights.off");
        boolean open = WrightsClientConfig.foldOpen(FOLD_MORE);
        foldY = y;
        boolean foldHover = WrightsUi.over(mouseX, mouseY, x, y, w, WrightsUi.FOLD_H);
        WrightsUi.fold(graphics, s.font(), x, y, w, Component.translatable("menu.wrights.fold_more"),
                open ? null : summary, open, foldHover);
        if (foldHover) {
            tip = Component.translatable("menu.wrights.fold_more_hint");
        }
        y += WrightsUi.FOLD_H + (open ? 6 : 4);
        if (!open) {
            return y;
        }
        voidY = y;
        drawSwitch(graphics, mouseX, mouseY, x, y, w, voidOn, "menu.wrights.mine_void", "menu.wrights.mine_void_hint");
        return y + 16;
    }

    /** The module slots of the held controller, right-aligned on the title row. A click takes a module out. */
    private void drawModules(GuiGraphics graphics, int mouseX, int mouseY, int right, int y) {
        Player player = s.minecraft().player;
        ItemStack controller = ControllerModules.held(player);
        if (controller.getItem() instanceof CreativeControllerItem) {
            Component all = Component.translatable("menu.wrights.modules_all");
            graphics.drawString(s.font(), all, right - s.font().width(all), y + 5, 0xFFD9A8FF, false);
            return;
        }
        int width = ControllerModules.SLOTS * SLOT + (ControllerModules.SLOTS - 1) * SLOT_GAP;
        slotsX = right - width;
        slotsY = y;
        Component label = Component.translatable("menu.wrights.modules");
        graphics.drawString(s.font(), label, slotsX - 6 - s.font().width(label), y + 5, WrightsUi.MUTED, false);
        List<ItemStack> modules = ControllerModules.of(controller);
        fitted = modules.size();
        int over = slotAt(mouseX, mouseY);
        for (int i = 0; i < ControllerModules.SLOTS; i++) {
            int slotX = slotsX + i * (SLOT + SLOT_GAP);
            boolean filled = i < modules.size();
            WrightsUi.slot(graphics, slotX, y, over == i && filled ? WrightsUi.COPPER : WrightsUi.STEEL);
            if (filled) {
                WrightsUi.slotItem(graphics, s.font(), modules.get(i), slotX, y, SLOT);
            }
        }
        if (over < 0) {
            return;
        }
        if (controller.isEmpty()) {
            tip = Component.translatable("menu.wrights.modules_no_controller");
        } else if (over < modules.size()) {
            tip = Component.translatable("menu.wrights.modules_take", modules.get(over).getHoverName());
        } else {
            tip = Research.has(player, ResearchNode.MODULES)
                    ? Component.translatable("menu.wrights.modules_empty")
                    : Research.needs(ResearchNode.MODULES);
        }
    }

    /** Quarry and Dig with me: the box the wrights clear. */
    private int drawSize(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w, int lineEnd, boolean dig) {
        WrightsUi.section(graphics, s.font(), x, y, "menu.wrights.mine_size", lineEnd);
        y += 14;
        if (dig) {
            y = drawStepper(graphics, mouseX, mouseY, x, y, w, "menu.wrights.mine_width", WrightsClientConfig.digWidth(), WrightsClientConfig::setDigWidth);
            y = drawStepper(graphics, mouseX, mouseY, x, y, w, "menu.wrights.mine_height", WrightsClientConfig.digHeight(), WrightsClientConfig::setDigHeight);
            y = drawStepper(graphics, mouseX, mouseY, x, y, w, "menu.wrights.mine_ahead", WrightsClientConfig.digAhead(), WrightsClientConfig::setDigAhead);
        } else {
            y = drawStepper(graphics, mouseX, mouseY, x, y, w, "menu.wrights.mine_width", WrightsClientConfig.mineWidth(), WrightsClientConfig::setMineWidth);
            y = drawStepper(graphics, mouseX, mouseY, x, y, w, "menu.wrights.mine_height", WrightsClientConfig.mineHeight(), WrightsClientConfig::setMineHeight);
            y = drawStepper(graphics, mouseX, mouseY, x, y, w, "menu.wrights.mine_depth", WrightsClientConfig.mineDepth(), WrightsClientConfig::setMineDepth);
            long blocks = (long) WrightsClientConfig.mineWidth() * WrightsClientConfig.mineHeight() * WrightsClientConfig.mineDepth();
            int cap = WrightsConfig.maxMineBlocks();
            boolean over = blocks > cap;
            Component total = over
                    ? Component.translatable("menu.wrights.mine_blocks_over", WrightsUi.count(blocks), WrightsUi.count(cap))
                    : Component.translatable("menu.wrights.mine_blocks", WrightsUi.count(blocks));
            graphics.drawString(s.font(), total, x, y + 2, over ? WrightsUi.RED : WrightsUi.SIZE, false);
            y += 14;
        }
        y += 2;
        graphics.drawString(s.font(), Component.translatable("menu.wrights.mine_step_hint"), x, y, WrightsUi.DISABLED, false);
        return y + 14;
    }

    /** Find ores: what a pulse costs and reaches, what is marked now, and the tunnel switch. */
    private int drawScan(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w, int lineEnd) {
        WrightsUi.section(graphics, s.font(), x, y, "menu.wrights.mine_scan", lineEnd);
        y += 14;
        int cost = FreeWork.of(s.minecraft().player) ? 0 : WrightsConfig.scanEnergy();
        Component pulse = cost > 0
                ? Component.translatable("menu.wrights.mine_scan_pulse", PortEnergy.fe(cost), WrightsConfig.scanRadius())
                : Component.translatable("menu.wrights.mine_scan_pulse_free", WrightsConfig.scanRadius());
        graphics.drawString(s.font(), pulse, x, y, WrightsUi.TEXT, false);
        y += 12;
        int marks = OreMap.count();
        Component marked = marks > 0
                ? Component.translatable("menu.wrights.mine_scan_marks", marks, WrightsHud.clock(OreMap.secondsLeft()))
                : Component.translatable("menu.wrights.mine_scan_none");
        graphics.drawString(s.font(), marked, x, y, marks > 0 ? WrightsUi.SIZE : WrightsUi.MUTED, false);
        y += 16;
        tunnelY = y;
        drawSwitch(graphics, mouseX, mouseY, x, y, w, WrightsClientConfig.oreTunnel(),
                "menu.wrights.mine_tunnel", "menu.wrights.mine_tunnel_hint");
        return y + 16;
    }

    private void drawSwitch(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w, boolean on, String label, String hint) {
        String title = s.font().plainSubstrByWidth(Component.translatable(label).getString(), Math.max(8, w - WrightsUi.TOGGLE_LABEL));
        int hitW = Math.min(w, WrightsUi.TOGGLE_LABEL + s.font().width(title) + 2);
        boolean hover = WrightsUi.over(mouseX, mouseY, x, y, hitW, 12);
        WrightsUi.toggle(graphics, x, y, on, hover, true);
        if (WrightsUi.tipLabel(graphics, s.font(), x + WrightsUi.TOGGLE_LABEL, y + 2, title, WrightsUi.TEXT, mouseX, mouseY, true)) {
            tip = Component.translatable(hint);
        }
    }

    private boolean overSwitch(double mouseX, double mouseY, int y, String label) {
        if (y < 0) {
            return false;
        }
        int hitW = Math.min(bodyW, WrightsUi.TOGGLE_LABEL + s.font().width(Component.translatable(label)) + 2);
        return WrightsUi.over(mouseX, mouseY, bodyX, y, hitW, 12);
    }

    private int drawStepper(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w, String label, int value, IntConsumer set) {
        graphics.drawString(s.font(), Component.translatable(label), x, y + 3, WrightsUi.TEXT, false);
        int plusX = x + w - STEP_BOX;
        int numberW = 30;
        int minusX = plusX - numberW - STEP_BOX;
        boolean minusHover = WrightsUi.over(mouseX, mouseY, minusX, y, STEP_BOX, STEP_BOX);
        boolean plusHover = WrightsUi.over(mouseX, mouseY, plusX, y, STEP_BOX, STEP_BOX);
        WrightsUi.stepBox(graphics, s.font(), minusX, y, STEP_BOX, STEP_BOX, "-", minusHover, true);
        String text = Integer.toString(value);
        graphics.drawString(s.font(), text, minusX + STEP_BOX + (numberW - s.font().width(text)) / 2, y + 3, WrightsUi.SIZE, false);
        WrightsUi.stepBox(graphics, s.font(), plusX, y, STEP_BOX, STEP_BOX, "+", plusHover, true);
        steppers.add(new Stepper(minusX, plusX, y, value, set));
        return y + 18;
    }

    /** Left edge of style card {@code index}; the last card takes the pixels the division left over. */
    private int styleX(int index) {
        return bodyX + index * (styleWidth() + STYLE_GAP);
    }

    private int styleWidth() {
        return (bodyW - STYLE_GAP * 2) / 3;
    }

    private int styleRight(int index) {
        return index == 2 ? bodyX + bodyW : styleX(index) + styleWidth();
    }

    /** The style card under the mouse, or -1. */
    private int styleAt(double mouseX, double mouseY) {
        if (styleY < 0 || mouseY < styleY || mouseY >= styleY + STYLE_H) {
            return -1;
        }
        for (int i = 0; i < 3; i++) {
            if (mouseX >= styleX(i) && mouseX < styleRight(i)) {
                return i;
            }
        }
        return -1;
    }

    /** The module slot under the mouse, or -1. */
    private int slotAt(double mouseX, double mouseY) {
        if (slotsX < 0 || mouseY < slotsY || mouseY >= slotsY + SLOT) {
            return -1;
        }
        for (int i = 0; i < ControllerModules.SLOTS; i++) {
            int slotX = slotsX + i * (SLOT + SLOT_GAP);
            if (mouseX >= slotX && mouseX < slotX + SLOT) {
                return i;
            }
        }
        return -1;
    }

    private void drawChoice(GuiGraphics graphics, int mouseX, int mouseY, int index, boolean on, boolean enabled, String title) {
        int x = styleX(index);
        int w = styleRight(index) - x;
        WrightsUi.choice(graphics, x, styleY, w, STYLE_H, on, styleAt(mouseX, mouseY) == index, enabled);
        String label = s.font().plainSubstrByWidth(Component.translatable(title).getString(), Math.max(8, w - 12));
        int color = !enabled ? WrightsUi.DISABLED : on ? WrightsUi.TEXT : WrightsUi.MUTED;
        graphics.drawString(s.font(), label, x + 6, styleY + (STYLE_H - 8) / 2, color, false);
    }

    private int drawWrapped(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        for (var line : s.font().split(text, Math.max(20, width))) {
            graphics.drawString(s.font(), line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    boolean click(double mouseX, double mouseY) {
        int slot = slotAt(mouseX, mouseY);
        if (slot >= 0) {
            if (slot < fitted) {
                PacketDistributor.sendToServer(new BlueprintPayloads.ModuleEject(slot));
            }
            return true;
        }
        int style = styleAt(mouseX, mouseY);
        if (style >= 0) {
            // Find ores stays out of reach until the controller can scan.
            if (style != MineTool.ORES || MineTool.scannerReady()) {
                WrightsClientConfig.setMineStyle(style);
            }
            return true;
        }
        for (Stepper stepper : steppers) {
            if (mouseY < stepper.y() || mouseY >= stepper.y() + STEP_BOX) {
                continue;
            }
            if (mouseX >= stepper.minusX() && mouseX < stepper.minusX() + STEP_BOX) {
                stepper.set().accept(stepper.value() - WrightsUi.nudgeStep());
                return true;
            }
            if (mouseX >= stepper.plusX() && mouseX < stepper.plusX() + STEP_BOX) {
                stepper.set().accept(stepper.value() + WrightsUi.nudgeStep());
                return true;
            }
        }
        if (foldY >= 0 && WrightsUi.over(mouseX, mouseY, bodyX, foldY, bodyW, WrightsUi.FOLD_H)) {
            WrightsClientConfig.toggleFold(FOLD_MORE);
            return true;
        }
        if (overSwitch(mouseX, mouseY, tunnelY, "menu.wrights.mine_tunnel")) {
            WrightsClientConfig.setOreTunnel(!WrightsClientConfig.oreTunnel());
            return true;
        }
        if (overSwitch(mouseX, mouseY, voidY, "menu.wrights.mine_void")) {
            WrightsClientConfig.setMineVoid(!WrightsClientConfig.mineVoid());
            return true;
        }
        return false;
    }
}
