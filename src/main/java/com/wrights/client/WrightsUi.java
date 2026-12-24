package com.wrights.client;

import java.text.NumberFormat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The one place the Wrights screens get their look from: dark steel panels with a title plate,
 * thin hazard-stripe and copper accents, cyan for whatever is selected or switched on.
 * Copper marks things that act (buttons, titles, hover); cyan marks state.
 */
public final class WrightsUi {
    public static final int COPPER = 0xFFC47A3A;
    public static final int COPPER_DIM = 0xFF8C5A2A;
    public static final int BLUE = 0xFF7EB6FF;
    /** Selection / place outline yellow (matches default placeEdge and COLORS[0]). */
    public static final int YELLOW = 0xFFF0C420;
    /** Selected cell outline in layer grids. */
    public static final int SELECT = 0xFFF2D48A;
    /** Box / volume size text (e.g. {@code 64 x 129 x 129}). Always use this for dimension triples. */
    public static final int SIZE = BLUE;
    public static final int GOLD = 0xFFE0B060;
    public static final int GREEN = 0xFF6FCF97;
    public static final int RED = 0xFFE07A7A;
    /** A job that stopped on its own and will continue when the cause clears. */
    public static final int TEAL = 0xFF5ED0C4;
    /** Whatever is selected or switched on. */
    public static final int CYAN = 0xFF4FD8E8;
    public static final int CYAN_DIM = 0xFF2A7F8C;
    public static final int TEXT = 0xFFE7EEF4;
    public static final int MUTED = 0xFF93A1AD;
    /** Text of a control that cannot be used right now. */
    public static final int DISABLED = 0xFF667480;
    public static final int PANEL = 0xF20E151D;
    public static final int INSET = 0xFF0A1118;
    public static final int CARD = 0xFF17212B;
    public static final int CARD_HOVER = 0xFF1F2E3D;
    public static final int CARD_ON = 0xFF143540;
    public static final int SHADE = 0xFF101820;
    /** Frame line and the border of an idle control. */
    public static final int STEEL = 0xFF3A4856;
    public static final int STEEL_LIGHT = 0xFF5A6B7C;
    public static final int STEEL_DARK = 0xFF1B242D;
    /** Hairlines, section rules and slider tracks. */
    public static final int LINE = 0xFF26323E;
    public static final int HAZARD = 0xFFE8B923;
    private static final int HAZARD_DARK = 0xFF15181C;
    private static final int PRIMARY_TEXT = 0xFF1A1208;

    /** Height of the plate {@link #titlePlate} draws, measured from the top of the panel. */
    public static final int PLATE_H = 24;
    /** Width of the switch {@link #toggle} draws; its label starts {@link #TOGGLE_LABEL} px from its left edge. */
    public static final int TOGGLE_W = 20;
    public static final int TOGGLE_LABEL = TOGGLE_W + 6;
    /** Height of a {@link #fold} header. */
    public static final int FOLD_H = 16;
    /** Widest a wrapped tooltip gets. */
    public static final int TIP_W = 240;

    /** What a {@link #button} is for. */
    public enum Kind {
        NORMAL,
        /** The one action a page is about. */
        PRIMARY,
        /** Removes or clears something. */
        DANGER,
        /** Shows or confirms something. */
        GOOD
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

    public static float borderR() {
        return channel(YELLOW, 16);
    }

    public static float borderG() {
        return channel(YELLOW, 8);
    }

    public static float borderB() {
        return channel(YELLOW, 0);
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

    /** Preferred panel width, never wider than the window. */
    public static int fitW(int preferred, int screenW) {
        return Math.min(preferred, Math.max(120, screenW - 16));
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
        graphics.fill(x, viewTop + 2, x + 2, viewTop + viewH - 2, PixelUi.STEEL_0);
        graphics.fill(x, thumbY, x + 2, thumbY + thumb, PixelUi.STEEL_4);
        return true;
    }

    public static void scrim(GuiGraphics graphics, int width, int height) {
        graphics.fill(0, 0, width, height, 0xC8050A10);
    }

    /**
     * The frame every Wrights window sits in: a riveted steel plate with a light top-left bevel,
     * a few rust specks, and yellow-black hazard tabs in the top corners (the concept art's frame).
     */
    public static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x + 3, y + 4, x + width + 3, y + height + 4, 0x66000000);
        border(graphics, x - 1, y - 1, width + 2, height + 2, 0xFF05080C);
        steel(graphics, x, y, width, height, PixelUi.STEEL_2);
        int tab = Math.min(60, Math.max(0, (width - 40) / 5));
        if (tab >= 12 && height >= 30) {
            hazard(graphics, x + 5, y + 3, tab, 5);
            hazard(graphics, x + width - 5 - tab, y + 3, tab, 5);
        }
        if (width >= 60 && height >= 40) {
            rivet(graphics, x + 2, y + height - 5);
            rivet(graphics, x + width - 5, y + height - 5);
        }
    }

    /** A steel face: bevel light on the top and left, dark on the bottom and right, rust specks. */
    public static void steel(GuiGraphics graphics, int x, int y, int width, int height, int face) {
        graphics.fill(x, y, x + width, y + height, face);
        graphics.fill(x, y, x + width, y + 1, PixelUi.dim(face, 150));
        graphics.fill(x, y, x + 1, y + height, PixelUi.dim(face, 135));
        graphics.fill(x, y + height - 1, x + width, y + height, PixelUi.STEEL_0);
        graphics.fill(x + width - 1, y, x + width, y + height, PixelUi.STEEL_0);
        // Rust and scuffs, the same every frame for this size.
        long seed = width * 7919L + height * 104729L;
        int specks = width * height / 900;
        for (int i = 0; i < specks; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            int sx = x + 2 + (int) ((seed >>> 33) % Math.max(1, width - 4));
            int sy = y + 2 + (int) ((seed >>> 17) % Math.max(1, height - 4));
            int kind = (int) ((seed >>> 50) & 3);
            int color = kind == 0 ? 0xFF8A4A22 : kind == 1 ? 0xFF6E3C1E : kind == 2 ? PixelUi.dim(face, 80) : PixelUi.dim(face, 125);
            graphics.fill(sx, sy, sx + (kind == 3 ? 3 : 1), sy + 1, color);
        }
    }

    /**
     * {@link #panel} with the title on a steel plate across the top.
     * @return the first y below the plate
     */
    public static int panel(GuiGraphics graphics, Font font, int x, int y, int width, int height, Component title) {
        panel(graphics, x, y, width, height);
        return titlePlate(graphics, font, x, y, width, title, null);
    }

    /**
     * The plate a window's title sits on, with an optional muted line beside the title.
     * Draw it straight after {@link #panel}.
     * @return the first y below the plate
     */
    public static int titlePlate(GuiGraphics graphics, Font font, int x, int y, int width, Component title, Component subtitle) {
        int bottom = y + PLATE_H;
        if (title != null) {
            // A steel plate in the middle of the top edge, sized to the title so the letters keep a margin.
            String text = title.getString().toUpperCase(java.util.Locale.ROOT);
            int scale = font.width(text) * 2 + 44 <= width / 2 ? 2 : 1;
            int max = Math.max(8, (width - 44) / scale);
            text = font.plainSubstrByWidth(text, max);
            int tw = font.width(text) * scale;
            int pw = tw + 26;
            int px = x + (width - pw) / 2;
            steel(graphics, px, y, pw, PLATE_H + 1, PixelUi.STEEL_2);
            border(graphics, px - 1, y, pw + 2, PLATE_H + 2, 0xFF05080C);
            int ix = px + 5;
            int iy = y + 3;
            int iw = pw - 10;
            int ih = PLATE_H - 5;
            graphics.fill(ix, iy, ix + iw, iy + ih, 0xFF1A1E22);
            graphics.fill(ix, iy, ix + iw, iy + 1, PixelUi.STEEL_0);
            graphics.fill(ix, iy, ix + 1, iy + ih, PixelUi.STEEL_0);
            graphics.fill(ix, iy + ih - 1, ix + iw, iy + ih, PixelUi.STEEL_3);
            graphics.fill(ix + iw - 1, iy, ix + iw, iy + ih, PixelUi.STEEL_3);
            rivet(graphics, px + 1, y + 2);
            rivet(graphics, px + pw - 4, y + 2);
            int tx = px + (pw - tw) / 2;
            int ty = iy + (ih - 7 * scale) / 2;
            graphics.pose().pushPose();
            graphics.pose().translate(tx, ty, 0.0F);
            graphics.pose().scale(scale, scale, 1.0F);
            graphics.drawString(font, text, 1, 1, 0xFF0A0A0A, false);
            graphics.drawString(font, text, 0, 0, 0xFFC8CCCE, false);
            graphics.pose().popPose();
            if (subtitle != null) {
                // The page name sits centred just under the plate, in the gap above the content.
                String shown = PixelUi.clip(subtitle.getString().toUpperCase(java.util.Locale.ROOT), Math.max(30, width - 40));
                PixelUi.centered(graphics, x + width / 2, y + PLATE_H + 2, shown, PixelUi.ORANGE, PixelUi.SHADOW);
            }
        }
        return bottom + 1;
    }

    /** The plain card the in-world HUD keeps: no frame art, a copper bar on the left. */
    public static void hudPanel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x + 3, y + 4, x + width + 3, y + height + 4, 0x55000000);
        graphics.fill(x, y, x + width, y + height, 0xF0101822);
        border(graphics, x, y, width, height, 0xFF31404E);
        graphics.fill(x, y, x + 2, y + height, COPPER);
        graphics.fill(x + 2, y, x + width, y + 1, COPPER_DIM);
    }

    /** Diagonal yellow and black warning stripes. */
    public static void hazard(GuiGraphics graphics, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        graphics.fill(x, y, x + width, y + height, HAZARD_DARK);
        int band = 3;
        for (int row = 0; row < height; row++) {
            for (int start = -(row % (band * 2)); start < width; start += band * 2) {
                int from = Math.max(0, start);
                int to = Math.min(width, start + band);
                if (to > from) {
                    graphics.fill(x + from, y + row, x + to, y + row + 1, HAZARD);
                }
            }
        }
    }

    private static void rivet(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 3, y + 3, PixelUi.STEEL_4);
        graphics.fill(x + 1, y + 1, x + 3, y + 3, PixelUi.STEEL_0);
        graphics.fill(x + 1, y + 1, x + 2, y + 2, PixelUi.STEEL_5);
    }

    /** A selectable card: steel outline when idle, copper when hovered, cyan with a bar on top when chosen. */
    public static void choice(GuiGraphics graphics, int x, int y, int width, int height, boolean on, boolean hover) {
        choice(graphics, x, y, width, height, on, hover, true);
    }

    public static void choice(GuiGraphics graphics, int x, int y, int width, int height, boolean on, boolean hover, boolean enabled) {
        if (!enabled) {
            steelButton(graphics, x, y, width, height, PixelUi.STEEL_1, on ? CYAN_DIM : PixelUi.STEEL_3);
            return;
        }
        int face = on ? 0xFF4A535B : hover ? PixelUi.STEEL_3 : PixelUi.STEEL_2;
        steelButton(graphics, x, y, width, height, face, on ? PixelUi.CYAN : hover ? 0xFFF0A060 : PixelUi.ORANGE);
    }

    /** A metal button: steel face, dark lower-right edge, a coloured lip along the top. */
    public static void steelButton(GuiGraphics graphics, int x, int y, int width, int height, int face, int lip) {
        graphics.fill(x, y, x + width, y + height, face);
        graphics.fill(x, y + height - 1, x + width, y + height, PixelUi.STEEL_0);
        graphics.fill(x + width - 1, y, x + width, y + height, PixelUi.STEEL_0);
        graphics.fill(x, y, x + 1, y + height - 1, PixelUi.dim(face, 135));
        if (height >= 8) {
            graphics.fill(x + 1, y, x + width - 1, y + 1, lip);
            graphics.fill(x + 1, y + 1, x + width - 1, y + 2, PixelUi.dim(lip, 60));
        } else {
            graphics.fill(x, y, x + width, y + 1, PixelUi.dim(face, 150));
        }
    }

    /** A push button with its label. The label is cut to fit. */
    public static void button(GuiGraphics graphics, Font font, int x, int y, int width, int height, Component label, boolean hover, Kind kind, boolean enabled) {
        int textY = y + (height - 8) / 2 + (height >= 14 ? 1 : 0);
        String shown = font.plainSubstrByWidth(label.getString(), Math.max(4, width - 2));
        int textX = x + (width - font.width(shown)) / 2;
        if (!enabled) {
            steelButton(graphics, x, y, width, height, PixelUi.STEEL_1, PixelUi.STEEL_3);
            graphics.drawString(font, shown, textX, textY, DISABLED, false);
            return;
        }
        int face = hover ? PixelUi.STEEL_3 : PixelUi.STEEL_2;
        switch (kind) {
            case PRIMARY -> {
                steelButton(graphics, x, y, width, height, face, PixelUi.GREEN);
                graphics.drawString(font, shown, textX, textY, PixelUi.WHITE, true);
            }
            case DANGER -> {
                steelButton(graphics, x, y, width, height, face, PixelUi.RED);
                graphics.drawString(font, shown, textX, textY, hover ? TEXT : RED, true);
            }
            case GOOD -> {
                steelButton(graphics, x, y, width, height, face, PixelUi.CYAN);
                graphics.drawString(font, shown, textX, textY, hover ? TEXT : CYAN, true);
            }
            default -> {
                choice(graphics, x, y, width, height, false, hover);
                graphics.drawString(font, shown, textX, textY, TEXT, true);
            }
        }
    }

    public static void button(GuiGraphics graphics, Font font, int x, int y, int width, int height, Component label, boolean hover, Kind kind) {
        button(graphics, font, x, y, width, height, label, hover, kind, true);
    }

    /**
     * An on / off switch, {@link #TOGGLE_W} wide and 12 tall. The caller draws the label
     * {@link #TOGGLE_LABEL} px to the right, at {@code y + 2}.
     */
    public static void toggle(GuiGraphics graphics, int x, int y, boolean on, boolean hover, boolean enabled) {
        int top = y + 1;
        int bottom = y + 11;
        int track;
        int edge;
        int knob;
        if (!enabled) {
            track = 0xFF10161C;
            edge = LINE;
            knob = on ? CYAN_DIM : 0xFF3A4652;
        } else if (on) {
            track = 0xFF14404A;
            edge = CYAN;
            knob = CYAN;
        } else {
            track = INSET;
            edge = hover ? COPPER : STEEL;
            knob = hover ? TEXT : MUTED;
        }
        graphics.fill(x, top, x + TOGGLE_W, bottom, track);
        border(graphics, x, top, TOGGLE_W, bottom - top, edge);
        int knobX = on ? x + TOGGLE_W - 8 : x + 2;
        graphics.fill(knobX, top + 2, knobX + 6, bottom - 2, knob);
    }

    /** The small {@code -} / {@code +} box of a stepper. */
    public static void stepBox(GuiGraphics graphics, Font font, int x, int y, int width, int height, String mark, boolean hover, boolean enabled) {
        if (enabled) {
            graphics.fill(x, y, x + width, y + height, hover ? CARD_HOVER : CARD);
            border(graphics, x, y, width, height, hover ? COPPER : STEEL);
        } else {
            graphics.fill(x, y, x + width, y + height, 0xFF121920);
            border(graphics, x, y, width, height, LINE);
        }
        int color = !enabled ? DISABLED : hover ? TEXT : MUTED;
        graphics.drawString(font, mark, x + (width - font.width(mark) + 1) / 2, y + (height - 8) / 2, color, false);
    }

    /**
     * A slider track, 12 tall: the filled part runs from the left to {@code value / max} of the
     * width and the thumb is centred on that point.
     */
    public static void slider(GuiGraphics graphics, int x, int y, int width, int value, int max) {
        int at = max <= 0 ? 0 : (int) Math.round(width * (Math.max(0, Math.min(value, max)) / (double) max));
        graphics.fill(x, y + 4, x + width, y + 8, INSET);
        border(graphics, x, y + 4, width, 4, LINE);
        if (at > 0) {
            graphics.fill(x, y + 4, x + at, y + 8, CYAN_DIM);
        }
        int thumb = Math.max(x, Math.min(x + width - 4, x + at - 2));
        graphics.fill(thumb, y + 1, thumb + 4, y + 11, TEXT);
        graphics.fill(thumb + 1, y + 2, thumb + 3, y + 10, CYAN);
    }

    /** The number beside a slider. Outlined while hovered, copper while it is being typed. */
    public static void valueBox(GuiGraphics graphics, Font font, int x, int y, int width, String text, boolean editing, boolean hover) {
        if (editing || hover) {
            graphics.fill(x, y, x + width, y + 12, editing ? CARD : INSET);
            border(graphics, x, y, width, 12, editing ? COPPER : STEEL);
        }
        graphics.drawString(font, text, x + 2, y + 1, editing ? COPPER : TEXT, false);
    }

    /**
     * Header of a group that folds away: a chevron, the title, and on the right a short muted
     * summary of what the group is set to, so a closed group still shows its state.
     */
    public static void fold(GuiGraphics graphics, Font font, int x, int y, int width, Component title, Component summary, boolean open, boolean hover) {
        graphics.fill(x, y, x + width, y + FOLD_H, hover ? CARD_HOVER : CARD);
        graphics.fill(x, y + FOLD_H - 1, x + width, y + FOLD_H, hover ? COPPER_DIM : LINE);
        graphics.fill(x, y, x + 2, y + FOLD_H, open ? COPPER : COPPER_DIM);
        chevron(graphics, x + 7, y + 4, open, hover || open ? COPPER : MUTED);
        String name = font.plainSubstrByWidth(title.getString(), Math.max(8, width - 24));
        graphics.drawString(font, name, x + 18, y + 4, hover || open ? TEXT : MUTED, false);
        if (summary == null) {
            return;
        }
        int room = width - 18 - font.width(name) - 16;
        if (room < 24) {
            return;
        }
        String shown = summary.getString();
        if (font.width(shown) > room) {
            shown = font.plainSubstrByWidth(shown, Math.max(8, room - font.width("..."))) + "...";
        }
        graphics.drawString(font, shown, x + width - 6 - font.width(shown), y + 4, DISABLED, false);
    }

    /** A 7 px arrow head: pointing down when open, right when closed. */
    private static void chevron(GuiGraphics graphics, int x, int y, boolean open, int color) {
        for (int i = 0; i < 4; i++) {
            if (open) {
                graphics.fill(x + i, y + 2 + i, x + 7 - i, y + 3 + i, color);
            } else {
                graphics.fill(x + 1 + i, y + i, x + 2 + i, y + 7 - i, color);
            }
        }
    }

    /**
     * A label that may carry a hover tip. One with a tip gets a dotted underline, so no separate
     * {@code ?} box is needed beside it.
     * @return true while the cursor is on a label that has a tip
     */
    public static boolean tipLabel(GuiGraphics graphics, Font font, int x, int y, String text, int color, int mouseX, int mouseY, boolean hasTip) {
        graphics.drawString(font, text, x, y, color, false);
        return hasTip && tipMark(graphics, x, y, font.width(text), mouseX, mouseY);
    }

    /**
     * The dotted underline that says "hover me" under text that is already drawn at {@code x, y}.
     * @return true while the cursor is on that text
     */
    public static boolean tipMark(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        boolean hover = over(mouseX, mouseY, x - 1, y - 2, width + 2, 13);
        int dots = hover ? COPPER : 0xFF4A5A68;
        for (int i = 0; i < width; i += 2) {
            graphics.fill(x + i, y + 9, x + i + 1, y + 10, dots);
        }
        return hover;
    }

    /** The wrapped hover text every Wrights screen uses. */
    public static void tooltip(GuiGraphics graphics, Font font, Component tip, int mouseX, int mouseY) {
        if (tip != null) {
            graphics.renderTooltip(font, font.split(tip, TIP_W), mouseX, mouseY);
        }
    }

    /** A row or nav item: flat when idle, lit with a bar on the left when it is the current one. */
    public static void rail(GuiGraphics graphics, int x, int y, int width, int height, boolean on, int accent) {
        rail(graphics, x, y, width, height, on, false, accent);
    }

    public static void rail(GuiGraphics graphics, int x, int y, int width, int height, boolean on, boolean hover, int accent) {
        int face = on ? 0xFF4A535B : hover ? PixelUi.STEEL_3 : PixelUi.STEEL_2;
        graphics.fill(x, y, x + width, y + height, face);
        graphics.fill(x, y, x + width, y + 1, PixelUi.dim(face, 140));
        graphics.fill(x, y + height - 1, x + width, y + height, PixelUi.STEEL_0);
        graphics.fill(x + width - 1, y, x + width, y + height, PixelUi.STEEL_0);
        if (on) {
            graphics.fill(x, y, x + 3, y + height, accent);
        } else if (hover) {
            graphics.fill(x, y, x + 2, y + height, COPPER_DIM);
        }
    }

    /** A short status block with a colored bar on the left. */
    public static void status(GuiGraphics graphics, int x, int y, int width, int height, int accent) {
        graphics.fill(x, y, x + width, y + height, SHADE);
        border(graphics, x, y, width, height, LINE);
        graphics.fill(x, y, x + 2, y + height, accent);
    }

    public static void border(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + 1, color);
        graphics.fill(x, y + height - 1, x + width, y + height, color);
        graphics.fill(x, y, x + 1, y + height, color);
        graphics.fill(x + width - 1, y, x + width, y + height, color);
    }

    /** Filled energy track with the stored / capacity numbers drawn on it. */
    public static void energyBar(GuiGraphics graphics, Font font, int x, int y, int width, long stored, long capacity) {
        int height = 12;
        if (width < 8) {
            return;
        }
        long have = Math.max(0L, stored);
        long cap = Math.max(0L, capacity);
        graphics.fill(x, y, x + width, y + height, INSET);
        border(graphics, x, y, width, height, LINE);
        int inner = width - 2;
        int fill = cap <= 0L ? 0 : (int) Math.min(inner, have * inner / cap);
        if (fill > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + fill, y + height - 1, energyColor(have, cap));
        }
        String text = font.plainSubstrByWidth(
                Component.translatable("menu.wrights.energy", count(have), count(cap)).getString(),
                Math.max(0, width - 6));
        graphics.drawString(font, text, x + (width - font.width(text)) / 2, y + 2, TEXT, true);
    }

    /** Green while the buffer is over half, gold under half, copper under a quarter, amber when empty. */
    public static int energyColor(long stored, long capacity) {
        if (capacity <= 0L || stored <= 0L) {
            return 0xFF8C1A;
        }
        if (stored * 4L < capacity) {
            return 0xFFC45A2A;
        }
        if (stored * 2L < capacity) {
            return 0xFFE0B060;
        }
        return 0xFF3CFE9A;
    }

    /** A sunken screen for lists and detail cards: dark glass with a faint grid, bevelled into the steel. */
    public static void inset(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, 0xFF0A141E);
        int grid = 0xFF0F1C28;
        for (int gx = x + 8; gx < x + width - 1; gx += 8) {
            graphics.fill(gx, y + 1, gx + 1, y + height - 1, grid);
        }
        for (int gy = y + 8; gy < y + height - 1; gy += 8) {
            graphics.fill(x + 1, gy, x + width - 1, gy + 1, grid);
        }
        graphics.fill(x, y, x + width, y + 1, PixelUi.STEEL_0);
        graphics.fill(x, y, x + 1, y + height, PixelUi.STEEL_0);
        graphics.fill(x, y + height - 1, x + width, y + height, PixelUi.STEEL_3);
        graphics.fill(x + width - 1, y, x + width, y + height, PixelUi.STEEL_3);
    }

    /** The '?' help line along the bottom of a window, with {@code text} in the small pixel font. */
    public static void helpBar(GuiGraphics graphics, int x, int y, int width, Component text, int color) {
        PixelUi.inset(graphics, x, y, width, 11, 0xFF080C10);
        graphics.fill(x + 2, y + 2, x + 9, y + 9, PixelUi.CYAN_DD);
        PixelUi.text(graphics, x + 4, y + 3, "?", PixelUi.CYAN);
        if (text != null) {
            PixelUi.text(graphics, x + 13, y + 3, PixelUi.clip(text.getString(), width - 17), color);
        }
    }

    public static void slot(GuiGraphics graphics, int x, int y, int edge) {
        slot(graphics, x, y, 18, edge);
    }

    /** Inventory slot frame. Vanilla is 18; hangar bays use 36 (twice). */
    public static void slot(GuiGraphics graphics, int x, int y, int size, int edge) {
        int s = Math.max(8, size);
        graphics.fill(x, y, x + s, y + s, 0xFF050A10);
        border(graphics, x, y, s, s, edge);
        graphics.fill(x + 1, y + 1, x + s - 1, y + 2, 0xFF1A2836);
    }

    /** Draws a stack centered in a slot of {@code size} (item scales with the slot). */
    public static void slotItem(GuiGraphics graphics, Font font, ItemStack stack, int x, int y, int size) {
        slotItem(graphics, font, stack, x, y, size, 1.0F);
    }

    /**
     * Like {@link #slotItem(GuiGraphics, Font, ItemStack, int, int, int)} but {@code fill}
     * multiplies the icon size (1 = normal; e.g. 1.25 = a bit larger inside the same slot).
     */
    public static void slotItem(GuiGraphics graphics, Font font, ItemStack stack, int x, int y, int size, float fill) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        float scale = (size / 18.0F) * Math.max(0.5F, fill);
        float drawn = 16.0F * scale;
        float pad = (size - drawn) * 0.5F;
        graphics.pose().pushPose();
        graphics.pose().translate(x + pad, y + pad, 100.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.renderItem(stack, 0, 0);
        graphics.renderItemDecorations(font, stack, 0, 0);
        graphics.pose().popPose();
    }

    /** Thin rule above a section (skip for the first section under a page title). */
    public static void sectionBreak(GuiGraphics graphics, int x, int y, int width) {
        if (width <= 0) {
            return;
        }
        graphics.fill(x, y, x + width, y + 1, LINE);
    }

    /**
     * Section header: a copper tick, the title, and a trailing hairline.
     * @return title pixel width (for placing something after the text)
     */
    public static int section(GuiGraphics graphics, Font font, int x, int y, Component title, int lineEnd) {
        graphics.drawString(font, title, x, y, COPPER, false);
        int width = font.width(title);
        int lineX = x + width + 8;
        int rule = y + 4;
        if (lineEnd > lineX) {
            graphics.fill(lineX, rule, lineEnd, rule + 1, LINE);
        }
        return width;
    }

    public static int section(GuiGraphics graphics, Font font, int x, int y, String titleKey, int lineEnd) {
        return section(graphics, font, x, y, Component.translatable(titleKey), lineEnd);
    }

    /**
     * Field / option label under a section (muted).
     * @return title pixel width (for placing something after the text)
     */
    public static int fieldLabel(GuiGraphics graphics, Font font, int x, int y, Component title) {
        graphics.drawString(font, title, x, y, MUTED, false);
        return font.width(title);
    }

    public static int fieldLabel(GuiGraphics graphics, Font font, int x, int y, String titleKey) {
        return fieldLabel(graphics, font, x, y, Component.translatable(titleKey));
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
        graphics.fill(x, y, x + 12, y + 12, over ? CARD_HOVER : CARD);
        border(graphics, x, y, 12, 12, over ? COPPER : STEEL);
        graphics.drawString(font, "?", x + (12 - font.width("?") + 1) / 2, y + 2, over ? COPPER : MUTED, false);
        return over;
    }
}
