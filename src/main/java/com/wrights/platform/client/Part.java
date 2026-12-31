package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ModelEvent;
//? if >=26.1 {
/*import com.mojang.blaze3d.vertex.QuadInstance;

import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.util.ARGB;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
*///?} else {
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.data.ModelData;
//?}

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** A model of ours that is not a block's or an item's: something that is drawn on a block and moves. */
public final class Part {
    private static final int FULL_BRIGHT = 0xF000F0;

    /** One face of it. */
    public record Face(BakedQuad quad) {
        //? if >=26.1 {
        /*public Vector3f corner(int which, Vector3f into) { return into.set(quad.position(which)); }
        public boolean tinted() { return quad.materialInfo().isTinted(); }

        public void draw(VertexConsumer out, PoseStack.Pose pose, float red, float green, float blue, float alpha, int light) {
            QuadInstance how = new QuadInstance();
            how.setColor(ARGB.colorFromFloat(alpha, red, green, blue));
            how.setLightCoords(light);
            out.putBakedQuad(pose, quad, how);
        }
        *///?} else {
        /** Where one of its four corners is, in blocks. */
        public Vector3f corner(int which, Vector3f into) {
            int[] all = quad.getVertices();
            int at = which * (all.length / 4);
            return into.set(Float.intBitsToFloat(all[at]), Float.intBitsToFloat(all[at + 1]), Float.intBitsToFloat(all[at + 2]));
        }

        /** Whether its colour is up to who draws it. */
        public boolean tinted() { return quad.isTinted(); }

        public void draw(VertexConsumer out, PoseStack.Pose pose, float red, float green, float blue, float alpha, int light) {
            out.putBulkData(pose, quad, red, green, blue, alpha, light, OverlayTexture.NO_OVERLAY);
        }
        //?}
    }

    private final ResourceLocation id;
    private Object source;
    private List<Face> faces = List.of();

    public Part(ResourceLocation id) {
        this.id = id;
        //? if >=26.1 {
        /*this.key = new StandaloneModelKey<>(id::toString);
        *///?} else {
        this.key = ModelResourceLocation.standalone(id);
        //?}
    }

    //? if >=26.1 {
    /*private final StandaloneModelKey<QuadCollection> key;

    public static void register(ModelEvent.RegisterStandalone event, List<Part> parts) { parts.forEach(part -> event.register(part.key, SimpleUnbakedStandaloneModel.quadCollection(part.id))); }

    public List<Face> faces() {
        QuadCollection model = Minecraft.getInstance().getModelManager().getStandaloneModel(key);
        if (model != source) {
            source = model;
            faces = model == null ? List.of() : model.getAll().stream().map(Face::new).toList();
        }
        return faces;
    }

    public void draw(PoseStack pose, MultiBufferSource buffers, int light, int color) { all(pose, buffers.getBuffer(Layers.PARTS), light, color); }
    public void drawAsBlock(PoseStack pose, MultiBufferSource buffers, int light) { all(pose, buffers.getBuffer(Layers.BLOCK_PARTS), light, -1); }

    private void all(PoseStack pose, VertexConsumer out, int light, int color) {
        for (Face face : faces()) {
            int tint = face.tinted() ? color : -1;
            face.draw(out, pose.last(), (tint >> 16 & 255) / 255F, (tint >> 8 & 255) / 255F, (tint & 255) / 255F, 1F, light);
        }
    }
    *///?} else {
    private static final Direction[] SIDES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};
    private final ModelResourceLocation key;

    public static void register(ModelEvent.RegisterAdditional event, List<Part> parts) { parts.forEach(part -> event.register(part.key)); }

    /** All its faces. They are other ones after the game has loaded its models again. */
    public List<Face> faces() {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(key);
        if (model != source) {
            List<Face> found = new ArrayList<>();
            RandomSource random = RandomSource.create(42L);
            for (Direction side : SIDES) {
                random.setSeed(42L);
                for (BakedQuad quad : model.getQuads(null, side, random, ModelData.EMPTY, null)) {
                    found.add(new Face(quad));
                }
            }
            source = model;
            faces = List.copyOf(found);
        }
        return faces;
    }

    /** Draws it in block units with its own 0..16 model space at the pose origin. Tinted faces take {@code color}. */
    public void draw(PoseStack pose, MultiBufferSource buffers, int light, int color) {
        draw(pose, buffers, Layers.PARTS, light, ((color >> 16) & 0xFF) / 255.0F, ((color >> 8) & 0xFF) / 255.0F, (color & 0xFF) / 255.0F);
    }

    /** As {@link #draw}, but lit as the blocks round it are: for a part that must look the same as the still model it sits on. */
    public void drawAsBlock(PoseStack pose, MultiBufferSource buffers, int light) { draw(pose, buffers, Layers.BLOCK_PARTS, light, 1F, 1F, 1F); }

    private void draw(PoseStack pose, MultiBufferSource buffers, RenderType type, int light, float red, float green, float blue) {
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(type), null, Minecraft.getInstance().getModelManager().getModel(key), red, green, blue, light,
                OverlayTexture.NO_OVERLAY, ModelData.EMPTY, type);
    }
    //?}

    /**
     * Draws a see-through part that gives its own light, such as a light cone: the texture's alpha is how strong
     * it shines, {@code argb} tints it and its alpha fades the whole part. It does not hide what is behind it.
     */
    public void drawGlow(PoseStack pose, MultiBufferSource buffers, int argb) {
        VertexConsumer out = buffers.getBuffer(Layers.shining(Layers.BLOCKS));
        for (Face face : faces()) {
            face.draw(out, pose.last(), ((argb >> 16) & 0xFF) / 255.0F, ((argb >> 8) & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, ((argb >>> 24) & 0xFF) / 255.0F, FULL_BRIGHT);
        }
    }
}
