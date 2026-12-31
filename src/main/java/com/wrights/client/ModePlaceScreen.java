package com.wrights.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.platform.client.Draw;

/** Drag the Ctrl/Shift mode menu, or snap it to a side. */
public class ModePlaceScreen extends WrightsScaledScreen {
    private int dragging;
    private int grabX;
    private int grabY;
    private int boxX;
    private int boxY;
    private int boxW;
    private int boxH;
    private float scale = 1F;

    private final net.minecraft.client.gui.screens.Screen from;

    /** Goes back to {@code from} afterwards. */
    public ModePlaceScreen(net.minecraft.client.gui.screens.Screen from) {
        super(Component.translatable("screen.wrights.mode_place_title"));
        this.from = from;
    }

    @Override
    protected void init() {
        fillWindow();
        int x = 8;
        int y = 8;
        x = addSpot(x, y, "screen.wrights.hud_top", HudAnchor.TOP);
        x = addSpot(x, y, "screen.wrights.hud_bottom", HudAnchor.BOTTOM);
        x = addSpot(x, y, "screen.wrights.hud_left", HudAnchor.LEFT);
        x = addSpot(x, y, "screen.wrights.hud_right", HudAnchor.RIGHT);
        addSpot(x, y, "screen.wrights.hud_center", HudAnchor.CENTER);
        int doneW = this.font.width(Component.translatable("screen.wrights.hud_done")) + 16;
        addRenderableWidget(new WrightsButton(this.width - doneW - 8, 8, doneW, 18, Component.translatable("screen.wrights.hud_done"), button -> onClose()).setPrimary(true));
    }

    private int addSpot(int x, int y, String key, int spot) {
        Component label = Component.translatable(key);
        int width = this.font.width(label) + 14;
        addRenderableWidget(new WrightsButton(x, y, width, 18, label, button -> {
            dragging = 0;
            WrightsClientConfig.setHudModeSpot(spot);
        }));
        return x + width + 4;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        int barW = Math.min(HudAnchor.HOTBAR_WIDTH, this.width - 16);
        int barX = (this.width - barW) / 2;
        int barY = this.height - 22;
        WrightsUi.hudPanel(graphics, barX, barY, barW, 20, HoloStyle.EDGE, 1F);
        Draw.centered(graphics, this.font, Component.translatable("screen.wrights.hud_hotbar"), this.width / 2, barY + 6, HoloStyle.MUTED);
        Draw.centered(graphics, this.font, Component.translatable("screen.wrights.hud_action"), this.width / 2, this.height - 68, HoloStyle.MUTED);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        place();
        Draw.push(graphics);
        Draw.move(graphics, boxX, boxY, 0F);
        Draw.scale(graphics, scale, scale, 1F);
        WrightsHud.drawSampleModeMenu(graphics, this.minecraft, 0, 0, WrightsHud.sampleModeMenuWidth(this.minecraft), WrightsHud.sampleModeMenuHeight(this.minecraft));
        Draw.pop(graphics);
        WrightsUi.border(graphics, boxX - 2, boxY - 2, boxW + 4, boxH + 4, HoloStyle.CYAN);
        for (Renderable renderable : this.renderables) {
            Draw.widget(graphics, renderable, mouseX, mouseY, partialTick);
        }
        HudPlaceScreen.help(graphics, this.font, Component.translatable("screen.wrights.mode_place_moving"), Component.translatable("screen.wrights.mode_place_hint"));
    }

    private void place() {
        // Lower than the window, so that it does not start under the buttons.
        scale = Math.min(1F, (this.height - 86) / (float) WrightsHud.sampleModeMenuHeight(this.minecraft));
        boxW = Math.round(WrightsHud.sampleModeMenuWidth(this.minecraft) * scale);
        boxH = Math.round(WrightsHud.sampleModeMenuHeight(this.minecraft) * scale);
        boxX = HudAnchor.modeX(this.width, boxW);
        boxY = HudAnchor.modeY(this.height, boxH);
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (button == 0 && super.mouseClickedScaled(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        place();
        if (inside(mouseX, mouseY, boxX, boxY, boxW, boxH)) {
            dragging = 1;
            grabX = (int) mouseX - boxX;
            grabY = (int) mouseY - boxY;
            return true;
        }
        return false;
    }

    @Override
    protected boolean mouseDraggedScaled(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && dragging != 0) {
            int left = (int) mouseX - grabX;
            int top = (int) mouseY - grabY;
            WrightsClientConfig.setHudModeCustom(
                    HudAnchor.fraction(left + boxW / 2, this.width),
                    HudAnchor.fraction(top + boxH / 2, this.height));
            return true;
        }
        return super.mouseDraggedScaled(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedScaled(double mouseX, double mouseY, int button) {
        if (button == 0 && dragging != 0) {
            dragging = 0;
            WrightsClientConfig.save();
            return true;
        }
        return super.mouseReleasedScaled(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        WrightsClientConfig.save();
        if (this.minecraft != null) {
            this.minecraft.setScreen(from);
            return;
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }
}
