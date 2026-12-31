package com.wrights.platform.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
/*import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
*///?}

/**
 * A page of ours. It draws itself in {@code render}, its background too, and hears the mouse and the keys in plain numbers.
 * Newer game versions draw the background apart, and tell of the mouse and the keys in another way.
 */
public abstract class OurScreen extends Screen {
    protected OurScreen(Component title) {
        super(title);
    }

    //? if >=26.1 {
    /*private int held;
    private boolean twice;

    // The page draws it itself, in render.
    @Override
    public final void extractBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }

    @Override
    public final void extractRenderState(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { render(graphics, mouseX, mouseY, partialTick); }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { super.extractBackground(graphics, mouseX, mouseY, partialTick); }

    @Override
    public final void resize(int width, int height) { resize(this.minecraft, width, height); }
    public void resize(Minecraft minecraft, int width, int height) { super.resize(width, height); }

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
