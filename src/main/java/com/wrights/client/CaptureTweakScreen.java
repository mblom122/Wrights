package com.wrights.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Shift+right-click tweak for New template: Two corners, Box, or Move.
 * Move stays locked until a box exists. Setting the second corner is still Shift+right-click on a block.
 */
public class CaptureTweakScreen extends WrightsScaledScreen {
    private static final int PAD = 8;
    private static final int ROW = 14;
    private static final int GAP = 4;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int choicesY;
    private Component tip;

    public CaptureTweakScreen() {
        super(Component.translatable("screen.wrights.capture_tweak_title"));
    }

    @Override
    protected void init() {
        Component done = Component.translatable("screen.wrights.done");
        int labelW = this.font.width(Component.translatable("hud.wrights.mode_corners"));
        labelW = Math.max(labelW, this.font.width(Component.translatable("hud.wrights.mode_box")));
        labelW = Math.max(labelW, this.font.width(Component.translatable("hud.wrights.mode_move")));
        labelW = Math.max(labelW, this.font.width(Component.translatable("screen.wrights.capture_tweak_style")));
        int btnW = this.font.width(done) + 14;
        panelW = WrightsUi.fitW(PAD * 2 + Math.max(labelW + 16, btnW), this.width);
        int rows = 1 + 1 + 3 + 1; // title, label, three styles, done
        panelH = WrightsUi.fitH(PAD + 12 + GAP + rows * (ROW + GAP) + PAD, this.height);
        panelX = WrightsUi.centerX(panelW, this.width);
        panelY = WrightsUi.centerY(panelH, this.height);
        choicesY = panelY + PAD + 12 + GAP + ROW + GAP;
        int doneY = choicesY + 3 * (ROW + GAP);
        addRenderableWidget(new WrightsButton(panelX + PAD, doneY, panelW - PAD * 2, ROW, done,
                button -> this.minecraft.setScreen(null)));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        WrightsUi.panel(graphics, panelX, panelY, panelW, panelH);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        tip = null;
        super.renderScaled(graphics, mouseX, mouseY, partialTick);
        int titleY = panelY + PAD;
        if (WrightsUi.tipLabel(graphics, this.font, panelX + PAD, titleY, this.title.getString(), WrightsUi.COPPER, mouseX, mouseY, true)) {
            tip = Component.translatable("screen.wrights.capture_tweak_hint");
        }
        graphics.drawString(this.font, Component.translatable("screen.wrights.capture_tweak_style"),
                panelX + PAD, choicesY - ROW - GAP + 3, WrightsUi.MUTED, false);
        WrightsClientState.CaptureStyle style = WrightsClientState.captureStyle;
        boolean canMove = WrightsClientState.hasBox();
        drawStyle(graphics, mouseX, mouseY, 0, style == WrightsClientState.CaptureStyle.CORNERS, true, "hud.wrights.mode_corners");
        drawStyle(graphics, mouseX, mouseY, 1, style == WrightsClientState.CaptureStyle.BOX, true, "hud.wrights.mode_box");
        drawStyle(graphics, mouseX, mouseY, 2, canMove && style == WrightsClientState.CaptureStyle.MOVE, canMove, "hud.wrights.mode_move");
        if (!canMove && hitRow(mouseX, mouseY, 2)) {
            tip = Component.translatable("hud.wrights.mode_move_need");
        }
        if (tip != null) {
            graphics.renderTooltip(this.font, this.font.split(tip, 220), mouseX, mouseY);
        }
    }

    private void drawStyle(GuiGraphics graphics, int mouseX, int mouseY, int index, boolean on, boolean enabled, String key) {
        int x = panelX + PAD;
        int y = choicesY + index * (ROW + GAP);
        int w = panelW - PAD * 2;
        boolean hover = hitRow(mouseX, mouseY, index);
        WrightsUi.choice(graphics, x, y, w, ROW, on, hover && enabled);
        String label = this.font.plainSubstrByWidth(Component.translatable(key).getString(), Math.max(8, w - 6));
        int color = on ? WrightsUi.TEXT : (enabled ? WrightsUi.MUTED : 0xFF5C6A74);
        graphics.drawCenteredString(this.font, label, x + w / 2, y + 3, color);
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (hitRow(mouseX, mouseY, 0)) {
                WrightsClientState.chooseCaptureStyle(WrightsClientState.CaptureStyle.CORNERS);
                return true;
            }
            if (hitRow(mouseX, mouseY, 1)) {
                WrightsClientState.chooseCaptureStyle(WrightsClientState.CaptureStyle.BOX);
                return true;
            }
            if (hitRow(mouseX, mouseY, 2)) {
                WrightsClientState.chooseCaptureStyle(WrightsClientState.CaptureStyle.MOVE);
                return true;
            }
        }
        return super.mouseClickedScaled(mouseX, mouseY, button);
    }

    private boolean hitRow(double mouseX, double mouseY, int index) {
        int x = panelX + PAD;
        int y = choicesY + index * (ROW + GAP);
        return mouseX >= x && mouseX < x + panelW - PAD * 2 && mouseY >= y && mouseY < y + ROW;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
