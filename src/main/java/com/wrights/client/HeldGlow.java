package com.wrights.client;

import java.util.LinkedHashSet;
import java.util.Set;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;

import com.wrights.drone.WrightTier;

/**
 * The shell of light round a block that a Tempest or Apex wright holds. Tempest projects a hologram: a lined film with
 * bright edges and a scan that slides down over it. Apex wraps the block in energy: it spreads from where the beam
 * strikes the top, runs down the sides and gathers underneath, inside a halo that breathes.
 *
 * <p>Drawn in the block's own space, a block one unit across with its middle at the origin and up along y, so the pose
 * decides the size. The order matters: first the block through an {@link InOrder}, or it covers the light in front of
 * it, then the wright's hull, then this, and last the wright's see-through parts, which write depth and would cut it off.
 */
final class HeldGlow {
    /** From the middle of the block to the shell, where the block's own faces are at 0.5. */
    static final float SHELL = 0.57F;
    /** The furthest out any of the light reaches when the block is held. */
    static final float HALO = 0.68F;
    /** How much bigger the shell is when the fabricator starts to close; it tightens round the block. */
    private static final float OPEN = 1.4F;
    /** The solid part of an edge, and how far its light reaches in over the face. */
    private static final float EDGE = 0.05F;
    private static final float EDGE_LIGHT = 0.2F;
    /** Below this size over distance the shell is a few pixels wide and only its film is drawn. */
    private static final float FINE = 0.004F;

    private static final int CYAN = 0x26DDFF;
    private static final int LIGHT_CYAN = 0x96FAFF;
    private static final int ENERGY = 0x00CBED;
    private static final int LIGHT_ENERGY = 0xAEFFFF;
    private static final int WHITE = 0xFFFFFF;

    private static final double SCAN_SECONDS = 1.8;
    private static final int LINES = 4;
    private static final double FLOW_SECONDS = 1.1;
    private static final double BREATH_SECONDS = 1.6;

    /** Each face as its outward, sideways and up directions: the four sides, the top and the bottom. */
    private static final float[][] FACES = {
            {0, 0, 1, 1, 0, 0, 0, 1, 0}, {0, 0, -1, -1, 0, 0, 0, 1, 0}, {1, 0, 0, 0, 0, -1, 0, 1, 0}, {-1, 0, 0, 0, 0, 1, 0, 1, 0},
            {0, 1, 0, 1, 0, 0, 0, 0, -1}, {0, -1, 0, 1, 0, 0, 0, 0, 1}};
    private static final int SIDES = 4;

    private final VertexConsumer out;
    private final Matrix4f pose;
    /** How strong all of the light is. */
    private final float strength;

    private HeldGlow(VertexConsumer out, Matrix4f pose, float strength) {
        this.out = out;
        this.pose = pose;
        this.strength = strength;
    }

    /** Whether a Fabricator Head of this tier holds its block in light. */
    static boolean wraps(int tier) {
        return tier >= WrightTier.TEMPEST;
    }

    /** @param hold how far the fabricator has closed on the block, 0 to 1 */
    static void draw(PoseStack pose, MultiBufferSource buffers, int tier, double seconds, float hold) {
        if (wraps(tier) && hold > 0.01F) {
            draw(pose, buffers.getBuffer(Light.TYPE), tier, seconds, hold);
        }
    }

    /** Draws to {@code out} directly, which needs no render type and so can be tested without the game. */
    static void draw(PoseStack pose, VertexConsumer out, int tier, double seconds, float hold) {
        float closed = Math.min(1.0F, hold);
        pose.pushPose();
        float scale = Mth.lerp(closed, OPEN, 1.0F);
        pose.scale(scale, scale, scale);
        Matrix4f at = pose.last().pose();
        HeldGlow glow = new HeldGlow(out, at, closed);
        boolean fine = fine(at);
        if (tier >= WrightTier.APEX) {
            glow.energy(seconds, fine);
        } else {
            glow.hologram(seconds, fine);
        }
        pose.popPose();
    }

    /** The pose is relative to the camera, so its translation is the distance. */
    private static boolean fine(Matrix4f at) {
        float size = at.m00() * at.m00() + at.m01() * at.m01() + at.m02() * at.m02();
        float distance = at.m30() * at.m30() + at.m31() * at.m31() + at.m32() * at.m32();
        return size >= distance * FINE * FINE;
    }

    private void hologram(double seconds, boolean fine) {
        // A projector is never quite steady.
        float flicker = 0.92F + 0.08F * Mth.sin((float) (seconds * 23.0 % Mth.TWO_PI)) * Mth.sin((float) (seconds * 7.0 % Mth.TWO_PI));
        // Faint, as the cone of the hologram also lies in front of the block.
        film(SHELL, argb(0.12F * flicker, CYAN), argb(0.08F * flicker, CYAN));
        if (!fine) {
            return;
        }
        float line = 2.0F * SHELL / LINES;
        float drift = part(seconds, SCAN_SECONDS * 2.0) * line;
        for (int i = 0; i < LINES; i++) {
            float y = SHELL - drift - i * line;
            band(y, Math.max(-SHELL, y - 0.035F), argb(0.4F * flicker, LIGHT_CYAN), argb(0.4F * flicker, LIGHT_CYAN));
        }
        edges(SHELL, argb(0.95F * flicker, LIGHT_CYAN), argb(0.45F * flicker, CYAN));
        flow(part(seconds, SCAN_SECONDS), 0.35F, argb(0.0F, CYAN), argb(0.8F, LIGHT_CYAN));
    }

    private void energy(double seconds, boolean fine) {
        float breath = 0.5F + 0.5F * Mth.sin(part(seconds, BREATH_SECONDS) * Mth.TWO_PI);
        film(SHELL, argb(0.2F + 0.08F * breath, LIGHT_ENERGY), argb(0.13F + 0.06F * breath, ENERGY));
        if (!fine) {
            return;
        }
        edges(SHELL, argb(1.0F, LIGHT_ENERGY), argb(0.6F, ENERGY));
        float flow = part(seconds, FLOW_SECONDS);
        flow(flow, 0.6F, argb(0.0F, ENERGY), argb(0.95F, WHITE));
        flow((flow + 0.5F) % 1.0F, 0.6F, argb(0.0F, ENERGY), argb(0.95F, WHITE));
        film(Mth.lerp(breath, 0.62F, HALO), argb(0.1F - 0.05F * breath, ENERGY), argb(0.1F - 0.05F * breath, ENERGY));
    }

    /** All six faces, {@code half} from the middle, with one colour at the top and one at the bottom. */
    private void film(float half, int top, int bottom) {
        for (int face = 0; face < FACES.length; face++) {
            int high = face == SIDES + 1 ? bottom : top;
            int low = face == SIDES ? top : bottom;
            rect(face, half, -half, half, -half, half, low, low, high, high);
        }
    }

    /** A bright frame on every face, with its light fading in over the face. */
    private void edges(float half, int edge, int light) {
        int clear = light & 0xFFFFFF;
        float in = half - EDGE;
        float faded = in - EDGE_LIGHT;
        for (int face = 0; face < FACES.length; face++) {
            rect(face, half, -half, half, in, half, edge, edge, edge, edge);
            rect(face, half, -half, half, -half, -in, edge, edge, edge, edge);
            rect(face, half, -half, -in, -in, in, edge, edge, edge, edge);
            rect(face, half, in, half, -in, in, edge, edge, edge, edge);
            rect(face, half, -in, in, faded, in, clear, clear, light, light);
            rect(face, half, -in, in, -in, -faded, light, light, clear, clear);
            rect(face, half, -in, -faded, -in, in, light, clear, clear, light);
            rect(face, half, faded, in, -in, in, clear, light, light, clear);
        }
    }

    /** A band round the four sides from {@code high} down to {@code low}. */
    private void band(float high, float low, int highColor, int lowColor) {
        for (int side = 0; side < SIDES; side++) {
            rect(side, SHELL, -SHELL, SHELL, low, high, lowColor, lowColor, highColor, highColor);
        }
    }

    /**
     * Light on its way from the middle of the top, out to its edges, down the sides and in under the block.
     *
     * @param at how far it has come, 0 to 1
     * @param length of its tail, in blocks
     */
    private void flow(float at, float length, int tail, int head) {
        // The tail goes all the way in before the next one starts.
        float front = at * (4.0F * SHELL + length);
        float back = front - length;
        for (int part = 0; part < 3; part++) {
            float start = part == 0 ? 0.0F : part == 1 ? SHELL : 3.0F * SHELL;
            float end = part == 0 ? SHELL : part == 1 ? 3.0F * SHELL : 4.0F * SHELL;
            float from = Math.max(back, start);
            float to = Math.min(front, end);
            if (from >= to) {
                continue;
            }
            int fromColor = mix((from - back) / length, tail, head);
            int toColor = mix((to - back) / length, tail, head);
            if (part == 1) {
                band(2.0F * SHELL - from, 2.0F * SHELL - to, fromColor, toColor);
            } else if (part == 0) {
                square(SIDES, from, to, fromColor, toColor);
            } else {
                square(SIDES + 1, end - from, end - to, fromColor, toColor);
            }
        }
    }

    /** A square ring on the top or the bottom, between two distances from its middle. */
    private void square(int face, float a, float b, int aColor, int bColor) {
        quad(face, SHELL, -a, a, a, a, b, b, -b, b, aColor, aColor, bColor, bColor);
        quad(face, SHELL, a, -a, -a, -a, -b, -b, b, -b, aColor, aColor, bColor, bColor);
        quad(face, SHELL, a, a, a, -a, b, -b, b, b, aColor, aColor, bColor, bColor);
        quad(face, SHELL, -a, -a, -a, a, -b, b, -b, -b, aColor, aColor, bColor, bColor);
    }

    /** Colours go round from the low left corner: low left, low right, high right, high left. */
    private void rect(int face, float half, float left, float right, float low, float high, int a, int b, int c, int d) {
        quad(face, half, left, low, right, low, right, high, left, high, a, b, c, d);
    }

    private void quad(int face, float half, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, int a, int b, int c, int d) {
        vertex(FACES[face], half, ax, ay, a);
        vertex(FACES[face], half, bx, by, b);
        vertex(FACES[face], half, cx, cy, c);
        vertex(FACES[face], half, dx, dy, d);
    }

    private void vertex(float[] f, float half, float x, float y, int color) {
        int alpha = Math.round((color >>> 24) * this.strength);
        this.out.addVertex(this.pose, f[0] * half + f[3] * x + f[6] * y, f[1] * half + f[4] * x + f[7] * y, f[2] * half + f[5] * x + f[8] * y)
                .setColor(alpha << 24 | color & 0xFFFFFF);
    }

    /** How far into its present round something is that takes {@code period} seconds, 0 to 1. */
    private static float part(double seconds, double period) {
        double turns = seconds / period;
        return (float) (turns - Math.floor(turns));
    }

    private static int mix(float t, int from, int to) {
        return net.minecraft.util.FastColor.ARGB32.lerp(Mth.clamp(t, 0.0F, 1.0F), from, to);
    }

    private static int argb(float alpha, int rgb) {
        return Mth.clamp(Math.round(alpha * 255.0F), 0, 255) << 24 | rgb;
    }

    /**
     * Passes a block's quads on, and can then send them at once. The game keeps most block render types back until
     * all entities are drawn, which would put the block over the light in front of it.
     */
    static final class InOrder implements MultiBufferSource {
        private final MultiBufferSource buffers;
        private final Set<RenderType> used = new LinkedHashSet<>();

        InOrder(MultiBufferSource buffers) {
            this.buffers = buffers;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            this.used.add(type);
            return this.buffers.getBuffer(type);
        }

        void send() {
            if (this.buffers instanceof BufferSource source) {
                this.used.forEach(source::endBatch);
            }
            this.used.clear();
        }
    }

    /** Extends {@link RenderType} only to reach the render state pieces; it is never instantiated. */
    private static final class Light extends RenderType {
        /** Plain see-through colour, always full bright. Writes no depth, so nothing behind it goes missing. */
        static final RenderType TYPE = create("wrights_held_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL)
                        .createCompositeState(false));

        private Light(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload,
                Runnable setup, Runnable clear) {
            super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
        }
    }
}
