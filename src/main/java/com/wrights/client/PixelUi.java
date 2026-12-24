package com.wrights.client;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.gui.GuiGraphics;

/**
 * The pixel-art kit of the Wrights screens (hangar, ports, lab, menu), in code: the concept art's
 * palette, its 3×5 small font, its 9×9 mini icons, and the small parts drawn over the screen
 * textures (chips, buttons, lamps, bars). Every shape is whole GUI pixels, so it stays crisp at any GUI scale.
 */
public final class PixelUi {
    public static final int NAVY = rgb(14, 24, 34);
    public static final int NAVY_2 = rgb(18, 30, 42);
    public static final int SCREEN = rgb(10, 20, 30);
    public static final int STEEL_0 = rgb(21, 24, 27);
    public static final int STEEL_1 = rgb(35, 39, 43);
    public static final int STEEL_2 = rgb(58, 63, 68);
    public static final int STEEL_3 = rgb(78, 84, 90);
    public static final int STEEL_4 = rgb(104, 111, 117);
    public static final int STEEL_5 = rgb(140, 147, 152);
    public static final int CYAN = rgb(63, 224, 240);
    public static final int CYAN_D = rgb(29, 127, 140);
    public static final int CYAN_DD = rgb(16, 62, 72);
    public static final int ORANGE = rgb(224, 138, 60);
    public static final int ORANGE_D = rgb(150, 82, 34);
    public static final int GREEN = rgb(68, 212, 84);
    public static final int GREEN_D = rgb(24, 80, 32);
    public static final int RED = rgb(224, 64, 48);
    public static final int RED_D = rgb(80, 24, 20);
    public static final int AMBER = rgb(240, 160, 32);
    public static final int AMBER_D = rgb(90, 58, 14);
    public static final int YELLOW = rgb(255, 214, 64);
    public static final int WHITE = rgb(232, 238, 240);
    public static final int TEXT = rgb(196, 206, 212);
    public static final int TEXT_D = rgb(150, 162, 170);
    public static final int SHADOW = rgb(0, 0, 0);
    /** Scout, Ranger, Vector, Tempest, Apex. */
    private static final int[] TIER = {rgb(200, 120, 64), rgb(200, 206, 210), rgb(240, 200, 70), rgb(150, 120, 160), rgb(120, 230, 255)};

    private static final Map<Character, int[]> GLYPHS = new HashMap<>();
    private static final Map<String, String[]> ICONS = new HashMap<>();

    static {
        glyph('A', 3, 23530);
        glyph('B', 3, 15083);
        glyph('C', 3, 25166);
        glyph('D', 3, 15211);
        glyph('E', 3, 29391);
        glyph('F', 3, 4815);
        glyph('G', 3, 27470);
        glyph('H', 3, 23533);
        glyph('I', 3, 29847);
        glyph('J', 3, 11044);
        glyph('K', 3, 23277);
        glyph('L', 3, 29257);
        glyph('M', 3, 23549);
        glyph('N', 3, 23403);
        glyph('O', 3, 11114);
        glyph('P', 3, 4843);
        glyph('Q', 3, 26474);
        glyph('R', 3, 23275);
        glyph('S', 3, 14478);
        glyph('T', 3, 9367);
        glyph('U', 3, 31597);
        glyph('V', 3, 11117);
        glyph('W', 3, 24557);
        glyph('X', 3, 23213);
        glyph('Y', 3, 9389);
        glyph('Z', 3, 29351);
        glyph('0', 3, 31599);
        glyph('1', 3, 29850);
        glyph('2', 3, 29347);
        glyph('3', 3, 14499);
        glyph('4', 3, 18925);
        glyph('5', 3, 14543);
        glyph('6', 3, 31694);
        glyph('7', 3, 9383);
        glyph('8', 3, 31727);
        glyph('9', 3, 14831);
        glyph(' ', 2, 0);
        glyph('.', 1, 16);
        glyph(',', 1, 24);
        glyph(':', 1, 10);
        glyph('/', 3, 4772);
        glyph('+', 3, 1488);
        glyph('-', 3, 448);
        glyph('%', 3, 21157);
        glyph('?', 3, 8355);
        glyph('(', 2, 598);
        glyph(')', 2, 425);
        glyph('\'', 1, 3);
        glyph('!', 1, 23);
        glyph('<', 3, 17492);
        glyph('>', 3, 5393);
        glyph('&', 3, 27306);
        glyph('#', 3, 24445);
        glyph('=', 3, 3640);
        glyph('_', 3, 28672);

        icon("chassis", "1.......1", ".1.....1.", "..11111..", "..1...1..", "..1.1.1..", "..1...1..", "..11111..", ".1.....1.", "1.......1");
        icon("rotor", "..11111..", ".1.....1.", "1.1...1.1", "1..1.1..1", "1...1...1", "1..1.1..1", "1.1...1.1", ".1.....1.", "..11111..");
        icon("fab", "..11111..", "..11111..", "....1....", "....1....", "...1.1...", "..1...1..", ".1.....1.", ".1.....1.", "..1...1..");
        icon("core", "...111...", "..11111..", "..1...1..", "..11111..", "..1...1..", "..11111..", "..1...1..", "..11111..", ".........");
        icon("pick", ".1111111.", "1...1...1", "....1....", "....1....", "....1....", "....1....", "....1....", "....1....", ".........");
        icon("pickaxe", "..11111..", "....1111.", ".....1111", "....11.11", "...11..11", "..11...11", ".11....1.", "11.......", "1........");
        icon("place", "........1", ".......1.", ".111..1..", "11111.1..", "1...1.1..", "1...11...", "1...1....", "11111....", ".........");
        icon("shape", "....1....", "..11111..", "11.....11", "1.11.11.1", "1...1...1", "1...1...1", "11..1..11", "..11111..", "....1....");
        icon("plans", "111111111", "1.......1", "1.111.1.1", "1.1.1...1", "1.111.1.1", "1.....1.1", "1.11111.1", "1.......1", "111111111");
        icon("exchange", "......1..", "......11.", "111111111", "......11.", "..1...1..", ".11......", "111111111", ".11......", "..1......");
        icon("mirror", "....1....", ".11...11.", ".11.1.11.", "111...111", "111.1.111", "111...111", ".11.1.11.", ".11...11.", "....1....");
        icon("chip", "..1.1.1..", ".1111111.", "11.....11", ".1.111.1.", "11.111.11", ".1.111.1.", "11.....11", ".1111111.", "..1.1.1..");
        icon("radar", "..11111..", ".1.....1.", "1..111..1", "1.1...1.1", "1.1.1.1.1", "1.1...1.1", "1..111..1", ".1.....1.", "..11111..");
        icon("port", "...111...", "...1.1...", "111111111", "1.......1", "111111111", "1.......1", "1.......1", "111111111", ".........");
        icon("hangar", "....1....", "...1.1...", "..1...1..", ".1.....1.", "111111111", "1.......1", "1..111..1", "1..1.1..1", "111111111");
        icon("drone", "111...111", "1.1...1.1", "1111.1111", "...111...", "..11.11..", "...111...", "1111.1111", "1.1...1.1", "111...111");
        icon("battery", "...111...", ".1111111.", ".1.....1.", ".1.111.1.", ".1.....1.", ".1.111.1.", ".1.....1.", ".1.111.1.", ".1111111.");
        icon("grid", "1111.1111", "1111.1111", "1111.1111", "1111.1111", ".........", "1111.1111", "1111.1111", "1111.1111", "1111.1111");
        icon("sun", "1...1...1", ".1.....1.", "...111...", "..11111..", "1.11111.1", "..11111..", "...111...", ".1.....1.", "1...1...1");
        icon("kinetic", "..11111..", ".1.....1.", "1...1...1", "1....1..1", "1.11111.1", "1....1..1", "1...1...1", ".1.....1.", "..11111..");
        icon("fusion", "...111...", ".1.....1.", "...111...", "1.11111.1", "1.11111.1", "1.11111.1", "...111...", ".1.....1.", "...111...");
        icon("flame", "....1....", "...11....", "...111...", "..1111...", "..11111..", ".111.111.", ".11...11.", ".11...11.", "..11111..");
        icon("lock", ".111.", "1...1", "11111", "11.11", "11111");
        icon("check", "....1", "...11", "1.11.", "111..", ".1...");
        icon("up", "..1..", ".111.", "11111");
        icon("down", "11111", ".111.", "..1..");
        icon("x", "1...1", ".1.1.", "..1..", ".1.1.", "1...1");
        icon("eye", "..111..", ".1...1.", "1..1..1", ".1...1.", "..111..");
        icon("link", "11..11.", "1.11.1.", "11..11.");
    }

    private PixelUi() {
    }

    public static int rgb(int r, int g, int b) {
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** The colour of a part tier, Scout (1) to Apex (5). */
    public static int tier(int tier) {
        return TIER[Math.max(1, Math.min(5, tier)) - 1];
    }

    /** {@code color} at {@code percent} brightness. */
    public static int dim(int color, int percent) {
        int r = (color >> 16 & 0xFF) * percent / 100;
        int g = (color >> 8 & 0xFF) * percent / 100;
        int b = (color & 0xFF) * percent / 100;
        return color & 0xFF000000 | Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
    }

    /** {@code color} with this alpha (0 to 255). */
    public static int alpha(int color, int alpha) {
        return (alpha & 0xFF) << 24 | color & 0xFFFFFF;
    }

    private static void glyph(char ch, int width, int bits) {
        GLYPHS.put(ch, new int[] {width, bits});
    }

    private static void icon(String name, String... rows) {
        ICONS.put(name, rows);
    }

    // ------------------------------------------------------------------ small font

    /** Width in GUI pixels of {@code text} in the 3×5 font (upper case). */
    public static int width(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += glyphOf(text.charAt(i))[0] + 1;
        }
        return Math.max(0, width - 1);
    }

    private static int[] glyphOf(char ch) {
        ch = switch (ch) {
            case '\u2014', '\u2013', '\u00B7', '\u2022' -> '-';
            case '\u2019', '\u2018', '\u201C', '\u201D', '"' -> '\'';
            case '\u2026' -> '.';
            default -> ch;
        };
        int[] glyph = GLYPHS.get(Character.toUpperCase(ch));
        return glyph != null ? glyph : GLYPHS.get('?');
    }

    /** 3×5 text, upper case, with a one-pixel shadow down-right when {@code shadow} is not 0. Returns the width. */
    public static int text(GuiGraphics graphics, int x, int y, String text, int color, int shadow) {
        String upper = text.toUpperCase(Locale.ROOT);
        if (shadow != 0) {
            drawText(graphics, x + 1, y + 1, upper, shadow);
        }
        return drawText(graphics, x, y, upper, color);
    }

    public static int text(GuiGraphics graphics, int x, int y, String text, int color) {
        return text(graphics, x, y, text, color, 0);
    }

    /** Centred on {@code cx}. */
    public static void centered(GuiGraphics graphics, int cx, int y, String text, int color, int shadow) {
        text(graphics, cx - width(text.toUpperCase(Locale.ROOT)) / 2, y, text, color, shadow);
    }

    private static int drawText(GuiGraphics graphics, int x, int y, String text, int color) {
        int cx = x;
        for (int i = 0; i < text.length(); i++) {
            int[] glyph = glyphOf(text.charAt(i));
            int w = glyph[0];
            int bits = glyph[1];
            for (int row = 0; row < 5; row++) {
                int start = -1;
                for (int col = 0; col <= w; col++) {
                    boolean on = col < w && (bits >> (row * w + col) & 1) != 0;
                    if (on && start < 0) {
                        start = col;
                    } else if (!on && start >= 0) {
                        graphics.fill(cx + start, y + row, cx + col, y + row + 1, color);
                        start = -1;
                    }
                }
            }
            cx += w + 1;
        }
        return cx - x - 1;
    }

    /** Text cut to {@code max} pixels, with ".." when it was cut. */
    public static String clip(String text, int max) {
        String upper = text.toUpperCase(Locale.ROOT);
        if (width(upper) <= max) {
            return upper;
        }
        String cut = upper;
        while (!cut.isEmpty() && width(cut + "..") > max) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut.stripTrailing() + "..";
    }

    /** Words wrapped to {@code max} pixels, at most {@code lines} lines; the last one is clipped. */
    public static java.util.List<String> wrap(String text, int max, int lines) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.toUpperCase(Locale.ROOT).split("\\s+")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (width(next) > max && !line.isEmpty()) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            out.add(line.toString());
        }
        if (out.size() > lines) {
            java.util.List<String> cut = new java.util.ArrayList<>(out.subList(0, lines));
            cut.set(lines - 1, clip(cut.get(lines - 1) + " " + out.get(lines), max));
            return cut;
        }
        return out;
    }

    // ------------------------------------------------------------------ icons and parts

    /** A mini icon centred on (cx, cy). */
    public static void icon(GuiGraphics graphics, String name, int cx, int cy, int color) {
        String[] rows = ICONS.get(name);
        if (rows == null) {
            return;
        }
        int h = rows.length;
        int w = rows[0].length();
        int x0 = cx - w / 2;
        int y0 = cy - h / 2;
        for (int j = 0; j < h; j++) {
            String row = rows[j];
            for (int i = 0; i < w; i++) {
                if (row.charAt(i) == '1') {
                    graphics.fill(x0 + i, y0 + j, x0 + i + 1, y0 + j + 1, color);
                }
            }
        }
    }

    /** A mini icon with a soft halo, for lit things. */
    public static void litIcon(GuiGraphics graphics, String name, int cx, int cy, int color) {
        graphics.fill(cx - 5, cy - 5, cx + 6, cy + 6, alpha(color, 0x22));
        icon(graphics, name, cx, cy, color);
    }

    public static void box(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** A sunken dark area: dark top-left edge, light bottom-right edge. */
    public static void inset(GuiGraphics graphics, int x, int y, int w, int h, int fill) {
        graphics.fill(x, y, x + w, y + h, fill);
        graphics.fill(x, y, x + w, y + 1, STEEL_0);
        graphics.fill(x, y, x + 1, y + h, STEEL_0);
        graphics.fill(x, y + h - 1, x + w, y + h, STEEL_3);
        graphics.fill(x + w - 1, y, x + w, y + h, STEEL_3);
    }

    /** A metal button with the orange (or {@code accent}) lip, label in the small font. */
    public static void button(GuiGraphics graphics, int x, int y, int w, int h, String label, int accent, boolean hover, boolean enabled) {
        int face = !enabled ? STEEL_1 : hover ? STEEL_3 : STEEL_2;
        graphics.fill(x, y, x + w, y + h, face);
        graphics.fill(x, y + h - 1, x + w, y + h, STEEL_0);
        graphics.fill(x + w - 1, y, x + w, y + h, STEEL_0);
        graphics.fill(x, y, x + 1, y + h - 1, dim(face, 140));
        int lip = enabled ? accent : STEEL_3;
        graphics.fill(x + 1, y, x + w - 1, y + 1, lip);
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, dim(lip, 66));
        if (label != null && !label.isEmpty()) {
            centered(graphics, x + w / 2, y + (h - 5) / 2 + 1, label, enabled ? (hover ? WHITE : TEXT) : TEXT_D, SHADOW);
        }
    }

    /** A tiny 7×7 button with a mini icon (queue up / down / remove). */
    public static void tinyButton(GuiGraphics graphics, int x, int y, String icon, int color, boolean hover) {
        graphics.fill(x, y, x + 7, y + 7, hover ? STEEL_3 : STEEL_2);
        box(graphics, x, y, 7, 7, STEEL_0);
        icon(graphics, icon, x + 3, y + 3, hover ? WHITE : color);
    }

    /** A round lamp, lit or dark. */
    public static void lamp(GuiGraphics graphics, int cx, int cy, int color, boolean on) {
        int face = on ? color : dim(color, 25);
        graphics.fill(cx - 3, cy - 2, cx + 4, cy + 3, STEEL_0);
        graphics.fill(cx - 2, cy - 3, cx + 3, cy + 4, STEEL_0);
        graphics.fill(cx - 2, cy - 1, cx + 3, cy + 2, face);
        graphics.fill(cx - 1, cy - 2, cx + 2, cy + 3, face);
        if (on) {
            graphics.fill(cx - 4, cy - 4, cx + 5, cy + 5, alpha(color, 0x30));
            graphics.fill(cx - 1, cy - 1, cx, cy, WHITE);
        }
    }

    /** The '?' help line along the bottom of a screen; {@code x, y} is where the text starts. */
    public static void help(GuiGraphics graphics, int x, int y, String text, int max) {
        text(graphics, x, y, clip(text, max), TEXT);
    }

    /** Is (mx, my) inside the box? */
    public static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
