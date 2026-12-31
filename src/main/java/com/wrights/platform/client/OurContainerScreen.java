package com.wrights.platform.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
//? if >=26.1 {
/*import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.inventory.Slot;
*///?}

/** A screen of ours with item slots. As {@link OurScreen}; what the mouse is over is told by {@code renderTooltip}, which the screen calls itself. */
public abstract class OurContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected OurContainerScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    //? if >=26.1 {
    /*// The game's own can only be set while it is made, and ours follow the window.
    protected int imageWidth = 176;
    protected int imageHeight = 166;
    private int held;
    private boolean twice;
    private int overX;
    private int overY;

    @Override
    protected void init() {
        super.init();
        this.leftPos = (this.width - this.imageWidth) / 2;
        this.topPos = (this.height - this.imageHeight) / 2;
    }

    @Override
    public int getImageWidth() { return this.imageWidth; }
    @Override
    public int getImageHeight() { return this.imageHeight; }
    @Override
    public int getXSize() { return this.imageWidth; }
    @Override
    public int getYSize() { return this.imageHeight; }

    @Override
    public final void extractBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }

    @Override
    public final void extractRenderState(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { render(graphics, mouseX, mouseY, partialTick); }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        renderBg(graphics, partialTick, mouseX, mouseY);
    }

    protected abstract void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY);
    public void renderTransparentBackground(GuiGraphics graphics) { extractTransparentBackground(graphics); }

    @Override
    protected final void extractLabels(GuiGraphics graphics, int mouseX, int mouseY) { renderLabels(graphics, mouseX, mouseY); }
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) { super.extractLabels(graphics, mouseX, mouseY); }

    @Override
    protected final void extractSlot(GuiGraphics graphics, Slot slot, int mouseX, int mouseY) {
        this.overX = mouseX;
        this.overY = mouseY;
        renderSlot(graphics, slot);
    }

    protected void renderSlot(GuiGraphics graphics, Slot slot) { super.extractSlot(graphics, slot, overX, overY); }

    // The screen calls renderTooltip itself.
    @Override
    protected final void extractTooltip(GuiGraphics graphics, int mouseX, int mouseY) { }

    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        var at = Draw.onWindow(graphics, mouseX, mouseY);
        super.extractTooltip(graphics, at.x, at.y);
    }

    @Override
    protected final boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) { return hasClickedOutside(mouseX, mouseY, left, top, 0); }

    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return mouseX < left || mouseY < top || mouseX >= left + this.imageWidth || mouseY >= top + this.imageHeight;
    }

    @Override
    public final boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        this.held = event.modifiers();
        this.twice = twice;
        return mouseClicked(event.x(), event.y(), event.button());
    }

    @Override
    public final boolean mouseReleased(MouseButtonEvent event) {
        this.held = event.modifiers();
        return mouseReleased(event.x(), event.y(), event.button());
    }

    @Override
    public final boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        this.held = event.modifiers();
        return mouseDragged(event.x(), event.y(), event.button(), dragX, dragY);
    }

    private MouseButtonEvent event(double x, double y, int button) { return new MouseButtonEvent(x, y, new MouseButtonInfo(button, held)); }
    public boolean mouseClicked(double mouseX, double mouseY, int button) { return super.mouseClicked(event(mouseX, mouseY, button), twice); }
    public boolean mouseReleased(double mouseX, double mouseY, int button) { return super.mouseReleased(event(mouseX, mouseY, button)); }
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) { return super.mouseDragged(event(mouseX, mouseY, button), dragX, dragY); }

    @Override
    public final boolean keyPressed(KeyEvent event) { return keyPressed(event.key(), event.scancode(), event.modifiers()); }
    public boolean keyPressed(int key, int scanCode, int modifiers) { return super.keyPressed(new KeyEvent(key, scanCode, modifiers)); }

    @Override
    public final boolean charTyped(CharacterEvent event) { return Character.isBmpCodePoint(event.codepoint()) ? charTyped((char) event.codepoint(), 0) : super.charTyped(event); }
    public boolean charTyped(char letter, int modifiers) { return super.charTyped(new CharacterEvent(letter)); }
    *///?}
}
