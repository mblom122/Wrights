package com.wrights.client;

import com.wrights.platform.client.Draw;
import com.wrights.platform.client.OurScreen;
import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Wrights {@link Screen} with uniform high-GUI-scale shrink via {@link WrightsGuiScale}.
 * Subclasses override {@code *Scaled} methods; mouse coords are already remapped.
 *
 * <p>A page that calls {@link #fit} first in {@code init} is shrunk as much as it takes to show all of it. Its
 * {@code width} and {@code height} are then those of the larger page, and {@link #windowWidth} the window's own.
 */
public abstract class WrightsScaledScreen extends OurScreen {
    /** Free room round a page that fills the window. */
    static final int MARGIN = 8;

    /** How small the page is drawn from the window's corner, or 0 when it is drawn round the middle as {@link WrightsGuiScale} says. */
    private float shrink;
    /** What to show at the mouse once the page is drawn. */
    @Nullable
    private ItemStack itemTip;
    @Nullable
    private Component textTip;

    protected WrightsScaledScreen(Component title) {
        super(title);
    }

    /**
     * Makes room for a page that size.
     *
     * @param least the page is not shrunk below this for its height, as it can be scrolled
     */
    protected final void fit(int wide, int high, float least) {
        int windowW = this.minecraft.getWindow().getGuiScaledWidth();
        int windowH = this.minecraft.getWindow().getGuiScaledHeight();
        shrink = shrink(windowW, windowH, wide, high, WrightsGuiScale.factor(), least);
        this.width = (int) Math.ceil(windowW / shrink);
        this.height = (int) Math.ceil(windowH / shrink);
    }

    /** Draws the page as the window is, for one that shows where things are in it. */
    protected final void fillWindow() {
        shrink = 1F;
    }

    /** The largest scale, up to {@code most}, at which a page that size fits in the window. */
    static float shrink(int windowW, int windowH, int wide, int high, float most, float least) {
        float byWidth = (windowW - MARGIN * 2) / (float) wide;
        float byHeight = (windowH - MARGIN * 2) / (float) high;
        return Math.min(most, Math.min(byWidth, Math.max(least, byHeight)));
    }

    final int windowWidth() {
        return shrink == 0F ? this.width : this.minecraft.getWindow().getGuiScaledWidth();
    }

    final int windowHeight() {
        return shrink == 0F ? this.height : this.minecraft.getWindow().getGuiScaledHeight();
    }

    private double localX(double mouseX) {
        return shrink == 0F ? WrightsGuiScale.localX(mouseX, this.width) : mouseX / shrink;
    }

    private double localY(double mouseY) {
        return shrink == 0F ? WrightsGuiScale.localY(mouseY, this.height) : mouseY / shrink;
    }

    private double localDelta(double delta) {
        return shrink == 0F ? WrightsGuiScale.localDelta(delta) : delta / shrink;
    }

    /** The left edge of a page that leaves room for JEI on its right, if there is any. */
    protected final int besideJei(int wide) {
        return Math.max(4, Math.min((this.width - wide) / 2, Math.round(this.width - JeiPreview.JEI_LANE / shrink) - wide));
    }

    /** Where a part of the page is in the window. */
    public Rect2i jeiOnWindow(int x, int y, int wide, int high) {
        if (shrink == 0F) {
            return JeiPreview.shrunk(x, y, wide, high, this.width, this.height, WrightsGuiScale.factor());
        }
        return new Rect2i(Math.round(x * shrink), Math.round(y * shrink), Math.max(1, Math.round(wide * shrink)), Math.max(1, Math.round(high * shrink)));
    }

    /** Shows the item's own tip at the mouse, over the whole page and in its full size. */
    protected final void tip(ItemStack stack) {
        itemTip = stack;
    }

    /** Shows this at the mouse, over the whole page and in its full size. */
    protected final void tip(Component text) {
        textTip = text;
    }

    @Override
    public final void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int localX = (int) Math.floor(localX((double) mouseX));
        int localY = (int) Math.floor(localY((double) mouseY));
        if (shrink == 0F) {
            // Keep screen margins darkened when content is shrunk.
            if (WrightsGuiScale.active()) {
                graphics.fill(0, 0, this.width, this.height, 0xC0101010);
            }
            WrightsGuiScale.begin(graphics, this.width, this.height);
        } else {
            Draw.push(graphics);
            Draw.scale(graphics, shrink, shrink, 1F);
        }
        itemTip = null;
        textTip = null;
        try {
            renderScaled(graphics, localX, localY, partialTick);
        } finally {
            Draw.pop(graphics);
        }
        if (textTip != null) {
            Draw.tipLines(graphics, this.font, this.font.split(textTip, WrightsUi.TIP_W), mouseX, mouseY);
        } else if (itemTip != null) {
            Draw.tip(graphics, this.font, itemTip, mouseX, mouseY);
        }
    }

    /**
     * Draw the screen in logical (unscaled) coordinates. Default matches vanilla
     * {@link Screen#render}: background, then widgets.
     */
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        for (Renderable renderable : this.renderables) {
            Draw.widget(graphics, renderable, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public final boolean mouseClicked(double mouseX, double mouseY, int button) {
        return mouseClickedScaled(
                localX(mouseX),
                localY(mouseY),
                button);
    }

    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public final boolean mouseReleased(double mouseX, double mouseY, int button) {
        return mouseReleasedScaled(
                localX(mouseX),
                localY(mouseY),
                button);
    }

    protected boolean mouseReleasedScaled(double mouseX, double mouseY, int button) {
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public final boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return mouseDraggedScaled(
                localX(mouseX),
                localY(mouseY),
                button,
                localDelta(dragX),
                localDelta(dragY));
    }

    protected boolean mouseDraggedScaled(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return mouseScrolledScaled(
                localX(mouseX),
                localY(mouseY),
                scrollX,
                scrollY);
    }

    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /**
     * While a text field is in use every key is the screen's, as on Minecraft's own screens with a search field.
     * JEI is asked about a key the screen lets go of: with the mouse on an item it would set a bookmark on A, or
     * open a recipe on R, and the letter would never be written.
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return super.keyPressed(keyCode, scanCode, modifiers) || getFocused() instanceof EditBox box && box.canConsumeInput();
    }
}
