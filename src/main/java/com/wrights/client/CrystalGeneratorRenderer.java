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
 * What moves on a Crystal Generator: the crystal in the middle of its ring. Still and dim while nothing burns; turning, glowing
 * and joined to the ring's four prongs by thin beams while it does, and stronger with a second colour under Resonance Overdrive.
 */
public class CrystalGeneratorRenderer implements BlockEntityRenderer<CrystalGeneratorBlockEntity> {
    private static final int VIOLET = 0xC79BFF;
    private static final int CYAN = 0x6FE6FF;
    private static final int WHITE = 0xF4ECFF;
    /** From the middle of the ring to the tip of a prong, and to the face of the crystal, in blocks. */
    private static final float PRONG = 3.2F / 16.0F;
    private static final float CRYSTAL = 1.1F / 16.0F;
    private static final float BEAM = 0.022F;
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
                shell(pose, buffers, height, 1.5F, glow * (0.16F + 0.16F * (1.0F - breath)), CYAN);
            }
        }
        pose.popPose();

        if (glow > 0.01F) {
            VertexConsumer out = buffers.getBuffer(RenderType.lightning());
            pose.translate(0.0F, height, 0.0F);
            for (int prong = 0; prong < 4; prong++) {
                pose.pushPose();
                pose.mulPose(Axis.ZP.rotationDegrees(prong * 90.0F));
                // Each beam flickers by itself.
                float flicker = 0.65F + 0.35F * Mth.sin((float) (now * (over ? 0.9 : 0.45) + prong * 1.7));
                float strength = glow * flicker;
                beam(out, pose, bob, over ? BEAM * 1.6F : BEAM, argb(0.55F * strength, over && prong % 2 == 1 ? VIOLET : CYAN));
                beam(out, pose, bob, (over ? BEAM * 1.6F : BEAM) * 0.4F, argb(0.8F * strength, WHITE));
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

    /** A beam from the prong on the +x side to the crystal, as two crossed strips seen from both sides. */
    private static void beam(VertexConsumer out, PoseStack pose, float bob, float half, int colour) {
        var at = pose.last();
        float from = CRYSTAL;
        float to = PRONG;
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
