package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import com.wrights.energy.EnergyBars;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
//? if >=26.1 {
/*import com.wrights.platform.client.Paint;
import com.wrights.platform.client.Recording;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
*///?}

import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.ICurioRenderer;

/**
 * The worn personal wrightport: the Blockbench mesh on the wearer's back, its sleeves on their arms, and the
 * effects of wrights passing the force field in its ring. The strips on its sides show the stored energy.
 */
public class PersonalWrightportRenderer implements ICurioRenderer {
    private static final String SLEEVE_LEFT = "Sleeve_L";
    private static final String SLEEVE_RIGHT = "Sleeve_R";
    /** Where the arms hang on the body, in pixels from the neck. */
    private static final float ARM_X = 5.0F;
    private static final float ARM_Y = 2.0F;
    /** A slim skin's arms are three pixels wide instead of four; the sleeves narrow from the inner edge. */
    private static final float SLIM = 0.78F;
    /** Same as ENERGY in tools/gen_wright_models.py. */
    private static final int ENERGY_RED = 0xFFE23428;
    private static final int ENERGY_YELLOW = 0xFFF6C42C;
    private static final int ENERGY_GREEN = 0xFF3CDC5C;
    private static final int ENERGY_FUSION = 0xFFFFFFFF;

    //? if >=26.1 {
    /*@Override
    public <S extends LivingEntityRenderState, M extends EntityModel<? super S>> void render(ItemStack stack, SlotContext slotContext, PoseStack poseStack, SubmitNodeCollector out, int light, S state,
            RenderLayerParent<S, M> renderLayerParent, EntityRendererProvider.Context context, float yaw, float pitch) {
        // The places of its parts are counted from the eyes here, so what comes out of it is not moved again.
        Recording drawing = new Recording();
        draw(stack, slotContext.entity(), renderLayerParent.getModel(), poseStack, drawing, light, Paint.partialTick());
        drawing.submit(new PoseStack(), out);
    }

    private static boolean slim(AbstractClientPlayer player) { return player.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM; }
    *///?} else {
    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(ItemStack stack, SlotContext slotContext, PoseStack poseStack, RenderLayerParent<T, M> renderLayerParent, MultiBufferSource buffer,
            int light, float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
        draw(stack, slotContext.entity(), renderLayerParent.getModel(), poseStack, buffer, light, partialTicks);
    }

    private static boolean slim(AbstractClientPlayer player) { return player.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM; }
    //?}

    private static void draw(ItemStack stack, LivingEntity entity, EntityModel<?> worn, PoseStack poseStack, MultiBufferSource buffer, int light, float partialTicks) {
        DroneMesh mesh = DroneMeshes.personalPort();
        if (entity == null || mesh == null) {
            return;
        }
        HumanoidModel<?> humanoid = worn instanceof HumanoidModel<?> model ? model : null;
        DroneDraw draw = new DroneDraw(PackPortal.seconds(entity, partialTicks));
        DroneMesh.Pose pose = mesh.pose();

        if (humanoid != null) {
            boolean slim = entity instanceof AbstractClientPlayer player && slim(player);
            sleeve(draw, poseStack, mesh, pose, humanoid.leftArm, SLEEVE_LEFT, 1.0F, slim, light);
            sleeve(draw, poseStack, mesh, pose, humanoid.rightArm, SLEEVE_RIGHT, -1.0F, slim, light);
        }

        poseStack.pushPose();
        if (humanoid != null) {
            // The body part already carries the sneaking lean.
            humanoid.body.translateAndRotate(poseStack);
        }
        toModel(poseStack);
        PackPortal.drawn(entity, poseStack, partialTicks);
        poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        pose.hide(mesh.bone(SLEEVE_LEFT));
        pose.hide(mesh.bone(SLEEVE_RIGHT));
        gauge(mesh, pose, stack);
        mesh.draw(draw, poseStack, pose, light);
        PackPortal.effects(entity, draw, poseStack, partialTicks);
        draw.flush(buffer);
        FusionCoreWorn.draw(stack, entity, poseStack, buffer, light, PackPortal.seconds(entity, partialTicks));
        poseStack.popPose();
    }

    /**
     * Side strips: one lit cell per energy bar, counted from the bottom, in the placed wrightport's colours: red up
     * to two bars, yellow up to four, then green. The grey cells behind show the rest. With a running Fusion Core all are white.
     */
    static void gauge(DroneMesh mesh, DroneMesh.Pose pose, ItemStack stack) {
        boolean fusion = FusionCore.running(stack);
        int lit = fusion ? EnergyBars.BARS : PortEnergy.itemBars(stack);
        int color = fusion ? ENERGY_FUSION : lit <= 2 ? ENERGY_RED : lit <= 4 ? ENERGY_YELLOW : ENERGY_GREEN;
        for (int bar = 1; bar <= EnergyBars.BARS; bar++) {
            int bone = mesh.bone("Energy_" + bar);
            if (bar > lit) {
                pose.hide(bone);
            } else {
                pose.tint(bone, color);
            }
        }
    }

    /**
     * From body space (Y down, +Z behind the player) to the mesh's space in blocks: Y up, the player's back at
     * z 16 and the neck at (8, 24).
     */
    private static void toModel(PoseStack poseStack) {
        poseStack.translate(0.0F, 0.0F, 2.0F / 16.0F);
        poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
        poseStack.translate(-0.5F, -1.5F, -1.0F);
    }

    /** @param side 1 for the left arm, -1 for the right */
    private static void sleeve(DroneDraw draw, PoseStack poseStack, DroneMesh mesh, DroneMesh.Pose pose, ModelPart arm, String bone,
            float side, boolean slim, int light) {
        if (!arm.visible) {
            return;
        }
        poseStack.pushPose();
        arm.translateAndRotate(poseStack);
        if (slim) {
            poseStack.translate(-side / 16.0F, 0.0F, 0.0F);
            poseStack.scale(SLIM, 1.0F, 1.0F);
            poseStack.translate(side / 16.0F, 0.0F, 0.0F);
        }
        poseStack.translate(-side * ARM_X / 16.0F, -ARM_Y / 16.0F, 0.0F);
        toModel(poseStack);
        poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        mesh.drawBone(draw, poseStack, pose, bone, light);
        poseStack.popPose();
    }
}
