package com.wrights.client;

import com.wrights.platform.client.Draw;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * A line of text in a box that may be too narrow for it. Text that fits stands still. Text that does not slides
 * slowly to its end and starts again, with a short rest at both ends, and is cut cleanly at the edges of the box,
 * so it never runs over what stands beside it.
 */
final class Marquee {
    /** How long the text rests at its start and at its end, in milliseconds. */
    static final long REST = 1500L;
    /** Pixels a second. */
    static final int SPEED = 24;

    private Marquee() {
    }

    /**
     * How far the text is moved to the left at this moment.
     *
     * @return 0 when the text fits, else from 0 to the part of the text that does not fit
     */
    static int offset(int textWidth, int boxWidth, long millis) {
        int over = textWidth - boxWidth;
        if (over <= 0) {
            return 0;
        }
        long slide = over * 1000L / SPEED;
        long at = Math.floorMod(millis, REST + slide + REST);
        if (at < REST) {
            return 0;
        }
        return at < REST + slide ? (int) ((at - REST) * SPEED / 1000L) : over;
    }

    /** Whether the text is wider than its box, and so moves. Such a text is given in full in a tooltip too. */
    static boolean moves(Font font, Component text, int boxWidth) {
        return font.width(text) > boxWidth;
    }

    /** Draws the text in a box {@code width} wide with its left edge at {@code x}. Nothing is drawn outside the box. */
    static void draw(GuiGraphics graphics, Font font, Component text, int x, int y, int width, int color, long millis) {
        if (width <= 0) {
            return;
        }
        int offset = offset(font.width(text), width, millis);
        graphics.enableScissor(x, y - 1, x + width, y + font.lineHeight + 1);
        Draw.text(graphics, font, text, x - offset, y, color, false);
        graphics.disableScissor();
    }
}
