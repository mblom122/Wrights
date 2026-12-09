package com.wrights.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public class WrightsButton extends Button {
    private final boolean danger;
    private boolean picked;
    private boolean primary;

    public void setPicked(boolean picked) {
        this.picked = picked;
    }

    /** Marks the one button that starts what the page is about; it is drawn filled in copper. */
    public WrightsButton setPrimary(boolean primary) {
        this.primary = primary;
        return this;
    }

    public void setShown(boolean shown) {
        this.visible = shown;
        this.active = shown;
    }

    public WrightsButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        this(x, y, width, height, message, onPress, false);
    }

    public WrightsButton(int x, int y, int width, int height, Component message, OnPress onPress, boolean danger) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.danger = danger;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int x = getX();
        int y = getY();
        if (this.picked) {
            // A button that stays lit (a tab, an open menu) reads as selected, not as an action.
            WrightsUi.choice(graphics, x, y, this.width, this.height, true, this.isHovered(), this.active);
            String shown = font.plainSubstrByWidth(getMessage().getString(), Math.max(4, this.width - 2));
            graphics.drawString(font, shown, x + (this.width - font.width(shown)) / 2, y + (this.height - 8) / 2,
                    this.active ? WrightsUi.TEXT : WrightsUi.DISABLED, false);
            return;
        }
        WrightsUi.Kind kind = this.danger ? WrightsUi.Kind.DANGER : this.primary ? WrightsUi.Kind.PRIMARY : WrightsUi.Kind.NORMAL;
        WrightsUi.button(graphics, font, x, y, this.width, this.height, getMessage(), this.isHovered(), kind, this.active);
    }
}
