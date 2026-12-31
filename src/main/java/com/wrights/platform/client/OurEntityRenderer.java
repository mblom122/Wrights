package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Entity;
//? if >=26.1 {
/*import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
*///?} else {
import net.minecraft.resources.ResourceLocation;
//?}

/** Draws a kind of entity. */
//? if >=26.1 {
/*public abstract class OurEntityRenderer<T extends Entity> extends EntityRenderer<T, OurEntityRenderer.Drawn> {
    // The game asks what an entity looks like first, and draws it later without the entity.
    public static final class Drawn extends EntityRenderState {
        private final Recording drawing = new Recording();
        private boolean shadow = true;
    }

    protected OurEntityRenderer(EntityRendererProvider.Context context, float shadow) {
        super(context);
        this.shadowRadius = shadow;
    }

    @Override
    public Drawn createRenderState() { return new Drawn(); }

    @Override
    public void extractRenderState(T entity, Drawn state, float partialTick) {
        state.shadow = hasShadow(entity);
        super.extractRenderState(entity, state, partialTick);
        state.drawing.clear();
        draw(entity, Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot()), partialTick, new PoseStack(), state.drawing, getPackedLightCoords(entity, partialTick));
    }

    @Override
    public void submit(Drawn state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        state.drawing.submit(pose, out);
        super.submit(state, pose, out, camera);
    }

    @Override
    protected float getShadowRadius(Drawn state) { return state.shadow ? super.getShadowRadius(state) : 0F; }
*///?} else {
public abstract class OurEntityRenderer<T extends Entity> extends EntityRenderer<T> {
    protected OurEntityRenderer(EntityRendererProvider.Context context, float shadow) {
        super(context);
        this.shadowRadius = shadow;
    }

    @Override
    public void render(T entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (draw(entity, yaw, partialTick, pose, buffers, light)) {
            super.render(entity, yaw, partialTick, pose, buffers, light);
        }
    }

    @Override
    protected float getShadowRadius(T entity) { return hasShadow(entity) ? super.getShadowRadius(entity) : 0F; }

    /** Not asked for: what is drawn says by itself which pictures it has. */
    @Override
    public ResourceLocation getTextureLocation(T entity) { return Layers.BLOCKS; }
//?}

    /** {@code pose} is at its feet. False when nothing of it is seen, also not its name. */
    protected abstract boolean draw(T entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light);

    protected boolean hasShadow(T entity) { return true; }
}
