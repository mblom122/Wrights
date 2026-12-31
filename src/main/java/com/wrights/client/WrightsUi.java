package com.wrights.client;

import com.wrights.platform.client.Draw;
import java.text.NumberFormat;

import org.joml.Vector3f;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The look of the pages that are laid out by hand: windows, buttons, switches, lists and slots, in the colours of {@link HoloStyle}. */
public final class WrightsUi {
    /** The anchor block, in the world and in the pages. */
    public static final int BLUE = 0xFF7EB6FF;
    /** Selected cell outline in layer grids. */
    public static final int SELECT = 0xFFF2D48A;
    /** Box / volume size text (e.g. {@code 64 x 129 x 129}). Always use this for dimension triples. */
    public static final int SIZE = BLUE;
    /** A block that is bound, or a second line that is not a warning. */
    public static final int TEAL = 0xFF5ED0C4;

    /** Height of the title {@link #titlePlate} draws, measured from the top of the panel. */
    public static final int PLATE_H = 24;
    /** Width of the switch {@link #toggle} draws; its label starts {@link #TOGGLE_LABEL} px from its left edge. */
    public static final int TOGGLE_W = 20;
    public static final int TOGGLE_LABEL = TOGGLE_W + 6;
    /** Widest a wrapped tooltip gets. */
    public static final int TIP_W = 240;
    /** How far the corners of a window, and of the parts in it, are cut. */
    private static final int WINDOW_CUT = 6;
    private static final int PART_CUT = 3;

    /** What a {@link #button} is for. */
    public enum Kind {
        NORMAL,
        /** The one action a page is about. */
        PRIMARY,
        /** Removes or clears something. */
        DANGER
    }

    private WrightsUi() {
    }

    /** 0–1 channel from an ARGB/RGB int (same bit layout as {@code WrightsClientConfig#channel}). */
    public static float channel(int rgb, int shift) {
        return ((rgb >> shift) & 255) / 255.0F;
    }

    public static float anchorR() {
        return channel(BLUE, 16);
    }

    public static float anchorG() {
        return channel(BLUE, 8);
    }

    public static float anchorB() {
        return channel(BLUE, 0);
    }

    /**
     * Standard +/- step for every Wrights increment control:
     * 1 · Ctrl 5 · Shift 10 · Alt 50 · Ctrl+Shift 100.
     */
    public static int nudgeStep() {
        if (net.minecraft.client.Minecraft.getInstance() == null) {
            return 1;
        }
        boolean control = net.minecraft.client.gui.screens.Screen.hasControlDown();
        boolean shift = net.minecraft.client.gui.screens.Screen.hasShiftDown();
        boolean alt = net.minecraft.client.gui.screens.Screen.hasAltDown();
        if (control && shift) {
            return 100;
        }
        if (alt) {
            return 50;
        }
        if (shift) {
            return 10;
        }
        if (control) {
            return 5;
        }
        return 1;
    }

    /** Block / item counts with thousand separators (locale-aware). */
    public static String count(long value) {
        return NumberFormat.getIntegerInstance().format(value);
    }

    public static String count(int value) {
        return count((long) value);
    }

    /** Preferred panel height, never taller than the window. */
    public static int fitH(int preferred, int screenH) {
        return Math.min(preferred, Math.max(100, screenH - 16));
    }

    public static int centerX(int panelW, int screenW) {
        return Math.max(8, (screenW - panelW) / 2);
    }

    public static int centerY(int panelH, int screenH) {
        return Math.max(4, (screenH - panelH) / 2);
    }

    public static boolean over(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** Thumb for a vertical body scroller. Returns false when everything already fits. */
    public static boolean scrollBar(GuiGraphics graphics, int x, int viewTop, int viewH, int scroll, int contentH) {
        int max = Math.max(0, contentH - viewH);
        if (max <= 0 || viewH <= 8) {
            return false;
        }
        int track = viewH - 4;
        int thumb = Math.max(16, track * viewH / Math.max(viewH, contentH));
        int thumbY = viewTop + 2 + (track - thumb) * scroll / max;
        graphics.fill(x, viewTop + 2, x + 2, viewTop + viewH - 2, HoloStyle.BAR_OFF);
        graphics.fill(x, thumbY, x + 2, thumbY + thumb, HoloStyle.CYAN);
        return true;
    }

    /** The same for a list that scrolls whole rows. */
    static boolean scrollBar(GuiGraphics graphics, int x, int viewTop, int viewH, int scroll, int rows, int shown) {
        return rows > shown && scrollBar(graphics, x, viewTop, viewH, scroll * viewH / shown, rows * viewH / shown);
    }

    /** Shows only what is drawn in that area, until {@code disableScissor}. The game clips in window coordinates, whatever a page is shrunk to. */
    static void clip(GuiGraphics graphics, float left, float top, float right, float bottom) {
        var pose = graphics.pose().last().pose();
        Vector3f from = pose.transformPosition(left, top, 0F, new Vector3f());
        Vector3f to = pose.transformPosition(right, bottom, 0F, new Vector3f());
        graphics.enableScissor((int) Math.floor(from.x), (int) Math.floor(from.y), (int) Math.ceil(to.x), (int) Math.ceil(to.y));
    }

    /** Darkens the world behind a window. */
    public static void scrim(GuiGraphics graphics, int width, int height) {
        graphics.fillGradient(0, 0, width, height, HoloStyle.DIM_TOP, HoloStyle.DIM_BOTTOM);
    }

    /** The frame every window sits in. */
    public static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        HoloDraw draw = new HoloDraw(graphics);
        draw.glow(x, y, width, height, WINDOW_CUT, HoloStyle.CYAN);
        draw.framed(x, y, width, height, WINDOW_CUT, HoloStyle.PANEL_TOP, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        Draw.flush(graphics);
    }

    /**
     * The title of a window, as in the menu: over a line that ends in a dot. Draw it straight after {@link #panel}.
     * @return the first y below it
     */
    public static int titlePlate(GuiGraphics graphics, int x, int y, int width, Component title) {
        HoloDraw draw = new HoloDraw(graphics);
        float wide = Math.max(24, draw.text(title, x + 12, y + 7, width - 40, 1.25F, HoloStyle.TEXT));
        draw.rect(x + 12, y + 20, wide, 1, HoloStyle.CYAN);
        draw.rect(x + 12 + wide, y + 19, 3, 3, HoloStyle.CYAN);
        Draw.flush(graphics);
        return y + PLATE_H + 1;
    }

    /** A dark box with cut corners: a message in the world, or a part of a page that stands by itself. */
    public static void hudPanel(GuiGraphics graphics, int x, int y, int width, int height) {
        hudPanel(graphics, x, y, width, height, HoloStyle.CYAN, 1F);
    }

    /** @param fade how visible it is, 0 to 1 */
    static void hudPanel(GuiGraphics graphics, int x, int y, int width, int height, int edge, float fade) {
        HoloDraw draw = new HoloDraw(graphics);
        draw.fade = fade;
        draw.outlined(x, y, width, height, PART_CUT, HoloStyle.HUD_TOP, HoloStyle.HUD_BOTTOM, edge);
        Draw.flush(graphics);
    }

    /** One line of text, made smaller when it is wider than {@code room}. Returns the width it got. */
    static int text(GuiGraphics graphics, Component text, int x, int y, int room, int color) {
        return Math.round(new HoloDraw(graphics).text(text, x, y, room, 1F, color));
    }

    /** The same with its right end at {@code right}. */
    static void textRight(GuiGraphics graphics, Font font, Component text, int right, int y, int room, int color) {
        text(graphics, text, right - Math.min(room, font.width(text)), y, room, color);
    }

    /** A row of a list, under the mouse or chosen. */
    static void row(GuiGraphics graphics, int x, int y, int width, int height, boolean on) {
        graphics.fill(x, y, x + width, y + height, on ? HoloStyle.ON_FILL : HoloStyle.BAR_OFF);
        graphics.fill(x, y, x + 2, y + height, on ? HoloStyle.CYAN : HoloStyle.EDGE);
    }

    /** A choice or row that can be picked: dark, with a light edge under the mouse, and cyan when it is the chosen one. */
    public static void choice(GuiGraphics graphics, int x, int y, int width, int height, boolean on, boolean hover) {
        choice(graphics, x, y, width, height, on, hover, true);
    }

    public static void choice(GuiGraphics graphics, int x, int y, int width, int height, boolean on, boolean hover, boolean enabled) {
        HoloDraw draw = new HoloDraw(graphics);
        if (enabled) {
            draw.button(x, y, width, height, on, hover);
        } else {
            draw.framed(x, y, width, height, PART_CUT, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
            Draw.flush(graphics);
        }
    }

    /** A push button with its label. A label too long for it is made smaller. */
    public static void button(GuiGraphics graphics, int x, int y, int width, int height, Component label, boolean on, boolean hover, Kind kind, boolean enabled) {
        HoloDraw draw = new HoloDraw(graphics);
        int color;
        if (!enabled) {
            choice(graphics, x, y, width, height, false, false, false);
            color = HoloStyle.OFF_TEXT;
        } else if (kind == Kind.PRIMARY) {
            draw.bright(x, y, width, height, hover);
            color = HoloStyle.DARK_TEXT;
        } else if (kind == Kind.DANGER) {
            draw.framed(x, y, width, height, PART_CUT, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, hover ? HoloStyle.TEXT : MenuParts.BAD);
            Draw.flush(graphics);
            color = hover ? HoloStyle.TEXT : MenuParts.BAD;
        } else {
            draw.button(x, y, width, height, on, hover);
            color = on || hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN;
        }
        draw.centered(label, x + width / 2F, y + (height - 8) / 2F + 0.5F, width - 4, 1F, color);
    }

    /**
     * An on / off switch, {@link #TOGGLE_W} wide and 12 tall. The caller draws the label
     * {@link #TOGGLE_LABEL} px to the right, at {@code y + 2}.
     */
    public static void toggle(GuiGraphics graphics, int x, int y, boolean on, boolean hover, boolean enabled) {
        HoloDraw draw = new HoloDraw(graphics);
        int edge = !enabled ? HoloStyle.INNER_EDGE : on ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE;
        draw.framed(x, y + 1, TOGGLE_W, 10, 2, on && enabled ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM, on && enabled ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM, edge);
        draw.rect(on ? x + TOGGLE_W - 9 : x + 3, y + 3, 6, 6, !enabled ? HoloStyle.OFF_TEXT : on ? HoloStyle.CYAN : HoloStyle.MUTED);
        Draw.flush(graphics);
    }

    /**
     * A label that may carry a hover tip. One with a tip gets a dotted underline, so no separate
     * {@code ?} box is needed beside it.
     * @return true while the cursor is on a label that has a tip
     */
    public static boolean tipLabel(GuiGraphics graphics, Font font, int x, int y, String text, int color, int mouseX, int mouseY, boolean hasTip) {
        Draw.text(graphics, font, text, x, y, color, false);
        if (!hasTip) {
            return false;
        }
        int width = font.width(text);
        boolean hover = over(mouseX, mouseY, x - 1, y - 2, width + 2, 13);
        for (int i = 0; i < width; i += 2) {
            graphics.fill(x + i, y + 9, x + i + 1, y + 10, hover ? HoloStyle.CYAN : HoloStyle.EDGE);
        }
        return hover;
    }

    /** A short status block with a colored bar on the left. */
    public static void status(GuiGraphics graphics, int x, int y, int width, int height, int accent) {
        inset(graphics, x, y, width, height);
        graphics.fill(x + 1, y + 3, x + 3, y + height - 3, accent);
    }

    public static void border(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + 1, color);
        graphics.fill(x, y + height - 1, x + width, y + height, color);
        graphics.fill(x, y, x + 1, y + height, color);
        graphics.fill(x + width - 1, y, x + width, y + height, color);
    }

    /** The dark field behind a list, a model or a detail card. */
    public static void inset(GuiGraphics graphics, int x, int y, int width, int height) {
        new HoloDraw(graphics).framed(x, y, width, height, PART_CUT, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.INNER_EDGE);
        Draw.flush(graphics);
    }

    /** The frame round one item, 18 wide. */
    public static void slot(GuiGraphics graphics, int x, int y, int edge) {
        new HoloDraw(graphics).framed(x, y, 18, 18, 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, edge);
        Draw.flush(graphics);
    }

    /**
     * Small {@code ?} mark for the few places a label cannot carry the tip itself. Returns true
     * when the cursor is over it so the caller can show {@code hint}.
     */
    public static boolean helpMark(GuiGraphics graphics, Font font, int mouseX, int mouseY, int x, int y, String hint) {
        if (hint == null || hint.isEmpty()) {
            return false;
        }
        boolean over = over(mouseX, mouseY, x, y, 12, 12);
        HoloDraw draw = new HoloDraw(graphics);
        draw.framed(x, y, 12, 12, 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, over ? HoloStyle.CYAN : HoloStyle.EDGE);
        Draw.flush(graphics);
        draw.centered(Component.literal("?"), x + 6.5F, y + 2, 10, 1F, over ? HoloStyle.CYAN : HoloStyle.LIGHT_CYAN);
        return over;
    }
}
