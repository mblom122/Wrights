package com.wrights.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import com.wrights.platform.client.Widgets;

public class WrightsButton extends Widgets.Pressed {
    private final boolean danger;
    private boolean picked;
    private boolean primary;

    public void setPicked(boolean picked) {
        this.picked = picked;
    }

    /** Marks the one button that starts what the page is about; it is drawn bright. */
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
        super(x, y, width, height, message, onPress);
        this.danger = danger;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.Kind kind = this.danger ? WrightsUi.Kind.DANGER : this.primary ? WrightsUi.Kind.PRIMARY : WrightsUi.Kind.NORMAL;
        WrightsUi.button(graphics, getX(), getY(), this.width, this.height, getMessage(), this.picked, this.isHovered(), kind, this.active);
    }
}
