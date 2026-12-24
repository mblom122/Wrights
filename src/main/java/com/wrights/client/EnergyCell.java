package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The animated energy readouts of the hangars (the concept's {@code energy.py}): a column of 4px cells
 * on the Wright Hangar and a ring of 27 cells round the porthole of the Personal Wrightport. Lit cells run
 * green to cyan up the bar, the whole bar turns amber under 35% and blinks red under 15%; a shine band
 * sweeps up, and the top cell flickers while it is only partly full. The art holds the empty cells.
 */
final class EnergyCell {
    private static final int EMPTY = PixelUi.rgb(14, 24, 28);
    private static final int BASE = PixelUi.rgb(10, 20, 24);
    private static final int FUSION = PixelUi.rgb(206, 226, 234);
    static final String INFINITY = "\u221E";
    private static final int RING_CELLS = 27;
    private static final double RING_START = 135.0D;
    private static final double RING_SWEEP = 270.0D;

    /** Ring pixels relative to the centre, with the cell each belongs to; built once per ring size. */
    private static int ringR0 = -1;
    private static int ringR1 = -1;
    private static int[] ringPixels = new int[0];

    private EnergyCell() {
    }

    static float level(int stored, int capacity) {
        return capacity <= 0 ? 0.0F : Math.max(0.0F, Math.min(1.0F, stored / (float) capacity));
    }

    static double seconds() {
        return (System.currentTimeMillis() % 1_000_000L) / 1000.0D;
    }

    /** Cell colour by height {@code frac} up the bar; the whole bar goes amber, then red, when low. */
    static int color(float level, float frac) {
        if (level < 0.15F) {
            return PixelUi.RED;
        }
        if (level < 0.35F) {
            return PixelUi.AMBER;
        }
        return lerp(PixelUi.GREEN, PixelUi.CYAN, frac);
    }

    static int lerp(int a, int b, float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        int r = (int) (((a >> 16) & 255) + ((((b >> 16) & 255) - ((a >> 16) & 255)) * t));
        int g = (int) (((a >> 8) & 255) + ((((b >> 8) & 255) - ((a >> 8) & 255)) * t));
        int bl = (int) ((a & 255) + (((b & 255) - (a & 255)) * t));
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** How lit cell {@code k} of {@code cells} is, 0..1, with the partial top cell flickering. */
    private static float amount(int k, int cells, float level, double t, float partialFloor) {
        float lit = level * cells;
        float amount;
        if (k + 1 <= lit) {
            amount = 1.0F;
        } else if (k < lit) {
            amount = partialFloor + (1.0F - partialFloor) * (lit - k) * (float) (0.75D + 0.25D * Math.sin(t * 18.0D));
        } else {
            amount = 0.0F;
        }
        if (level < 0.15F && ((int) (t * 4.0D)) % 2 == 1) {
            amount *= 0.25F;
        }
        return amount;
    }

    private static int fill(int color, float amount, float frac, double t) {
        double band = (t * 0.9D) % 1.4D - 0.2D;
        float shine = (float) Math.max(0.0D, 1.0D - Math.abs(frac - band) * 6.0D);
        return lerp(lerp(BASE, color, amount), PixelUi.WHITE, shine * 0.45F * amount);
    }

    /**
     * The column: the glass at ({@code gx, gy}) is {@code gw × gh}; cells are 3px tall on a 4px pitch
     * from the bottom, like the art.
     */
    static void column(GuiGraphics graphics, int gx, int gy, int gw, int gh, float level, double t) {
        int cells = (gh - 1) / 4;
        for (int k = 0; k < cells; k++) {
            int cy = gy + gh - 4 * (k + 1);
            float frac = k / (float) Math.max(1, cells - 1);
            float amount = amount(k, cells, level, t, 0.35F);
            if (amount <= 0.0F) {
                continue;
            }
            int col = fill(color(level, frac), amount, frac, t);
            graphics.fill(gx + 1, cy, gx + gw - 1, cy + 3, col);
            graphics.fill(gx + 1, cy, gx + gw - 1, cy + 1, lerp(col, PixelUi.WHITE, 0.25F));
            if (amount > 0.5F) {
                // a little glow either side of a lit cell
                graphics.fill(gx, cy, gx + 1, cy + 3, PixelUi.alpha(color(level, frac), 0x40));
                graphics.fill(gx + gw - 1, cy, gx + gw, cy + 3, PixelUi.alpha(color(level, frac), 0x40));
            }
        }
    }

    /** The ring of cells between radii {@code r0} and {@code r1} round ({@code cx, cy}); the gap is at the bottom. */
    static void ring(GuiGraphics graphics, int cx, int cy, int r0, int r1, float level, double t) {
        int[] pixels = ringPixels(r0, r1);
        for (int i = 0; i < pixels.length; i += 3) {
            int cell = pixels[i + 2];
            float frac = cell / (float) (RING_CELLS - 1);
            float amount = amount(cell, RING_CELLS, level, t, 0.45F);
            if (amount <= 0.0F) {
                continue;
            }
            int x = cx + pixels[i];
            int y = cy + pixels[i + 1];
            graphics.fill(x, y, x + 1, y + 1, fill(color(level, frac), amount, frac, t));
        }
    }

    /** The ring with a running Fusion Core: every cell lit in white, with the shine still going round. */
    static void fusionRing(GuiGraphics graphics, int cx, int cy, int r0, int r1, double t) {
        int[] pixels = ringPixels(r0, r1);
        for (int i = 0; i < pixels.length; i += 3) {
            int x = cx + pixels[i];
            int y = cy + pixels[i + 1];
            graphics.fill(x, y, x + 1, y + 1, fill(FUSION, 1.0F, pixels[i + 2] / (float) (RING_CELLS - 1), t));
        }
    }

    private static int[] ringPixels(int r0, int r1) {
        if (r0 == ringR0 && r1 == ringR1) {
            return ringPixels;
        }
        List<int[]> found = new ArrayList<>();
        double inner = r0 - 0.5D;
        double outer = r1 + 0.5D;
        for (int dy = -r1 - 1; dy <= r1 + 1; dy++) {
            for (int dx = -r1 - 1; dx <= r1 + 1; dx++) {
                double r = Math.sqrt(dx * dx + dy * dy);
                if (r < inner || r > outer) {
                    continue;
                }
                double angle = Math.toDegrees(Math.atan2(dy, dx));
                double along = ((angle - RING_START) % 360.0D + 360.0D) % 360.0D;
                if (along >= RING_SWEEP) {
                    continue;
                }
                double per = RING_SWEEP / RING_CELLS;
                int cell = (int) (along / per);
                double inCell = along - cell * per;
                if (inCell < 1.2D || inCell > per - 1.2D) {
                    continue;
                }
                found.add(new int[] {dx, dy, cell});
            }
        }
        int[] out = new int[found.size() * 3];
        for (int i = 0; i < found.size(); i++) {
            out[i * 3] = found.get(i)[0];
            out[i * 3 + 1] = found.get(i)[1];
            out[i * 3 + 2] = found.get(i)[2];
        }
        ringR0 = r0;
        ringR1 = r1;
        ringPixels = out;
        return out;
    }

    /** The percent on the LCD under the cell or ring; {@code x, y, w} is the LCD box. */
    static void readout(GuiGraphics graphics, Font font, int x, int y, int w, float level) {
        String text = Math.round(level * 100.0F) + "%";
        int color = color(level, 1.0F);
        graphics.drawString(font, text, x + (w - font.width(text)) / 2 + 1, y + 2, color, false);
    }

    /** An infinity sign on the LCD instead of the percent. */
    static void fusionReadout(GuiGraphics graphics, Font font, int x, int y, int w) {
        graphics.drawString(font, INFINITY, x + (w - font.width(INFINITY)) / 2 + 1, y + 2, PixelUi.WHITE, false);
    }

    static List<Component> tooltip(int stored, int capacity) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("screen.wrights.energy_title"));
        lines.add(Component.translatable("screen.wrights.energy_amount", WrightsUi.count(stored), WrightsUi.count(capacity))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        return lines;
    }
}
