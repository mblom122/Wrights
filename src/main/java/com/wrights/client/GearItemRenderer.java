package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.item.BlueprintFolderItem;
import com.wrights.item.BlueprintItem;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Draws the modules, the port upgrades, the blueprint and the blueprint folder from their Blockbench meshes, named by item id. */
public final class GearItemRenderer extends BlockEntityWithoutLevelRenderer {
    /** Bone that turns: the kinetic module's flywheel and the scanning module's sensor arm. */
    private static final String SPIN = "Spin";
    /** What the Fusion Core plays, as the Apex Power Core does. The other meshes have no animation by that name. */
    private static final String PULSE = "pulse";
    private static final float SPIN_DEGREES_PER_SECOND = 60.0F;
    /** Bones of the blueprint and the folder: their plans with and without anything stored. */
    private static final String EMPTY = "Empty";
    private static final String FILLED = "Filled";

    public GearItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        DroneMesh mesh = DroneMeshes.gear(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
        if (mesh == null) {
            return;
        }
        double seconds = Util.getMillis() / 1000.0;
        DroneMesh.Pose p = mesh.pose();
        rest(mesh, p, BlueprintItem.hasData(stack) || BlueprintFolderItem.hasData(stack), seconds);
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        DroneDraw draw = new DroneDraw(seconds);
        mesh.draw(draw, pose, p, light);
        pose.popPose();
        draw.flush(buffers);
    }

    /** Its turning part and its pulse where the clock says, and only the plans and lamps that belong to its state. */
    static void rest(DroneMesh mesh, DroneMesh.Pose p, boolean filled, double seconds) {
        p.rotate(mesh.bone(SPIN), 0.0F, (float) (seconds * SPIN_DEGREES_PER_SECOND % 360.0), 0.0F);
        mesh.animate(p, PULSE, seconds, 1.0F);
        p.hide(mesh.bone(filled ? EMPTY : FILLED));
        p.hide(mesh.bone(BasicAssemblerRenderer.BONE + "lamp_lit"));
        BasicLabRenderer.lamp(mesh, p, false);
    }
}
