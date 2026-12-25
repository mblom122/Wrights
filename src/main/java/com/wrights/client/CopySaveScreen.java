package com.wrights.client;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads;

/** Gives the copy in hand a name and saves it as a blueprint. The copy stays in hand as it is, saved or not. */
final class CopySaveScreen extends WrightsScaledScreen {
    static final int LONGEST = 48;

    /** Where everything goes on a screen that size. */
    record Layout(Area panel, Area name, Area save, Area cancel) {
        static Layout of(int guiW, int guiH) {
            int w = Math.min(260, guiW - 8);
            int h = 112;
            int x = (guiW - w) / 2;
            int y = (guiH - h) / 2;
            int half = (w - 28) / 2;
            return new Layout(new Area(x, y, w, h), new Area(x + 12, y + 42, w - 24, 20),
                    new Area(x + 12, y + h - 32, half, 20), new Area(x + 16 + half, y + h - 32, w - 28 - half, 20));
        }
    }

    private Layout layout;
    private EditBox name;
    private HoloDraw draw;

    CopySaveScreen() {
        super(Component.translatable("screen.wrights.copy_save"));
    }

    @Override
    protected void init() {
        layout = Layout.of(this.width, this.height);
        // A new window size keeps what is written.
        String written = name == null ? WrightsClientState.buildName : name.getValue();
        boolean first = name == null;
        Area at = layout.name();
        name = new EditBox(this.font, at.x() + 5, at.y() + 6, at.w() - 10, 10, Component.translatable("screen.wrights.copy_save_name"));
        name.setBordered(false);
        name.setMaxLength(LONGEST);
        name.setValue(written);
        addWidget(name);
        addRenderableWidget(new Choice(layout.save(), "screen.wrights.save", true, this::save));
        addRenderableWidget(new Choice(layout.cancel(), "screen.wrights.cancel", false, this::onClose));
        setInitialFocus(name);
        if (first) {
            // Marked, so that it can be written over.
            name.moveCursorToEnd(false);
            name.setHighlightPos(0);
        }
    }

    private void save() {
        PacketDistributor.sendToServer(new BlueprintPayloads.KeepCopy(name.getValue()));
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (getFocused() == name && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            save();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!WrightsGuiScale.active()) {
            graphics.fillGradient(0, 0, this.width, this.height, HoloStyle.DIM_TOP, HoloStyle.DIM_BOTTOM);
        }
        draw = new HoloDraw(graphics);
        Area at = layout.panel();
        draw.glow(at.x(), at.y(), at.w(), at.h(), 6, HoloStyle.CYAN);
        draw.framed(at.x(), at.y(), at.w(), at.h(), 6, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        graphics.flush();
        float middle = at.x() + at.w() / 2F;
        draw.centered(this.title, middle, at.y() + 11, at.w() - 24, 1F, HoloStyle.TEXT);
        draw.centered(Component.translatable("screen.wrights.copy_save_about"), middle, at.y() + 26, at.w() - 24, 1F, HoloStyle.LIGHT_CYAN);
        Area field = layout.name();
        draw.framed(field.x(), field.y(), field.w(), field.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.EDGE);
        graphics.flush();
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderScaled(graphics, mouseX, mouseY, partialTick);
        name.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class Choice extends AbstractButton {
        private final boolean main;
        private final Runnable press;

        Choice(Area at, String key, boolean main, Runnable press) {
            super(at.x(), at.y(), at.w(), at.h(), Component.translatable(key));
            this.main = main;
            this.press = press;
        }

        @Override
        public void onPress() {
            press.run();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean lit = isHoveredOrFocused();
            if (main) {
                draw.framed(getX(), getY(), getWidth(), getHeight(), 3, HoloStyle.CYAN, HoloStyle.CYAN, lit ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            } else {
                draw.button(getX(), getY(), getWidth(), getHeight(), false, lit);
            }
            graphics.flush();
            draw.centered(getMessage(), getX() + getWidth() / 2F, getY() + 6, getWidth() - 6, 1F, main ? HoloStyle.DARK_TEXT : HoloStyle.LIGHT_CYAN);
            graphics.flush();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
