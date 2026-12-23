package com.wrights.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;

import org.joml.Vector3f;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;

/**
 * The light from the Basic Assembler's desk lamp: a yellow pool on the bench and a very faint cone down to it, in the bench
 * model's pixels. It is added to what is there and leaves no depth, so nothing behind it goes missing. Extends
 * {@link RenderType} only to reach the render state pieces; it is never instantiated.
 */
final class BenchLamp extends RenderType {
    /** Light added to what is there. */
    static final RenderType LIGHT = create("wrights_bench_lamp", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, false,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .createCompositeState(false));

    /** Small solid things that shine by themselves. */
    static final RenderType SPARKS = create("wrights_bench_sparks", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    private static final int COLOR = 0xFFEE70;
    /** Middle of the lamp's glass, and of the pool of light on the mat. */
    private static final Vector3f GLASS = new Vector3f(3.37F, 14.6F, 2.3F);
    private static final Vector3f POOL = new Vector3f(7.5F, BenchArm.MAT + 0.03F, 7.4F);
    private static final float GLASS_RADIUS = 1.1F;
    private static final float POOL_RADIUS = 3.0F;
    private static final float POOL_ALPHA = 0.42F;
    /** All the cone's shells together; both walls of each are seen. */
    private static final float CONE_ALPHA = 0.07F;
    private static final int SIDES = 20;
    private static final int RINGS = 6;
    private static final int SHELLS = 5;

    private BenchLamp(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }

    /** @param strength 0 to 1, for when it comes on */
    static void draw(PoseStack.Pose pose, MultiBufferSource buffers, float strength) {
        VertexConsumer out = buffers.getBuffer(LIGHT);
        disc(out, pose, POOL, POOL_RADIUS, POOL_ALPHA * strength, COLOR);
        // Shells inside each other, so the cone has no hard edge.
        for (int shell = 1; shell <= SHELLS; shell++) {
            float size = (float) shell / SHELLS;
            wall(out, pose, GLASS, GLASS_RADIUS * size, CONE_ALPHA * strength / (2 * SHELLS), POOL, POOL_RADIUS * size, 0.0F, COLOR);
        }
    }

    /** A level disc of light, brightest in the middle. */
    static void disc(VertexConsumer out, PoseStack.Pose pose, Vector3f middle, float radius, float alpha, int color) {
        for (int ring = 0; ring < RINGS; ring++) {
            float inner = (float) ring / RINGS;
            float outer = (ring + 1.0F) / RINGS;
            wall(out, pose, middle, radius * inner, alpha * fade(inner), middle, radius * outer, alpha * fade(outer), color);
        }
    }

    /** 1 in the middle, nothing at the edge. */
    private static float fade(float radius) {
        float in = 1.0F - radius * radius;
        return in * in;
    }

    private static void wall(VertexConsumer out, PoseStack.Pose pose, Vector3f from, float fromRadius, float fromAlpha, Vector3f to, float toRadius, float toAlpha,
            int color) {
        for (int i = 0; i < SIDES; i++) {
            float a = Mth.TWO_PI * i / SIDES;
            float b = Mth.TWO_PI * (i + 1) / SIDES;
            point(out, pose, from, fromRadius, a, fromAlpha, color);
            point(out, pose, to, toRadius, a, toAlpha, color);
            point(out, pose, to, toRadius, b, toAlpha, color);
            point(out, pose, from, fromRadius, b, fromAlpha, color);
        }
    }

    private static void point(VertexConsumer out, PoseStack.Pose pose, Vector3f middle, float radius, float angle, float alpha, int color) {
        out.addVertex(pose, middle.x + radius * Mth.sin(angle), middle.y, middle.z + radius * Mth.cos(angle)).setColor((Math.round(alpha * 255.0F) << 24) | color);
    }
}
