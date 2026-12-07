package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;

/** The Mining page: style, box size and the void switch for Mining mode. */
final class MiningPanel {
    private static final int STEP_BOX = 14;

    private final WrightsMenuScreen s;

    /** One clickable -/+ pair drawn this frame. */
    private record Stepper(int minusX, int plusX, int y, int value, IntConsumer set) {
    }

    private final List<Stepper> steppers = new ArrayList<>();
    private int bodyX;
    private int bodyW;
    private int styleY = -1;
    private int styleW;
    private int voidY = -1;

    MiningPanel(WrightsMenuScreen s) {
        this.s = s;
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        steppers.clear();
        voidY = -1;
        int x = s.listX + 8;
        int w = Math.max(120, s.panelX + s.panelW - 28 - s.listX);
        bodyX = x;
        bodyW = w;
        int lineEnd = x + w;
        int y = s.panelY + 40;
        int gap = 6;
        boolean dig = MineTool.dig();
        graphics.drawString(s.font(), Component.translatable("menu.wrights.mining"), x, y, WrightsUi.COPPER, false);
        y += 14;

        WrightsUi.section(graphics, s.font(), x, y, "menu.wrights.mine_style", lineEnd);
        y += 12;
        styleY = y;
        styleW = (w - gap) / 2;
        drawChoice(graphics, mouseX, mouseY, x, y, styleW, 28, !dig, "hud.wrights.mine_quarry");
        drawChoice(graphics, mouseX, mouseY, x + styleW + gap, y, w - styleW - gap, 28, dig, "hud.wrights.mine_dig");
        y += 34;
        y = drawWrapped(graphics, Component.translatable(dig ? "menu.wrights.mine_dig_explain" : "menu.wrights.mine_quarry_explain"), x, y, w, WrightsUi.MUTED);
        y += 6;

        WrightsUi.sectionBreak(graphics, x, y, w);
        y += 8;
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
        graphics.drawString(s.font(), Component.translatable("menu.wrights.mine_step_hint"), x, y, 0xFF667480, false);
        y += 14;

        if (WrightsConfig.allowMineVoid()) {
            WrightsUi.sectionBreak(graphics, x, y, w);
            y += 8;
            WrightsUi.section(graphics, s.font(), x, y, "menu.wrights.mine_options", lineEnd);
            y += 14;
            voidY = y;
            boolean on = WrightsClientConfig.mineVoid();
            graphics.fill(x, y, x + 12, y + 12, 0xFF18222C);
            WrightsUi.border(graphics, x, y, 12, 12, on ? WrightsUi.COPPER : 0xFF3D4E5E);
            if (on) {
                graphics.fill(x + 3, y + 3, x + 9, y + 9, WrightsUi.COPPER);
            }
            graphics.drawString(s.font(), Component.translatable("menu.wrights.mine_void"), x + 16, y + 2, WrightsUi.TEXT, false);
            y += 16;
            y = drawWrapped(graphics, Component.translatable("menu.wrights.mine_void_hint"), x + 16, y, w - 16, WrightsUi.MUTED);
            y += 4;
        }

        // The key reminder is the first thing to go on a short window; it must not run under Use and Close.
        Component how = Component.translatable("menu.wrights.mine_how");
        int closeTop = s.closeButton != null && s.closeButton.visible ? s.closeButton.getY() - 6 : s.panelY + s.panelH - 28;
        if (y + 8 + s.font().split(how, Math.max(20, w)).size() * 10 <= closeTop) {
            WrightsUi.sectionBreak(graphics, x, y, w);
            y += 8;
            drawWrapped(graphics, how, x, y, w, WrightsUi.MUTED);
        }
    }

    private int drawStepper(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w, String label, int value, IntConsumer set) {
        graphics.drawString(s.font(), Component.translatable(label), x, y + 3, WrightsUi.TEXT, false);
        int plusX = x + w - STEP_BOX;
        int numberW = 30;
        int minusX = plusX - numberW - STEP_BOX;
        drawStepBox(graphics, mouseX, mouseY, minusX, y, "-");
        String text = Integer.toString(value);
        graphics.drawString(s.font(), text, minusX + STEP_BOX + (numberW - s.font().width(text)) / 2, y + 3, WrightsUi.SIZE, false);
        drawStepBox(graphics, mouseX, mouseY, plusX, y, "+");
        steppers.add(new Stepper(minusX, plusX, y, value, set));
        return y + 18;
    }

    private void drawStepBox(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, String mark) {
        boolean hover = mouseX >= x && mouseX < x + STEP_BOX && mouseY >= y && mouseY < y + STEP_BOX;
        graphics.fill(x, y, x + STEP_BOX, y + STEP_BOX, hover ? WrightsUi.CARD_HOVER : WrightsUi.CARD);
        WrightsUi.border(graphics, x, y, STEP_BOX, STEP_BOX, hover ? WrightsUi.COPPER : 0xFF3D4E5E);
        graphics.drawCenteredString(s.font(), mark, x + STEP_BOX / 2, y + 3, hover ? WrightsUi.TEXT : WrightsUi.MUTED);
    }

    private void drawChoice(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, int w, int h, boolean on, String title) {
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        WrightsUi.choice(graphics, x, y, w, h, on, hover);
        String label = s.font().plainSubstrByWidth(Component.translatable(title).getString(), Math.max(8, w - 12));
        graphics.drawString(s.font(), label, x + 6, y + (h - 8) / 2, on ? WrightsUi.TEXT : WrightsUi.MUTED, false);
    }

    private int drawWrapped(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        for (var line : s.font().split(text, Math.max(20, width))) {
            graphics.drawString(s.font(), line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    boolean click(double mouseX, double mouseY) {
        if (styleY >= 0 && mouseY >= styleY && mouseY < styleY + 28) {
            if (mouseX >= bodyX && mouseX < bodyX + styleW) {
                WrightsClientConfig.setMineStyle(MineTool.QUARRY);
                return true;
            }
            if (mouseX >= bodyX + styleW + 6 && mouseX < bodyX + bodyW) {
                WrightsClientConfig.setMineStyle(MineTool.DIG);
                return true;
            }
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
        if (voidY >= 0 && mouseY >= voidY && mouseY < voidY + 12 && mouseX >= bodyX
                && mouseX < bodyX + 16 + s.font().width(Component.translatable("menu.wrights.mine_void"))) {
            WrightsClientConfig.setMineVoid(!WrightsClientConfig.mineVoid());
            return true;
        }
        return false;
    }
}
