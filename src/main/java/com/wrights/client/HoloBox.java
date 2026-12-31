package com.wrights.client;

import com.wrights.platform.client.Draw;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A text field in the look of {@link HoloStyle}, used as the game's own. */
class HoloBox extends EditBox {
    /** From the edge of the field to the text. */
    private static final int PAD = 4;

    HoloBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
        setBordered(false);
        setTextColor(HoloStyle.TEXT);
    }

    @Override
    public int getInnerWidth() {
        return this.width - PAD * 2;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        super.onClick(mouseX - PAD, mouseY);
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        HoloDraw draw = new HoloDraw(graphics);
        draw.framed(getX(), getY(), this.width, this.height, 3, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID,
                isFocused() ? HoloStyle.CYAN : isHovered() ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
        Draw.flush(graphics);
        Draw.push(graphics);
        Draw.move(graphics, PAD, (this.height - 8) / 2, 0F);
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        Draw.pop(graphics);
    }
}
