package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
//? if >=26.1 {
/*import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.ArrayList;
import java.util.List;
*///?} else {
import net.minecraft.util.FastColor;
import net.minecraft.world.level.block.RenderShape;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;
//?}

import org.jetbrains.annotations.Nullable;

/** Draws the game's own things in the world: items, blocks and what block entities add to them. */
public final class Paint {
    private Paint() {}

    /** The picture of a fluid, and what colour it is given. */
    public record Fluid(TextureAtlasSprite picture, int tint) {}

    //? if >=26.1 {
    /*public static float partialTick() { return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false); }

    private static final BlockDisplayContext SHOWN = BlockDisplayContext.create();

    public static void item(ItemStack stack, ItemDisplayContext how, int light, PoseStack pose, MultiBufferSource buffers, @Nullable Level level, int seed) {
        ItemStackRenderState item = new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForTopItem(item, stack, how, level, null, seed);
        item.submit(pose, new IntoBuffers(buffers), light, OverlayTexture.NO_OVERLAY, 0);
    }

    public static boolean solid(ItemStack stack, @Nullable Level level) {
        ItemStackRenderState item = new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForTopItem(item, stack, ItemDisplayContext.FIXED, level, null, 0);
        return item.usesBlockLight();
    }

    public static boolean onlyDrawn(BlockState state) {
        for (BlockStateModelPart part : parts(state)) {
            if (!part.getQuads(null).isEmpty()) {
                return false;
            }
            for (Direction side : Direction.values()) {
                if (!part.getQuads(side).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static List<BlockStateModelPart> parts(BlockState state) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(42L), parts);
        return parts;
    }

    public static void edges(PoseStack pose, VertexConsumer lines, AABB box, float red, float green, float blue, float alpha) {
        ShapeRenderer.renderShape(pose, lines, Shapes.create(box.move(-box.minX, -box.minY, -box.minZ)), box.minX, box.minY, box.minZ, ARGB.colorFromFloat(alpha, red, green, blue), 2F);
    }

    public static void block(BlockState state, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockModelRenderState block = new BlockModelRenderState();
        Minecraft.getInstance().getBlockModelResolver().update(block, state, SHOWN);
        block.submit(pose, new IntoBuffers(buffers), light, OverlayTexture.NO_OVERLAY, 0);
    }

    public static boolean hasRenderer(BlockEntity entity) { return Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity) != null; }

    public static <T extends BlockEntity> void entity(T entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockEntityRenderer<T, BlockEntityRenderState> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity);
        BlockEntityRenderState state = renderer.createRenderState();
        renderer.extractRenderState(entity, state, partialTick, Eyes.at(), null);
        state.lightCoords = light;
        CameraRenderState camera = new CameraRenderState();
        Minecraft.getInstance().gameRenderer.getMainCamera().extractRenderState(camera, partialTick);
        renderer.submit(state, pose, new IntoBuffers(buffers), camera);
    }

    public static int light(Level level, BlockPos pos) { return LevelRenderer.getLightCoords(level, pos); }

    public static void box(PoseStack pose, VertexConsumer out, double x0, double y0, double z0, double x1, double y1, double z1, float red, float green, float blue, float alpha) {
        face(pose, out, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, red, green, blue, alpha);
        face(pose, out, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, red, green, blue, alpha);
        face(pose, out, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, red, green, blue, alpha);
        face(pose, out, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, red, green, blue, alpha);
        face(pose, out, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, red, green, blue, alpha);
        face(pose, out, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, red, green, blue, alpha);
    }

    private static void face(PoseStack pose, VertexConsumer out, double xa, double ya, double za, double xb, double yb, double zb, double xc, double yc, double zc, double xd, double yd, double zd,
            float red, float green, float blue, float alpha) {
        PoseStack.Pose at = pose.last();
        out.addVertex(at, (float) xa, (float) ya, (float) za).setColor(red, green, blue, alpha);
        out.addVertex(at, (float) xb, (float) yb, (float) zb).setColor(red, green, blue, alpha);
        out.addVertex(at, (float) xc, (float) yc, (float) zc).setColor(red, green, blue, alpha);
        out.addVertex(at, (float) xd, (float) yd, (float) zd).setColor(red, green, blue, alpha);
    }

    @Nullable
    public static Fluid fluid(FluidState fluid) {
        FluidModel model = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluid);
        // Water has the colour of the place it is in. This is what it has where there is no place.
        int tint = fluid.is(FluidTags.WATER) ? 0xFF3F76E4 : model.fluidTintSource() == null ? -1 : model.fluidTintSource().color(fluid);
        return new Fluid((fluid.isSource() ? model.stillMaterial() : model.flowingMaterial()).sprite(), tint);
    }

    public static TextureAtlasSprite side(BlockState state, Direction side) {
        var model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
        for (BlockStateModelPart part : parts(state)) {
            for (BakedQuad quad : part.getQuads(side)) {
                return quad.materialInfo().sprite();
            }
        }
        return model.particleMaterial().sprite();
    }

    public static int times(int color, int other) { return ARGB.multiply(color, other); }
    public static int between(float part, int from, int to) { return ARGB.srgbLerp(part, from, to); }
    *///?} else {
    /** How far the game is from its last tick to its next, for what moves in the world. */
    public static float partialTick() { return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false); }

    public static void item(ItemStack stack, ItemDisplayContext how, int light, PoseStack pose, MultiBufferSource buffers, @Nullable Level level, int seed) {
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, how, light, OverlayTexture.NO_OVERLAY, pose, buffers, level, seed);
    }

    /** Whether an item has a body, as a block has, and is not a flat picture. */
    public static boolean solid(ItemStack stack, @Nullable Level level) { return Minecraft.getInstance().getItemRenderer().getModel(stack, level, null, 0).isGui3d(); }

    /** Whether a block has no model, only what its block entity draws, as a chest. */
    public static boolean onlyDrawn(BlockState state) { return state.getRenderShape() == RenderShape.ENTITYBLOCK_ANIMATED; }

    /** The edges of a box, for {@link Layers#lines} and {@link Layers#through}. */
    public static void edges(PoseStack pose, VertexConsumer lines, AABB box, float red, float green, float blue, float alpha) {
        LevelRenderer.renderLineBox(pose, lines, box, red, green, blue, alpha);
    }

    /** A block as it is in the hand, one unit wide from the pose's corner. */
    public static void block(BlockState state, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
    }

    /** Whether the game draws more of that block than its model. */
    public static boolean hasRenderer(BlockEntity entity) { return Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity) != null; }

    /** What a block entity adds to its block. Only for one that {@link #hasRenderer}. */
    public static <T extends BlockEntity> void entity(T entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockEntityRenderer<T> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity);
        renderer.render(entity, partialTick, pose, buffers, light, OverlayTexture.NO_OVERLAY);
    }

    /** How light it is there, as what is drawn wants it. */
    public static int light(Level level, BlockPos pos) { return LevelRenderer.getLightColor(level, pos); }

    /** A box in one plain colour, for {@link Layers#BOXES}. */
    public static void box(PoseStack pose, VertexConsumer out, double x0, double y0, double z0, double x1, double y1, double z1, float red, float green, float blue, float alpha) {
        LevelRenderer.addChainedFilledBoxVertices(pose, out, x0, y0, z0, x1, y1, z1, red, green, blue, alpha);
    }

    /** Null when it has no picture. */
    @Nullable
    public static Fluid fluid(FluidState fluid) {
        IClientFluidTypeExtensions look = IClientFluidTypeExtensions.of(fluid.getType());
        var picture = fluid.isSource() ? look.getStillTexture() : look.getFlowingTexture();
        return picture == null ? null : new Fluid(Minecraft.getInstance().getModelManager().getAtlas(Layers.BLOCKS).getSprite(picture), look.getTintColor());
    }

    /** The picture on that side of a block. */
    public static TextureAtlasSprite side(BlockState state, Direction side) {
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var quads = model.getQuads(state, side, RandomSource.create(42L));
        return quads.isEmpty() ? model.getParticleIcon(ModelData.EMPTY) : quads.getFirst().getSprite();
    }

    /** A colour made darker by another. */
    public static int times(int color, int other) { return FastColor.ARGB32.multiply(color, other); }
    /** A colour that part of the way from one to the other. */
    public static int between(float part, int from, int to) { return FastColor.ARGB32.lerp(part, from, to); }
    //?}
}
