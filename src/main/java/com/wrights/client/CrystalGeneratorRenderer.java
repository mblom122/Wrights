package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import com.wrights.power.CrystalGeneratorBlock;
import com.wrights.power.CrystalGeneratorBlockEntity;

/**
 * What moves on a Crystal Generator: the crystal in the middle of its flat ring, and the plasma round it. Still and dim while
 * nothing burns. While it does the crystal turns and glows, a ring of violet plasma runs round it inside the ring, and four thin
 * bars of light reach in to the crystal. Stronger and faster under Resonance Overdrive.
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

        // The crystal: lit by the world while it is still, by itself while it burns.
        int around = LevelRenderer.getLightColor(generator.getLevel(), generator.getBlockPos().above());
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

    /** It reaches a block above the one that holds it. */
    @Override
    public AABB getRenderBoundingBox(CrystalGeneratorBlockEntity generator) {
        return new AABB(generator.getBlockPos()).expandTowards(0.0, 1.0, 0.0);
    }
}
