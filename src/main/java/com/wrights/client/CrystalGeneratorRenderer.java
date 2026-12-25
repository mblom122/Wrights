package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

import org.joml.Vector3f;

import com.wrights.power.CrystalGeneratorBlock;
import com.wrights.power.CrystalGeneratorBlockEntity;

/**
 * What moves on a Crystal Generator: the crystal, the flat ring round it, and the light. Still and dim while nothing burns. While
 * it does the crystal turns and glows, the ring turns the other way round it with its inner face lit, a ring of violet plasma
 * runs inside it, four thin bars of light reach in to the crystal, and each of the four claws over it shoots a thin violet laser
 * down on it, as the Crystal Grower's. Stronger and faster under Resonance Overdrive.
 */
public class CrystalGeneratorRenderer implements BlockEntityRenderer<CrystalGeneratorBlockEntity> {
    private static final int VIOLET = 0xC79BFF;
    private static final int PLASMA = 0xA868FF;
    private static final int HALO = 0x9A5CFF;
    private static final int BAR = 0xD8C2FF;
    private static final int WHITE = 0xF4ECFF;
    /** Where the plasma lies: level with the underside of the ring, in blocks above the floor. */
    private static final float PLASMA_HEIGHT = 15.4F / 16.0F;
    /** The plasma ring: from the middle to the middle of its tube, and half the tube's width. */
    private static final float PLASMA_RADIUS = 4.3F / 16.0F;
    private static final float PLASMA_TUBE = 0.55F / 16.0F;
    /** The soft light round the plasma reaches this far to each side of it. */
    private static final float HALO_REACH = 1.3F / 16.0F;
    /** A bar of light: from where to where, counted from the middle, and half its width. */
    private static final float BAR_FROM = 0.6F / 16.0F;
    private static final float BAR_TO = 4.6F / 16.0F;
    private static final float BAR_HALF = 0.125F / 16.0F;
    private static final int PLASMA_PIECES = 32;
    private static final float BOB = 0.035F;
    // The lasers, in model pixels from the middle. They have the Crystal Grower's colours and build.
    private static final int LASER = 0xA050FF;
    private static final int LASER_LIGHT = 0xE0C4FF;
    private static final int PURE_WHITE = 0xFFFFFF;
    /** Where a laser leaves the gold tip of its claw, and where it meets the crystal. */
    private static final float LASER_FROM_OUT = 2.5F;
    private static final float LASER_FROM_Y = 24.25F;
    private static final float LASER_TO_OUT = 1.45F;
    private static final float LASER_TO_Y = 19.7F;
    /** Ticks between two pulses down a laser. */
    private static final float PULSE_EVERY = 26.0F;
    private static final float PULSE_EVERY_OVERDRIVE = 13.0F;
    private static final Direction[] SIDES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};

    public CrystalGeneratorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(CrystalGeneratorBlockEntity generator, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (generator.getLevel() == null) {
            return;
        }
        BlockState state = generator.getBlockState();
        boolean over = state.getValue(CrystalGeneratorBlock.OVERDRIVE);
        float glow = generator.glow(partialTick);
        double now = generator.getLevel().getGameTime() + (double) partialTick;
        float breath = 0.5F + 0.5F * Mth.sin((float) (now * (over ? 0.22 : 0.11)));
        float height = CrystalGeneratorBlockEntity.CRYSTAL_HEIGHT;
        float bob = glow * BOB * Mth.sin((float) (now * 0.07));

        pose.pushPose();
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(CrystalGeneratorBlock.FACING).toYRot()));

        // The ring: it turns the other way than the crystal, lit by the world, its inner face and panels by themselves.
        int around = LevelRenderer.getLightColor(generator.getLevel(), generator.getBlockPos().above());
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-generator.ring(partialTick)));
        pose.translate(-0.5F, 0.0F, -0.5F);
        shaded(pose, buffers, PartModels.CRYSTAL_GENERATOR_RING, around);
        if (state.getValue(CrystalGeneratorBlock.LIT)) {
            PartModels.render(pose, buffers, over ? PartModels.CRYSTAL_GENERATOR_RING_OVER : PartModels.CRYSTAL_GENERATOR_RING_ON, PartModels.FULL_BRIGHT, 0xFFFFFFFF);
        }
        pose.popPose();

        // The crystal: lit by the world while it is still, by itself while it burns.
        pose.pushPose();
        pose.translate(0.0F, bob, 0.0F);
        pose.mulPose(Axis.YP.rotationDegrees(generator.spin(partialTick)));
        pose.translate(-0.5F, 0.0F, -0.5F);
        PartModels.render(pose, buffers, PartModels.CRYSTAL_GENERATOR_CRYSTAL, glow > 0.5F ? PartModels.FULL_BRIGHT : around, 0xFFFFFFFF);
        if (buffers instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(Sheets.cutoutBlockSheet());
        }
        if (glow > 0.01F) {
            shell(pose, buffers, height, 1.22F, glow * (0.30F + 0.20F * breath), VIOLET);
            if (over) {
                shell(pose, buffers, height, 1.5F, glow * (0.16F + 0.16F * (1.0F - breath)), WHITE);
            }
        }
        pose.popPose();

        if (glow > 0.01F) {
            VertexConsumer out = buffers.getBuffer(RenderType.lightning());
            lasers(out, pose, now, glow, over, bob * 16.0F, Minecraft.getInstance().gameRenderer.getMainCamera());
            pose.translate(0.0F, PLASMA_HEIGHT, 0.0F);
            float strong = over ? 1.3F : 1.0F;
            // The plasma runs round: a wave of light goes along it.
            float run = (float) (now * (over ? 0.16 : 0.08));
            plasma(out, pose, PLASMA_TUBE * strong, run, glow * (0.55F + 0.2F * breath) * (over ? 1.0F : 0.85F));
            halo(out, pose, HALO_REACH * strong, glow * (over ? 0.24F : 0.15F) * (0.8F + 0.2F * breath));
            for (int bar = 0; bar < 4; bar++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(45.0F + bar * 90.0F));
                // Each bar flickers by itself.
                float flicker = 0.65F + 0.35F * Mth.sin((float) (now * (over ? 0.9 : 0.45) + bar * 1.7));
                float strength = glow * flicker;
                bar(out, pose, BAR_HALF * 2.0F * strong, argb(0.5F * strength, BAR));
                bar(out, pose, BAR_HALF * strong, argb(0.85F * strength, WHITE));
                pose.popPose();
            }
        }
        pose.popPose();
    }

    /**
     * A part that turns, drawn with the light and shade a block has: full from above, less on its sides, least from below,
     * going smoothly from one to the next as it turns.
     */
    private static void shaded(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation id, int light) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(id);
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        var at = pose.last();
        RandomSource random = RandomSource.create(42L);
        Vector3f normal = new Vector3f();
        Vector3f edge = new Vector3f();
        for (Direction side : SIDES) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(null, side, random, ModelData.EMPTY, null)) {
                int[] v = quad.getVertices();
                int step = v.length / 4;
                float x = Float.intBitsToFloat(v[0]);
                float y = Float.intBitsToFloat(v[1]);
                float z = Float.intBitsToFloat(v[2]);
                normal.set(Float.intBitsToFloat(v[step]) - x, Float.intBitsToFloat(v[step + 1]) - y, Float.intBitsToFloat(v[step + 2]) - z);
                edge.set(Float.intBitsToFloat(v[3 * step]) - x, Float.intBitsToFloat(v[3 * step + 1]) - y, Float.intBitsToFloat(v[3 * step + 2]) - z);
                normal.cross(edge);
                at.normal().transform(normal);
                float shade = 1.0F;
                if (normal.lengthSquared() > 1.0E-12F) {
                    normal.normalize();
                    shade = 0.6F * normal.x * normal.x + 0.8F * normal.z * normal.z + (normal.y > 0.0F ? 1.0F : 0.5F) * normal.y * normal.y;
                }
                out.putBulkData(at, quad, shade, shade, shade, 1.0F, light, OverlayTexture.NO_OVERLAY);
            }
        }
    }

    /**
     * A thin laser from the gold tip of each claw down to the upper part of the crystal: a bright core in a soft glow that
     * flickers, a pulse that runs down it, and a small bright spot where it lands. {@code pose} is in the middle of the block.
     *
     * @param lift how far the crystal has risen, in model pixels
     */
    private static void lasers(VertexConsumer out, PoseStack pose, double now, float glow, boolean over, float lift, Camera camera) {
        float toY = LASER_TO_Y + lift;
        float wide = over ? 1.4F : 1.0F;
        float every = over ? PULSE_EVERY_OVERDRIVE : PULSE_EVERY;
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        for (int claw = 0; claw < 4; claw++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(45.0F + claw * 90.0F));
            float flicker = 0.78F + 0.14F * Mth.sin((float) (now % 31.0) / 31.0F * Mth.TWO_PI + claw * 1.6F)
                    + 0.08F * Mth.sin((float) (now * (over ? 2.3 : 1.3)) + claw * 2.9F);
            float pulse = (float) ((now + claw * every / 4.0F) % every) / every * 1.6F;
            float strength = glow * Math.min(1.0F, (over ? 0.72F : 0.55F) * flicker + (pulse < 1.0F ? 0.15F : 0.0F));
            line(out, pose, 0.0F, 1.0F, toY, 0.07F * wide, argb(strength, LASER_LIGHT), argb(strength * 0.85F, LASER_LIGHT));
            line(out, pose, 0.0F, 1.0F, toY, 0.26F * wide, argb(strength * 0.55F, LASER), argb(strength * 0.4F, LASER));
            if (pulse < 1.0F) {
                float tail = Math.max(0.0F, pulse - 0.3F);
                float head = Math.min(1.0F, pulse + 0.08F);
                line(out, pose, tail, head, toY, 0.11F * wide, argb(0.0F, LASER), argb(glow, PURE_WHITE));
                line(out, pose, tail, head, toY, 0.34F * wide, argb(0.0F, LASER), argb(0.7F * glow, LASER));
            }
            // Where it lands: brighter for a moment as a pulse arrives.
            float landed = pulse >= 1.0F ? Math.max(0.0F, 1.0F - (pulse - 1.0F) / 0.35F) : 0.0F;
            float spot = glow * Math.min(1.0F, (over ? 0.55F : 0.4F) * flicker + 0.6F * landed);
            dot(out, pose, LASER_TO_OUT + 0.12F, toY, (0.5F + 0.5F * landed) * wide, argb(spot, LASER_LIGHT), camera);
            dot(out, pose, LASER_TO_OUT + 0.12F, toY, (1.0F + 0.6F * landed) * wide, argb(spot * 0.5F, LASER), camera);
            dot(out, pose, LASER_FROM_OUT, LASER_FROM_Y, 0.42F * wide, argb(strength * 0.9F, LASER_LIGHT), camera);
            pose.popPose();
        }
        pose.popPose();
    }

    /** Two crossed strips along a laser, from {@code a} to {@code b} of its length, seen from both sides. The laser lies over +x. */
    private static void line(VertexConsumer out, PoseStack pose, float a, float b, float toY, float half, int from, int to) {
        float x0 = Mth.lerp(a, LASER_FROM_OUT, LASER_TO_OUT);
        float y0 = Mth.lerp(a, LASER_FROM_Y, toY);
        float x1 = Mth.lerp(b, LASER_FROM_OUT, LASER_TO_OUT);
        float y1 = Mth.lerp(b, LASER_FROM_Y, toY);
        float dx = LASER_TO_OUT - LASER_FROM_OUT;
        float dy = toY - LASER_FROM_Y;
        float length = Mth.sqrt(dx * dx + dy * dy);
        float acrossX = -dy / length * half;
        float acrossY = dx / length * half;
        both(out, pose, x0, y0, -half, x0, y0, half, x1, y1, half, x1, y1, -half, from, to);
        both(out, pose, x0 - acrossX, y0 - acrossY, 0.0F, x0 + acrossX, y0 + acrossY, 0.0F, x1 + acrossX, y1 + acrossY, 0.0F, x1 - acrossX, y1 - acrossY, 0.0F, from, to);
    }

    private static void both(VertexConsumer out, PoseStack pose, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
            float dx, float dy, float dz, int from, int to) {
        var at = pose.last();
        out.addVertex(at, ax, ay, az).setColor(from);
        out.addVertex(at, bx, by, bz).setColor(from);
        out.addVertex(at, cx, cy, cz).setColor(to);
        out.addVertex(at, dx, dy, dz).setColor(to);
        out.addVertex(at, dx, dy, dz).setColor(to);
        out.addVertex(at, cx, cy, cz).setColor(to);
        out.addVertex(at, bx, by, bz).setColor(from);
        out.addVertex(at, ax, ay, az).setColor(from);
    }

    /** A soft round spot turned to the player, bright in the middle and gone at its edge. */
    private static void dot(VertexConsumer out, PoseStack pose, float x, float y, float size, int color, Camera camera) {
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        // The block is turned already, so take that turn out first.
        pose.mulPose(pose.last().pose().getNormalizedRotation(new org.joml.Quaternionf()).conjugate());
        pose.mulPose(camera.rotation());
        var at = pose.last();
        int clear = color & 0xFFFFFF;
        for (int i = 0; i < 8; i += 2) {
            float a = Mth.TWO_PI * i / 8;
            float b = a + Mth.TWO_PI / 8;
            float c = b + Mth.TWO_PI / 8;
            out.addVertex(at, 0.0F, 0.0F, 0.0F).setColor(color);
            out.addVertex(at, size * Mth.cos(a), size * Mth.sin(a), 0.0F).setColor(clear);
            out.addVertex(at, size * Mth.cos(b), size * Mth.sin(b), 0.0F).setColor(clear);
            out.addVertex(at, size * Mth.cos(c), size * Mth.sin(c), 0.0F).setColor(clear);
        }
        pose.popPose();
    }

    /** A soft light round the crystal, drawn as the crystal a little larger. */
    private static void shell(PoseStack pose, MultiBufferSource buffers, float height, float size, float strength, int colour) {
        pose.pushPose();
        pose.translate(0.5F, height, 0.5F);
        pose.scale(size, 1.0F + (size - 1.0F) / 2.5F, size);
        pose.translate(-0.5F, -height, -0.5F);
        PartModels.renderGlow(pose, buffers, PartModels.CRYSTAL_GENERATOR_CRYSTAL, argb(strength, colour));
        pose.popPose();
    }

    /** The plasma: a ring with a square tube, lying flat round the crystal. A brighter wave runs along it. */
    private static void plasma(VertexConsumer out, PoseStack pose, float tube, float run, float strength) {
        var at = pose.last();
        for (int piece = 0; piece < PLASMA_PIECES; piece++) {
            float a0 = Mth.TWO_PI * piece / PLASMA_PIECES;
            float a1 = Mth.TWO_PI * (piece + 1) / PLASMA_PIECES;
            int c0 = argb(strength * (0.7F + 0.3F * Mth.sin(3.0F * a0 - run * 6.0F)), PLASMA);
            int c1 = argb(strength * (0.7F + 0.3F * Mth.sin(3.0F * a1 - run * 6.0F)), PLASMA);
            // The tube's four corners: inside, top, outside, bottom.
            for (int side = 0; side < 4; side++) {
                float r0 = PLASMA_RADIUS + (side == 0 ? -tube : side == 2 ? tube : 0.0F);
                float y0 = side == 1 ? tube : side == 3 ? -tube : 0.0F;
                int next = (side + 1) % 4;
                float r1 = PLASMA_RADIUS + (next == 0 ? -tube : next == 2 ? tube : 0.0F);
                float y1 = next == 1 ? tube : next == 3 ? -tube : 0.0F;
                out.addVertex(at, r0 * Mth.cos(a0), y0, r0 * Mth.sin(a0)).setColor(c0);
                out.addVertex(at, r1 * Mth.cos(a0), y1, r1 * Mth.sin(a0)).setColor(c0);
                out.addVertex(at, r1 * Mth.cos(a1), y1, r1 * Mth.sin(a1)).setColor(c1);
                out.addVertex(at, r0 * Mth.cos(a1), y0, r0 * Mth.sin(a1)).setColor(c1);
                out.addVertex(at, r0 * Mth.cos(a1), y0, r0 * Mth.sin(a1)).setColor(c1);
                out.addVertex(at, r1 * Mth.cos(a1), y1, r1 * Mth.sin(a1)).setColor(c1);
                out.addVertex(at, r1 * Mth.cos(a0), y1, r1 * Mth.sin(a0)).setColor(c0);
                out.addVertex(at, r0 * Mth.cos(a0), y0, r0 * Mth.sin(a0)).setColor(c0);
            }
        }
    }

    /** A soft, flat light round the plasma, clear at its inner and outer edge, seen from above and from below. */
    private static void halo(VertexConsumer out, PoseStack pose, float reach, float strength) {
        var at = pose.last();
        int full = argb(strength, HALO);
        int clear = HALO;
        for (int piece = 0; piece < PLASMA_PIECES; piece++) {
            float a0 = Mth.TWO_PI * piece / PLASMA_PIECES;
            float a1 = Mth.TWO_PI * (piece + 1) / PLASMA_PIECES;
            for (int half = 0; half < 2; half++) {
                float edge = PLASMA_RADIUS + (half == 0 ? -reach : reach);
                out.addVertex(at, PLASMA_RADIUS * Mth.cos(a0), 0.0F, PLASMA_RADIUS * Mth.sin(a0)).setColor(full);
                out.addVertex(at, edge * Mth.cos(a0), 0.0F, edge * Mth.sin(a0)).setColor(clear);
                out.addVertex(at, edge * Mth.cos(a1), 0.0F, edge * Mth.sin(a1)).setColor(clear);
                out.addVertex(at, PLASMA_RADIUS * Mth.cos(a1), 0.0F, PLASMA_RADIUS * Mth.sin(a1)).setColor(full);
                out.addVertex(at, PLASMA_RADIUS * Mth.cos(a1), 0.0F, PLASMA_RADIUS * Mth.sin(a1)).setColor(full);
                out.addVertex(at, edge * Mth.cos(a1), 0.0F, edge * Mth.sin(a1)).setColor(clear);
                out.addVertex(at, edge * Mth.cos(a0), 0.0F, edge * Mth.sin(a0)).setColor(clear);
                out.addVertex(at, PLASMA_RADIUS * Mth.cos(a0), 0.0F, PLASMA_RADIUS * Mth.sin(a0)).setColor(full);
            }
        }
    }

    /** A bar of light along +x, from near the crystal out to the plasma, as two crossed strips seen from both sides. */
    private static void bar(VertexConsumer out, PoseStack pose, float half, int colour) {
        var at = pose.last();
        float from = BAR_FROM;
        float to = BAR_TO;
        int clear = colour & 0xFFFFFF | (colour >>> 24) / 3 << 24;
        for (int turn = 0; turn < 2; turn++) {
            float dy = turn == 0 ? half : 0.0F;
            float dz = turn == 0 ? 0.0F : half;
            for (int side = 0; side < 2; side++) {
                float s = side == 0 ? 1.0F : -1.0F;
                out.addVertex(at, from, -dy * s, -dz * s).setColor(colour);
                out.addVertex(at, to, -dy * s, -dz * s).setColor(clear);
                out.addVertex(at, to, dy * s, dz * s).setColor(clear);
                out.addVertex(at, from, dy * s, dz * s).setColor(colour);
            }
        }
    }

    private static int argb(float alpha, int rgb) {
        return Math.round(255.0F * Mth.clamp(alpha, 0.0F, 1.0F)) << 24 | rgb;
    }

    /** It reaches a block above the one that holds it, and the panels of the ring a little past its sides. */
    @Override
    public AABB getRenderBoundingBox(CrystalGeneratorBlockEntity generator) {
        return new AABB(generator.getBlockPos()).expandTowards(0.0, 1.0, 0.0).inflate(0.0625, 0.0, 0.0625);
    }
}
