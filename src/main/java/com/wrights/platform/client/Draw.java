package com.wrights.platform.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Drawing on the screen. From 26.1 the screen is flat: what is drawn later is on top, and a depth above zero
 * begins a new layer. A colour without alpha is solid, as it always was in 1.21.1.
 */
public final class Draw {
    private Draw() {}

    //? if >=26.1 {
    /*public static void push(GuiGraphics graphics) { graphics.pose().pushMatrix(); }
    public static void pop(GuiGraphics graphics) { graphics.pose().popMatrix(); }

    public static void move(GuiGraphics graphics, double x, double y, double depth) {
        if (depth > 0) {
            graphics.nextStratum();
        }
        graphics.pose().translate((float) x, (float) y);
    }

    public static void scale(GuiGraphics graphics, float x, float y, float depth) { graphics.pose().scale(x, y); }
    public static void flush(GuiGraphics graphics) { }

    private static int solid(int colour) { return (colour & 0xFC000000) == 0 ? colour | 0xFF000000 : colour; }

    public static int text(GuiGraphics graphics, Font font, String text, int x, int y, int colour, boolean shadow) {
        graphics.text(font, text, x, y, solid(colour), shadow);
        return x + font.width(text);
    }

    public static int text(GuiGraphics graphics, Font font, Component text, int x, int y, int colour, boolean shadow) {
        graphics.text(font, text, x, y, solid(colour), shadow);
        return x + font.width(text);
    }

    public static int text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour, boolean shadow) {
        graphics.text(font, text, x, y, solid(colour), shadow);
        return x + font.width(text);
    }

    public static void centered(GuiGraphics graphics, Font font, String text, int x, int y, int colour) { graphics.centeredText(font, text, x, y, solid(colour)); }
    public static void centered(GuiGraphics graphics, Font font, Component text, int x, int y, int colour) { graphics.centeredText(font, text, x, y, solid(colour)); }
    public static void centered(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour) { graphics.centeredText(font, text, x, y, solid(colour)); }
    public static void outline(GuiGraphics graphics, int x, int y, int width, int height, int colour) { graphics.outline(x, y, width, height, colour); }
    *///?} else {
    public static void push(GuiGraphics graphics) { graphics.pose().pushPose(); }
    public static void pop(GuiGraphics graphics) { graphics.pose().popPose(); }
    public static void move(GuiGraphics graphics, double x, double y, double depth) { graphics.pose().translate(x, y, depth); }
    public static void scale(GuiGraphics graphics, float x, float y, float depth) { graphics.pose().scale(x, y, depth); }
    /** Draws at once what is waiting, so that what follows lies over it. */
    public static void flush(GuiGraphics graphics) { graphics.flush(); }

    /** Returns where the text ends. */
    public static int text(GuiGraphics graphics, Font font, String text, int x, int y, int colour, boolean shadow) { return graphics.drawString(font, text, x, y, colour, shadow); }
    public static int text(GuiGraphics graphics, Font font, Component text, int x, int y, int colour, boolean shadow) { return graphics.drawString(font, text, x, y, colour, shadow); }
    public static int text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour, boolean shadow) { return graphics.drawString(font, text, x, y, colour, shadow); }
    public static void centered(GuiGraphics graphics, Font font, String text, int x, int y, int colour) { graphics.drawCenteredString(font, text, x, y, colour); }
    public static void centered(GuiGraphics graphics, Font font, Component text, int x, int y, int colour) { graphics.drawCenteredString(font, text, x, y, colour); }
    public static void centered(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour) { graphics.drawCenteredString(font, text, x, y, colour); }
    public static void outline(GuiGraphics graphics, int x, int y, int width, int height, int colour) { graphics.renderOutline(x, y, width, height, colour); }
    //?}

    public static int text(GuiGraphics graphics, Font font, String text, int x, int y, int colour) { return text(graphics, font, text, x, y, colour, true); }
    public static int text(GuiGraphics graphics, Font font, Component text, int x, int y, int colour) { return text(graphics, font, text, x, y, colour, true); }
    public static int text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour) { return text(graphics, font, text, x, y, colour, true); }
}
