package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import com.wrights.platform.client.Layers;
import com.wrights.platform.client.Eyes;

/**
 * The weld where the Basic Assembler's arm solders a part on: a flickering glow, its light on the bench, and a shower of
 * sparks. All of it follows from how long the arm has soldered, so nothing is kept between frames. In the bench model's pixels.
 */
final class BenchWeld {
    /** Seconds a spark lives. */
    static final float LIFE = 0.33F;
    static final int SPARKS = 26;

    private static final int OUTER = 0xFFA640;
    private static final int INNER = 0xFFF1C8;
    private static final int SPARK = 0xFFB347;
    private static final int HOT_SPARK = 0xFFF3CF;
    /** Radius of the glow and of its core. */
    private static final float OUTER_RADIUS = 0.14F * 16.0F;
    private static final float INNER_RADIUS = 0.055F * 16.0F;
    private static final float OUTER_ALPHA = 0.8F;
    /** How far the glow is drawn towards the eye, so the hand does not cut it in two. */
    private static final float NEARER = 0.7F;
    private static final float POOL_RADIUS = 4.0F;
    private static final float POOL_ALPHA = 0.3F;
    private static final float FLICKERS_PER_SECOND = 24.0F;
    /** Pixels a second, and a second each second. */
    private static final float SPEED = 17.0F;
    private static final float GRAVITY = 75.0F;

    /** A spark {@code offset} from the weld, {@code size} wide. */
    record Spark(Vector3f offset, float size, int color) {
    }

    private BenchWeld() {
    }

    /**
     * @param at the weld, in the pose's pixels
     * @param time seconds since the arm began to solder this part
     * @param lasts seconds it solders; the last sparks fall a little longer
     * @param quarters how the bench is turned, to face the glow to the eye
     */
    static void draw(PoseStack pose, MultiBufferSource buffers, Vector3f at, float time, float lasts, int quarters) {
        draw(pose, buffers, at, time, lasts, quarters, BenchArm.MAT);
    }

    /** @param floor how high the surface is that its light falls on */
    static void draw(PoseStack pose, MultiBufferSource buffers, Vector3f at, float time, float lasts, int quarters, float floor) {
        var minecraft = Minecraft.getInstance();
        int count = switch (minecraft.options.particles().get()) {
            case ALL -> SPARKS;
            case DECREASED -> SPARKS / 2;
            case MINIMAL -> SPARKS / 5;
        };
        VertexConsumer cubes = null;
        for (int i = 0; i < count; i++) {
            Spark spark = spark(i, count, time, lasts);
            if (spark != null) {
                cubes = cubes == null ? buffers.getBuffer(Layers.SPARKS) : cubes;
                cube(cubes, pose.last(), new Vector3f(at).add(spark.offset()), spark.size() / 2.0F, 0xFF000000 | spark.color());
            }
        }
        if (time < 0.0F || time >= lasts) {
            return;
        }
        float flicker = flicker(time);
        VertexConsumer light = buffers.getBuffer(Layers.LAMP);
        BenchLamp.disc(light, pose.last(), new Vector3f(at.x, floor + 0.04F, at.z), POOL_RADIUS, POOL_ALPHA * flicker, OUTER);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(quarters * 90.0F));
        pose.mulPose(Eyes.facing());
        pose.translate(0.0F, 0.0F, NEARER);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));
        BenchLamp.disc(light, pose.last(), new Vector3f(), OUTER_RADIUS, OUTER_ALPHA * flicker, OUTER);
        BenchLamp.disc(light, pose.last(), new Vector3f(), INNER_RADIUS, 1.0F, INNER);
        pose.popPose();
    }

    /** Uneven, between half and full. */
    static float flicker(float time) {
        return 0.5F + 0.5F * random(Mth.floor(time * FLICKERS_PER_SECOND), 91);
    }

    /** Spark {@code index} of {@code count} at {@code time}, or null while there is none. One follows the other in each place. */
    @Nullable
    static Spark spark(int index, int count, float time, float lasts) {
        float turn = time / LIFE + (float) index / count;
        int round = Mth.floor(turn);
        float age = (turn - round) * LIFE;
        float born = time - age;
        if (born < 0.0F || born >= lasts) {
            return null;
        }
        int seed = round * SPARKS + index;
        float angle = Mth.TWO_PI * random(seed, 1);
        float out = SPEED * (0.4F + 0.6F * random(seed, 2));
        float up = SPEED * (0.15F + 0.75F * random(seed, 3));
        Vector3f offset = new Vector3f(out * Mth.sin(angle) * age, up * age - GRAVITY * age * age / 2.0F, out * Mth.cos(angle) * age);
        float size = 16.0F * Mth.lerp(random(seed, 4), 0.006F, 0.011F);
        return new Spark(offset, size, random(seed, 5) < 1.0F / 3.0F ? HOT_SPARK : SPARK);
    }

    /** 0 to 1, always the same for the same numbers. */
    private static float random(int seed, int salt) {
        int h = Mth.murmurHash3Mixer(seed * 31 + salt * 7919);
        return (h >>> 8) / (float) (1 << 24);
    }

    private static void cube(VertexConsumer out, PoseStack.Pose pose, Vector3f c, float r, int color) {
        for (int axis = 0; axis < 3; axis++) {
            for (int side = -1; side <= 1; side += 2) {
                for (int corner = 0; corner < 4; corner++) {
                    float a = corner == 0 || corner == 3 ? -r : r;
                    float b = corner < 2 ? -r : r;
                    float n = side * r;
                    out.addVertex(pose, c.x + (axis == 0 ? n : a), c.y + (axis == 1 ? n : axis == 0 ? a : b), c.z + (axis == 2 ? n : b)).setColor(color);
                }
            }
        }
    }
}
