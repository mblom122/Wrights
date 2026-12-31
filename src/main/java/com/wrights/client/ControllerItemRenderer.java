package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.item.ModItems;

import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.wrights.platform.client.DrawnItem;

/** Draws the controller items from the Blockbench mesh, lying flat with its antennas north, centred in the item's box. */
public final class ControllerItemRenderer extends DrawnItem {
    /** Middle of the controller, antennas included, in the mesh's pixels. */
    private static final float X = 8.0F;
    private static final float Y = 1.5F;
    private static final float Z = 5.5F;

    @Override
    public void draw(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        DroneMesh mesh = DroneMeshes.controller(stack.is(ModItems.CREATIVE_CONTROLLER.get()));
        if (mesh == null) {
            return;
        }
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        pose.translate(8.0F - X, 8.0F - Y, 8.0F - Z);
        DroneDraw draw = new DroneDraw(Util.getMillis() / 1000.0);
        mesh.draw(draw, pose, mesh.pose(), light);
        pose.popPose();
        draw.flush(buffers);
    }
}
