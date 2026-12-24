package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import com.wrights.block.CrystalDisplay;
import com.wrights.block.CrystalGrowerBlock;
import com.wrights.block.CrystalGrowerBlockEntity;
import com.wrights.block.PortPower;
import com.wrights.block.CrystalGrowth;

/** What changes on a Crystal Grower: the crystal at its stage, a lamp for each quarter, and the lights of {@link GrowerLights}. */
public class CrystalGrowerRenderer implements BlockEntityRenderer<CrystalGrowerBlockEntity> {
    /** How bright the crystal is by itself at each stage, and how strong the glow round it is. */
    private static final int[] LIGHT = {9, 7, 8, 9, 15};
    private static final float[] GLOW = {0.30F, 0.12F, 0.14F, 0.16F, 0.36F};
    private static final float GLOW_SIZE = 1.12F;
    private static final int VIOLET = 0xC79BFF;
    /** Where the ingredients lie on the pad while some are missing. */
    private static final float[][] LOOSE = {{-1.1F, 0.5F}, {1.1F, -0.5F}};
    private static final float LOOSE_SCALE = 0.16F;
    private static final float LABEL = 1.12F;
    private static final float LABEL_SCALE = 0.009F;

    public CrystalGrowerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(CrystalGrowerBlockEntity grower, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (grower.getLevel() == null) {
            return;
        }
        double now = grower.getLevel().getGameTime() + (double) partialTick;
        CrystalDisplay shown = grower.crystal().shown();
        int stage = grower.crystal().shownStage(now);
        float within = grower.crystal().shownWithin(now);
        float work = grower.crystal().shownWork(now);
        float done = grower.crystal().shownDone(now);
        float flash = grower.crystal().shownFlash(now);
        pose.pushPose();
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-grower.getBlockState().getValue(CrystalGrowerBlock.FACING).toYRot()));
        pose.translate(-0.5F, 0.0F, -0.5F);
        if (stage < 0) {
            loose(grower, shown, pose, buffers, light);
        } else {
            for (int lamp = 0; lamp < stage; lamp++) {
                PartModels.render(pose, buffers, PartModels.GROWER_LAMPS.get(lamp), PartModels.FULL_BRIGHT, 0xFFFFFFFF);
            }
            crystal(stage, within, now, Math.max(work, done), flash, pose, buffers, light);
        }
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        boolean near = camera.getPosition().closerThan(grower.getBlockPos().getCenter(), GrowerLights.FINE);
        GrowerMotes.Body body = GrowerLights.body(Math.max(0, stage), within);
        GrowerLights.machine(now, Math.max(0, stage), body, work, done, flash, near ? motes(Minecraft.getInstance().options.particles().get()) : 0, camera, pose, buffers);
        if (stage >= 0 && (work > 0.0F || shown.finished()) && near) {
            GrowerLights.crystal(now, stage, body, grower.getBlockPos().hashCode(), camera, pose, buffers);
        }
        pose.popPose();
        if (WorldLabel.lookedAt(grower.getBlockPos(), partialTick)) {
            WorldLabel.draw(label(shown, grower.crystal().shownSeconds(now), grower.ports()), shown.finished() || shown.growing() ? HoloStyle.LIGHT_CYAN : WorldLabel.WAITS,
                    LABEL, LABEL_SCALE, pose, buffers);
        }
    }

    /** The motes are drawn as light, but follow the player's setting for particles: show all, every third or none. */
    static int motes(ParticleStatus setting) {
        return switch (setting) {
            case ALL -> 1;
            case DECREASED -> 3;
            case MINIMAL -> 0;
        };
    }

    /** What to say over it. */
    static Component label(CrystalDisplay crystal, int seconds, PortPower.Ports ports) {
        if (crystal.finished()) {
            return Component.translatable("screen.wrights.lab_crystal_take");
        }
        if (crystal.growing()) {
            Component left = Component.translatable("screen.wrights.lab_crystal_left", WrightsHud.clock(seconds));
            return ports == PortPower.Ports.POWERING ? Component.empty().append(left).append("\n").append(Component.translatable("screen.wrights.lab_crystal_port")) : left;
        }
        return CrystalGrowerScreen.says(crystal.state(), ports, crystal::missing);
    }

    /** @param alive how strong its lights are: without power it stands still */
    private static void crystal(int stage, float within, double now, float alive, float flash, PoseStack pose, MultiBufferSource buffers, int light) {
        float foot = CrystalGrowerBlockEntity.PAD / 16.0F;
        float wide = GrowerLights.wider(stage, within);
        pose.pushPose();
        pose.translate(0.5F, foot, 0.5F);
        pose.scale(wide, GrowerLights.taller(stage, within), wide);
        pose.translate(-0.5F, -foot, -0.5F);
        PartModels.render(pose, buffers, PartModels.GROWER_CRYSTAL.get(stage),
                LightTexture.pack(Math.max(LightTexture.block(light), LIGHT[stage]), LightTexture.sky(light)), 0xFFFFFFFF);
        if (buffers instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(Sheets.cutoutBlockSheet());
        }
        pose.translate(0.5F, foot, 0.5F);
        pose.scale(GLOW_SIZE, 1.0F + (GLOW_SIZE - 1.0F) / 3.0F, GLOW_SIZE);
        pose.translate(-0.5F, -foot, -0.5F);
        int alpha = Math.min(255, Math.round(255.0F * (GLOW[stage] * (1.0F + alive * (0.6F * GrowerTiming.breath(now, 70.0F) - 0.3F)) + 0.35F * flash)));
        PartModels.renderGlow(pose, buffers, PartModels.GROWER_CRYSTAL.get(stage), alpha << 24 | VIOLET);
        pose.popPose();
    }

    /** What has been put in so far, small on the pad. */
    private static void loose(CrystalGrowerBlockEntity grower, CrystalDisplay shown, PoseStack pose, MultiBufferSource buffers, int light) {
        if (shown == CrystalDisplay.NONE) {
            return;
        }
        for (int slot = 0; slot < CrystalGrowth.INGREDIENTS.size(); slot++) {
            CrystalGrowth.Ingredient part = CrystalGrowth.INGREDIENTS.get(slot);
            if (shown.missing(slot) >= part.count()) {
                continue;
            }
            pose.pushPose();
            pose.translate(0.5F + LOOSE[slot][0] / 16.0F, (CrystalGrowerBlockEntity.PAD + 0.15F) / 16.0F, 0.5F + LOOSE[slot][1] / 16.0F);
            pose.mulPose(Axis.YP.rotationDegrees(slot * 70.0F));
            pose.mulPose(Axis.XP.rotationDegrees(90.0F));
            pose.scale(LOOSE_SCALE, LOOSE_SCALE, LOOSE_SCALE);
            Minecraft.getInstance().getItemRenderer().renderStatic(new ItemStack(part.item().get()), ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                    pose, buffers, grower.getLevel(), slot);
            pose.popPose();
        }
    }

    /** The words over it reach above the block. */
    @Override
    public AABB getRenderBoundingBox(CrystalGrowerBlockEntity grower) {
        return new AABB(grower.getBlockPos()).expandTowards(0.0, 0.5, 0.0);
    }
}
