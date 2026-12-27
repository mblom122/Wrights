package com.wrights.client;

import com.wrights.WrightsMod;
import com.wrights.entity.DroneEntity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import org.joml.Vector3f;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class DroneRenderer extends EntityRenderer<DroneEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "textures/item/part/shell.png");
    /** World body scale: half of the earlier 0.7 × 0.75, so wrights read as small helpers next to blocks. */
    private static final float SCALE = 0.7F * 0.75F * 0.5F;

    /** Middle of the hull above the entity's feet, in blocks at full size. */
    private static final float MIDDLE = 0.075F + (5.6F - WrightModel.BOTTOM) / 16.0F * SCALE;

    public DroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.075F;
    }

    @Override
    public void render(DroneEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float inside = entity.portal(partialTick);
        if (inside >= 0.999F) {
            // Through the force field of a worn port.
            return;
        }
        PortPortal.Look look = PortPortal.look(entity, partialTick);
        if (entity.portalStage().hidden() || look != null && look.up() >= look.portal()) {
            // Between the portals, or still wholly behind the one it comes out of. The one it went into still closes.
            PortPortal.draw(entity, partialTick, pose, buffers);
            return;
        }
        float dock = look == null ? entity.dockScale(partialTick) : look.size();
        MultiBufferSource hull = look == null ? buffers
                : PortPortal.below(buffers, pose.last().pose().transformPosition(0.0F, look.portal() + (float) look.aside().y, 0.0F, new Vector3f()).y);
        SurveyBeam.render(entity, partialTick, pose, buffers);
        pose.pushPose();
        if (look != null) {
            pose.translate(look.aside().x, look.up() + look.aside().y, look.aside().z);
        }
        if (inside > 0.0F && entity.packOwner() >= 0) {
            Vec3 feet = new Vec3(Mth.lerp(partialTick, entity.xOld, entity.getX()), Mth.lerp(partialTick, entity.yOld, entity.getY()),
                    Mth.lerp(partialTick, entity.zOld, entity.getZ()));
            if (look != null) {
                feet = feet.add(look.aside());
            }
            Vec3 middle = feet.add(0.0D, MIDDLE, 0.0D);
            PackPortal.Flight flight = PackPortal.flight(entity, inside, middle, yaw, partialTick);
            if (flight != null) {
                Vec3 move = flight.middle().subtract(middle);
                pose.translate(move.x, move.y, move.z);
                yaw = flight.yaw();
            }
        }
        float age = entity.tickCount + partialTick;
        float bob = Mth.sin(age * 0.15F) * 0.015F * dock;
        pose.translate(0.0F, 0.075F * dock + bob, 0.0F);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
        float body = SCALE * dock;
        pose.scale(body, body, body);
        pose.translate(-0.5F, -WrightModel.BOTTOM / 16.0F, -0.5F);
        // Place/Exchange outbound: place material. Mine / Exchange after swap (void off): haul. Home: carried.
        WrightModel.State state = new WrightModel.State(age / 20.0, age * 40.0F, entity.grip(partialTick), entity.displayCargo(),
                entity.level(), entity.getId(), CarryDraw.of(entity));
        WrightModel.render(pose, hull, entity.parts(), state, light);
        pose.popPose();
        PortPortal.draw(entity, partialTick, pose, buffers);
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    @Override
    protected float getShadowRadius(DroneEntity entity) {
        return entity.portalStage() == com.wrights.drone.PortalTrip.Stage.NONE ? super.getShadowRadius(entity) : 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(DroneEntity entity) {
        return TEXTURE;
    }
}
