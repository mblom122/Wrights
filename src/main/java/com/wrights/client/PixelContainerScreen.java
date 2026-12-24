package com.wrights.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * A container screen in the pixel-art style: draws the screen texture and lets subclasses draw on it,
 * shrunk at high GUI scales like the other Wrights screens ({@link WrightsGuiScale}). Mouse
 * coordinates handed to the subclass are already in the screen's own (unshrunk) space.
 */
public abstract class PixelContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected PixelContainerScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    /** Text for the help line along the bottom, for what is under the mouse; null for the screen's default. */
    protected Component helpAt(int mouseX, int mouseY) {
        return null;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (WrightsGuiScale.active()) {
            graphics.fill(0, 0, this.width, this.height, 0xC0101010);
        }
        int localX = WrightsGuiScale.localX(mouseX, this.width);
        int localY = WrightsGuiScale.localY(mouseY, this.height);
        WrightsGuiScale.begin(graphics, this.width, this.height);
        try {
            super.render(graphics, localX, localY, partialTick);
            renderOver(graphics, localX, localY, partialTick);
            renderTips(graphics, localX, localY);
        } finally {
            WrightsGuiScale.end(graphics);
        }
    }

    /** Drawn after the slots and items, before tooltips. */
    protected void renderOver(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    /** Tooltips; by default the hovered slot's. */
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // Titles are part of the texture.
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double x = WrightsGuiScale.localX(mouseX, this.width);
        double y = WrightsGuiScale.localY(mouseY, this.height);
        return clicked(x, y, button) || super.mouseClicked(x, y, button);
    }

    /** A click in screen space; true when it was used. */
    protected boolean clicked(double mouseX, double mouseY, int button) {
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height), button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height), button,
                WrightsGuiScale.localDelta(dragX), WrightsGuiScale.localDelta(dragY));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height), scrollX, scrollY);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return mouseX < left || mouseY < top || mouseX >= left + imageWidth || mouseY >= top + imageHeight;
    }

    /** Shows only what is drawn in that area, until {@code disableScissor}. The game clips in window coordinates, without the screen's own shrinking. */
    protected void clip(GuiGraphics graphics, float x, float y, float w, float h) {
        float factor = WrightsGuiScale.factor();
        float midX = this.width / 2F;
        float midY = this.height / 2F;
        graphics.enableScissor(Math.round((x - midX) * factor + midX), Math.round((y - midY) * factor + midY),
                Math.round((x + w - midX) * factor + midX), Math.round((y + h - midY) * factor + midY));
    }

    /** One of the recipes an assembler can make: its item, a lock over it while it is not researched, and how many are finished. */
    static void recipeTile(HoloDraw draw, net.minecraft.world.item.ItemStack makes, float x, float y, boolean chosen, boolean hover, boolean locked, int finished) {
        recipeTile(draw, makes, x, y, chosen, hover, locked, finished, HoloStyle.LIGHT_CYAN);
    }

    /** @param number in the lower right corner, or 0 for none */
    static void recipeTile(HoloDraw draw, net.minecraft.world.item.ItemStack makes, float x, float y, boolean chosen, boolean hover, boolean locked, int number, int color) {
        int size = RecipeShelf.TILE;
        draw.framed(x, y, size, size, 2, chosen ? HoloStyle.ON_FILL : HoloStyle.PANEL_SOLID, chosen ? HoloStyle.ON_FILL : HoloStyle.PANEL_SOLID,
                chosen ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
        draw.item(makes, x + size / 2F, y + size / 2F, size - 3);
        draw.graphics.pose().pushPose();
        draw.graphics.pose().translate(0F, 0F, 200F);
        if (locked) {
            draw.rect(x + 1, y + 1, size - 2, size - 2, 0xC80A0C14);
            draw.lock(x + 4.5F, y + 5);
        } else if (number > 0) {
            Component count = Component.literal(String.valueOf(number));
            draw.text(count, x + size - 1 - Math.min(size - 2, draw.font.width(count) * 0.6F), y + size - 7, size - 2, 0.6F, color);
        }
        draw.graphics.flush();
        draw.graphics.pose().popPose();
    }

    protected void click() {
        if (minecraft != null) {
            UiSounds.play(com.wrights.sound.ModSounds.UI_CLICK);
        }
    }

    protected void button(int id) {
        send(id);
        click();
    }

    /** A button without the click, for one the server answers with a sound of its own. */
    protected void send(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }
}
