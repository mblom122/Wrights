package com.wrights.platform.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
/*import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
*///?}

/** The game's buttons and fields, drawn in {@code renderWidget} and told of the mouse in plain numbers in every game version. */
public final class Widgets {
    private Widgets() {}

    /** Presses a button as a click on it would. */
    public static void press(Button button) {
        //? if >=26.1 {
        /*button.onPress(new MouseButtonInfo(0, 0));
        *///?} else {
        button.onPress();
        //?}
    }

    /** A button that does something of its own. */
    public abstract static class Plain extends AbstractButton {
        protected Plain(int x, int y, int width, int height, Component message) {
            super(x, y, width, height, message);
        }

        //? if >=26.1 {
        /*private int held;
        private boolean twice;

        protected abstract void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);
        public abstract void onPress();

        @Override
        protected final void extractContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { renderWidget(graphics, mouseX, mouseY, partialTick); }
        @Override
        public final void onPress(InputWithModifiers input) { onPress(); }

        @Override
        public final boolean mouseClicked(MouseButtonEvent event, boolean twice) {
            this.held = event.modifiers();
            this.twice = twice;
            return mouseClicked(event.x(), event.y(), event.button());
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) { return super.mouseClicked(new MouseButtonEvent(mouseX, mouseY, new MouseButtonInfo(button, held)), twice); }
        // The game asks isMouseOver instead.
        protected boolean clicked(double mouseX, double mouseY) { return isActive() && isMouseOver(mouseX, mouseY); }
        *///?}
    }

    /** A button that runs what it is given. */
    public abstract static class Pressed extends Button {
        protected Pressed(int x, int y, int width, int height, Component message, OnPress press) {
            super(x, y, width, height, message, press, DEFAULT_NARRATION);
        }

        //? if >=26.1 {
        /*protected abstract void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

        @Override
        protected final void extractContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { renderWidget(graphics, mouseX, mouseY, partialTick); }
        *///?}
    }

    /** A text field. */
    public abstract static class Box extends EditBox {
        protected Box(Font font, int x, int y, int width, int height, Component message) {
            super(font, x, y, width, height, message);
        }

        //? if >=26.1 {
        /*private int held;
        private boolean twice;

        @Override
        public final void extractWidgetRenderState(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { renderWidget(graphics, mouseX, mouseY, partialTick); }
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { super.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick); }

        @Override
        public final void onClick(MouseButtonEvent event, boolean twice) {
            this.held = event.modifiers();
            this.twice = twice;
            onClick(event.x(), event.y());
        }

        public void onClick(double mouseX, double mouseY) { super.onClick(new MouseButtonEvent(mouseX, mouseY, new MouseButtonInfo(0, held)), twice); }
        *///?}
    }

    public abstract static class Slider extends AbstractSliderButton {
        protected Slider(int x, int y, int width, int height, Component message, double value) {
            super(x, y, width, height, message, value);
        }

        //? if >=26.1 {
        /*@Override
        public final void extractWidgetRenderState(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { renderWidget(graphics, mouseX, mouseY, partialTick); }
        public abstract void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);
        *///?}
    }
}
