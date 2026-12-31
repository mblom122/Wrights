package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
//? if >=26.1 {
/*import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
*///?}

/** Draws what a block has besides its model. */
//? if >=26.1 {
/*public abstract class OurBlockRenderer<T extends BlockEntity> implements BlockEntityRenderer<T, OurBlockRenderer.Drawn> {
    // The game asks what a block looks like first, and draws it later without the block.
    public static final class Drawn extends BlockEntityRenderState {
        private final Recording drawing = new Recording();
    }

    @Override
    public Drawn createRenderState() { return new Drawn(); }

    @Override
    public void extractRenderState(T entity, Drawn state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, camera, breaking);
        state.drawing.clear();
        render(entity, partialTick, new PoseStack(), state.drawing, state.lightCoords, OverlayTexture.NO_OVERLAY);
    }

    @Override
    public void submit(Drawn state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) { state.drawing.submit(pose, out); }

    @Override
    public boolean shouldRenderOffScreen() { return offScreen(); }
*///?} else {
public abstract class OurBlockRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    @Override
    public boolean shouldRenderOffScreen(T entity) { return offScreen(); }
//?}

    public abstract void render(T entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay);

    /** Whether it is drawn also when the block itself cannot be seen. */
    protected boolean offScreen() { return false; }
}
