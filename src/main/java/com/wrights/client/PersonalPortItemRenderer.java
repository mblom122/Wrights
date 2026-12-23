package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Draws the personal wrightport item as the worn pack, without the harness and sleeves, centred in the item's box. */
public final class PersonalPortItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static final String[] WORN_ONLY = {"Harness", "Sleeve_L", "Sleeve_R"};
    /** Middle of the housing in the mesh's pixels. */
    private static final float X = 8.0F;
    private static final float Y = 17.35F;
    private static final float Z = 13.8F;

    public PersonalPortItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        DroneMesh mesh = DroneMeshes.personalPort();
        if (mesh == null) {
            return;
        }
        DroneMesh.Pose p = mesh.pose();
        rest(mesh, p);
        PersonalWrightportRenderer.gauge(mesh, p, stack);
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        pose.translate(8.0F - X, 8.0F - Y, 8.0F - Z);
        DroneDraw draw = new DroneDraw(Util.getMillis() / 1000.0);
        mesh.draw(draw, pose, p, light);
        pose.popPose();
        draw.flush(buffers);
    }

    /** Without what is only there on a player's back. */
    static void rest(DroneMesh mesh, DroneMesh.Pose p) {
        for (String bone : WORN_ONLY) {
            p.hide(mesh.bone(bone));
        }
    }
}
