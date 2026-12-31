package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Draws the game's own items, blocks and block entities straight into buffers, so they can be faded, cut off, recorded or shown on a page as
 * our own drawing is. Shadows, names, fire, leashes and particles are left out: nothing we show has them.
 */
final class IntoBuffers implements SubmitNodeCollector {
    private static final Direction[] SIDES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};
    private final MultiBufferSource buffers;

    IntoBuffers(MultiBufferSource buffers) {
        this.buffers = buffers;
    }

    @Override
    public OrderedSubmitNodeCollector order(int order) {
        return this;
    }

    @Override
    public void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow, Font.DisplayMode mode, int light, int color, int background, int outline) {
        Font font = Minecraft.getInstance().font;
        if (outline == 0) {
            font.drawInBatch(text, x, y, color, shadow, pose.last().pose(), buffers, mode, background, light);
        } else {
            font.drawInBatch8xOutline(text, x, y, color, outline, pose.last().pose(), buffers, light);
        }
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, PoseStack pose, RenderType type, int light, int overlay, int tint, @Nullable TextureAtlasSprite sprite, int outline,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        VertexConsumer out = buffers.getBuffer(type);
        model.setupAnim(state);
        model.renderToBuffer(pose, sprite == null ? out : sprite.wrap(out), light, overlay, tint);
    }

    @Override
    public void submitModelPart(ModelPart part, PoseStack pose, RenderType type, int light, int overlay, @Nullable TextureAtlasSprite sprite, boolean sheeted, boolean foil, int tint,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breaking, int outline) {
        VertexConsumer out = foil ? ItemFeatureRenderer.getFoilBuffer(buffers, type, sheeted, true) : buffers.getBuffer(type);
        part.render(pose, sprite == null ? out : sprite.wrap(out), light, overlay, tint);
    }

    @Override
    public void submitBlockModel(PoseStack pose, RenderType type, List<BlockStateModelPart> parts, int[] tints, int light, int overlay, int outline) {
        VertexConsumer out = buffers.getBuffer(type);
        for (BlockStateModelPart part : parts) {
            for (Direction side : SIDES) {
                quads(pose, out, part.getQuads(side), tints, light, overlay);
            }
        }
    }

    @Override
    public void submitMultiLayerBlockModel(PoseStack pose, List<BlockStateModelPart> parts, boolean translucent, int[] tints, int light, int overlay, int outline) {
        submitBlockModel(pose, translucent ? Layers.CLEAR_PARTS : Layers.PARTS, parts, tints, light, overlay, outline);
    }

    @Override
    public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline, int[] tints, List<BakedQuad> quads, ItemStackRenderState.FoilType foil) {
        for (BakedQuad quad : quads) {
            RenderType type = quad.materialInfo().itemRenderType();
            quads(pose, foil == ItemStackRenderState.FoilType.NONE ? buffers.getBuffer(type) : ItemFeatureRenderer.getFoilBuffer(buffers, type, true, true), List.of(quad), tints, light, overlay);
        }
    }

    private static void quads(PoseStack pose, VertexConsumer out, List<BakedQuad> quads, int[] tints, int light, int overlay) {
        QuadInstance how = new QuadInstance();
        how.setLightCoords(light);
        how.setOverlayCoords(overlay);
        for (BakedQuad quad : quads) {
            int tint = quad.materialInfo().tintIndex();
            how.setColor(tint >= 0 && tint < tints.length ? tints[tint] : -1);
            out.putBakedQuad(pose.last(), quad, how);
        }
    }

    @Override
    public void submitCustomGeometry(PoseStack pose, RenderType type, CustomGeometryRenderer drawing) {
        drawing.render(pose.last(), buffers.getBuffer(type));
    }

    @Override
    public void submitShadow(PoseStack pose, float radius, List<EntityRenderState.ShadowPiece> pieces) {
    }

    @Override
    public void submitNameTag(PoseStack pose, @Nullable Vec3 at, int offset, Component name, boolean through, int light, double distance, CameraRenderState camera) {
    }

    @Override
    public void submitFlame(PoseStack pose, EntityRenderState state, Quaternionf rotation) {
    }

    @Override
    public void submitLeash(PoseStack pose, EntityRenderState.LeashState leash) {
    }

    @Override
    public void submitMovingBlock(PoseStack pose, MovingBlockRenderState state) {
    }

    @Override
    public void submitBreakingBlockModel(PoseStack pose, BlockStateModel model, long seed, int progress) {
    }

    @Override
    public void submitParticleGroup(ParticleGroupRenderer particles) {
    }
}
