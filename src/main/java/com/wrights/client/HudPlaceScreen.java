package com.wrights.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.platform.client.Draw;

/** Drag the hint and the toast, or snap the selected one to a side. */
public class HudPlaceScreen extends WrightsScaledScreen {
    private static final int HINT_H = 36;

    private boolean hints = true;
    private int dragging;
    private int grabX;
    private int grabY;
    private int hintX;
    private int hintY;
    private int hintW;
    private int toastX;
    private int toastY;
    private int toastW;

    private final net.minecraft.client.gui.screens.Screen from;

    /** Goes back to {@code from} afterwards. */
    public HudPlaceScreen(net.minecraft.client.gui.screens.Screen from) {
        super(Component.translatable("screen.wrights.hud_place_title"));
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
            WrightsClientConfig.setHudSpot(hints, spot);
        }));
        return x + width + 4;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        int barW = Math.min(182, this.width - 16);
        int barX = (this.width - barW) / 2;
        int barY = this.height - 22;
        WrightsUi.hudPanel(graphics, barX, barY, barW, 20, HoloStyle.EDGE, 1F);
        Draw.centered(graphics, this.font, Component.translatable("screen.wrights.hud_hotbar"), this.width / 2, barY + 6, HoloStyle.MUTED);
        place();
        int actionY = this.height - 68;
        boolean covered = inside(this.width / 2, actionY + 4, hintX, hintY - 6, hintW, HINT_H + 12)
                || inside(this.width / 2, actionY + 4, toastX, toastY - 6, toastW, WrightsHud.sampleToastHeight() + 12);
        if (!covered) {
            Draw.centered(graphics, this.font, Component.translatable("screen.wrights.hud_action"), this.width / 2, actionY, HoloStyle.MUTED);
        }
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        place();
        WrightsHud.drawSampleHint(graphics, this.minecraft, hintX, hintY, hintW);
        WrightsHud.drawSampleToast(graphics, this.minecraft, toastX, toastY, toastW);
        int sx = hints ? hintX : toastX;
        int sy = hints ? hintY : toastY;
        int sw = hints ? hintW : toastW;
        int sh = hints ? HINT_H : WrightsHud.sampleToastHeight();
        WrightsUi.border(graphics, sx - 2, sy - 2, sw + 4, sh + 4, HoloStyle.CYAN);
        for (Renderable renderable : this.renderables) {
            Draw.widget(graphics, renderable, mouseX, mouseY, partialTick);
        }
        help(graphics, this.font, Component.translatable(hints ? "screen.wrights.hud_moving_hints" : "screen.wrights.hud_moving_toast"), Component.translatable("screen.wrights.hud_place_hint"));
    }

    /** What is moved and how, on a dark field so that it can be read over what is moved. */
    static void help(GuiGraphics graphics, net.minecraft.client.gui.Font font, Component moving, Component hint) {
        var lines = font.split(hint, 228);
        WrightsUi.inset(graphics, 8, 29, 240, 18 + lines.size() * 10);
        Draw.text(graphics, font, moving, 14, 33, HoloStyle.TEXT, false);
        int y = 44;
        for (var line : lines) {
            Draw.text(graphics, font, line, 14, y, HoloStyle.LIGHT_CYAN, false);
            y += 10;
        }
    }

    private void place() {
        hintW = WrightsHud.sampleHintWidth(this.minecraft);
        toastW = WrightsHud.sampleToastWidth(this.minecraft);
        hintX = HudAnchor.hintX(this.width, hintW);
        hintY = HudAnchor.hintY(this.height, HINT_H);
        toastX = HudAnchor.toastX(this.width, toastW);
        toastY = HudAnchor.toastY(this.height, WrightsHud.sampleToastHeight());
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
        if (inside(mouseX, mouseY, hintX, hintY, hintW, HINT_H)) {
            hints = true;
            dragging = 1;
            grabX = (int) mouseX - hintX;
            grabY = (int) mouseY - hintY;
            return true;
        }
        if (inside(mouseX, mouseY, toastX, toastY, toastW, WrightsHud.sampleToastHeight())) {
            hints = false;
            dragging = 2;
            grabX = (int) mouseX - toastX;
            grabY = (int) mouseY - toastY;
            return true;
        }
        return false;
    }

    @Override
    protected boolean mouseDraggedScaled(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && dragging != 0) {
            boolean hint = dragging == 1;
            int boxW = hint ? hintW : toastW;
            int boxH = hint ? HINT_H : WrightsHud.sampleToastHeight();
            int left = (int) mouseX - grabX;
            int top = (int) mouseY - grabY;
            WrightsClientConfig.setHudCustom(hint, HudAnchor.fraction(left + boxW / 2, this.width), HudAnchor.fraction(top + boxH / 2, this.height));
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
