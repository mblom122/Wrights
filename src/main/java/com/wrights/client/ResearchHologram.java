package com.wrights.client;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.drone.PartSlot;
import com.wrights.research.ResearchNode;

/** A research project as a hologram in the world: the thing it unlocks, see-through and made to fill the same space as any other. */
final class ResearchHologram {
    /** The space it fills, in model pixels: how far it reaches across at any angle while it turns, and its height. */
    static final float WIDTH = 13.5F;
    static final float HEIGHT = 7.6F;
    /** A tool's picture, 112 x 92. */
    private static final float PICTURE_WIDTH = HEIGHT * 112.0F / 92.0F;
    private static final float ROTOR_SPIN = 400.0F;

    private static final Map<DroneMesh, float[]> BOUNDS = new WeakHashMap<>();

    private ResearchHologram() {
    }

    /** How much bigger or smaller a model with these bounds has to be drawn. */
    static float fit(float[] box) {
        float across = Math.max(1.0E-3F, (float) Math.hypot(box[3] - box[0], box[5] - box[2]));
        return Math.min(WIDTH / across, HEIGHT / Math.max(1.0E-3F, box[4] - box[1]));
    }

    /**
     * Draws it with its middle at the pose's origin, in model pixels.
     *
     * @param turn   degrees it has turned
     * @param toEyes degrees that turn it to face the player, for a flat picture
     */
    static void draw(ResearchNode node, PoseStack pose, MultiBufferSource buffers, double seconds, float turn, float toEyes, int argb) {
        ResearchPicture picture = ResearchPicture.of(node);
        if (picture.tool() != null) {
            picture(picture.tool(), pose, buffers, toEyes, argb | 0xFFFFFF);
            return;
        }
        DroneMesh mesh = DroneMeshes.named(picture.mesh());
        if (mesh == null) {
            return;
        }
        DroneMesh.Pose p = mesh.pose();
        switch (node.group()) {
            case FABRICATOR -> PartItemRenderer.rest(mesh, p, PartSlot.FABRICATOR);
            case CORE -> mesh.animate(p, "pulse", seconds, 1.0F);
            default -> {
                GearItemRenderer.rest(mesh, p, false, seconds);
                PersonalPortItemRenderer.rest(mesh, p);
            }
        }
        float[] box = BOUNDS.computeIfAbsent(mesh, m -> m.bounds(p));
        if (box == null) {
            return;
        }
        if (node.group() == ResearchNode.Group.ROTOR) {
            p.rotate(mesh.bone("blades"), 0.0F, (float) (seconds * ROTOR_SPIN % 360.0), 0.0F);
        }
        float scale = fit(box);
        pose.pushPose();
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(turn));
        pose.scale(scale, scale, scale);
        pose.translate(-(box[0] + box[3]) * 0.5F, -(box[1] + box[4]) * 0.5F, -(box[2] + box[5]) * 0.5F);
        DroneDraw draw = DroneDraw.hologram(seconds, argb);
        mesh.draw(draw, pose, p, PartModels.FULL_BRIGHT);
        pose.popPose();
        draw.flush(buffers);
    }

    private static void picture(String name, PoseStack pose, MultiBufferSource buffers, float toEyes, int argb) {
        pose.pushPose();
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(toEyes));
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(
                ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "textures/gui/holdmenu/" + name + "_c.png")));
        float w = PICTURE_WIDTH / 2.0F;
        float h = HEIGHT / 2.0F;
        corner(out, pose, -w, -h, 0.0F, 1.0F, argb);
        corner(out, pose, w, -h, 1.0F, 1.0F, argb);
        corner(out, pose, w, h, 1.0F, 0.0F, argb);
        corner(out, pose, -w, h, 0.0F, 0.0F, argb);
        pose.popPose();
    }

    private static void corner(VertexConsumer out, PoseStack pose, float x, float y, float u, float v, int argb) {
        out.addVertex(pose.last(), x, y, 0.0F).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(PartModels.FULL_BRIGHT).setNormal(pose.last(), 0.0F, 1.0F, 0.0F);
    }
}
