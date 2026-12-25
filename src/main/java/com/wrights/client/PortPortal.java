package com.wrights.client;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wrights.drone.PortalTrip;
import com.wrights.entity.DroneEntity;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The portals of a placed wrightport, one above the port and one where the wright works: a level pool of light like the one in
 * the Advanced Assembler's ring, with the light effects of the worn port. Each belongs to the wright that goes through it and
 * is drawn with it, so a port without traffic costs nothing. Client only, render thread only.
 */
final class PortPortal {
    /** The light effects in the worn port's model: their middle and their size in pixels. */
    private static final float FX_X = 8.0F;
    private static final float FX_Y = 17.35F;
    private static final float FX_Z = 14.4F;
    private static final float FX_SCALE = 1.6F / 16.0F;
    /** When a wright meets the field and when it has passed it in the animation "in", which "out" plays backwards. */
    private static final float ANIM_TOUCH = 1.5F;
    private static final float ANIM_GONE = 2.6F;
    private static final float ANIM_LENGTH = 3.0F;
    /** Seconds of the animation in a tick. */
    private static final float ANIM_RATE = (ANIM_GONE - ANIM_TOUCH) / 4.0F;

    private static final int TEAL = 0x3CF0E6;
    private static final float RADIUS = 0.42F;
    private static final float POOL_ALPHA = 0.75F;
    private static final float BEAM_ALPHA = 0.16F;
    private static final float BEAM = 0.8F;
    private static final int SHELLS = 3;

    /** Height of a wright, and how far it goes on behind the portal. */
    private static final float TALL = 0.35F;
    private static final float BEHIND = 0.1F;
    /** Size of a wright inside the port. */
    private static final float SMALL = 0.4F;
    /** Part of a stage in which the portal opens before a wright comes out of it. */
    private static final float OPENS = 0.25F;
    private static final float OPEN_TICKS = 2.5F;
    private static final float CLOSE_TICKS = 4.0F;

    private PortPortal() {
    }

    /** How to draw a wright that goes through a portal. */
    record Look(float up, float size, float portal) {
    }

    /** Null when it is on none of these ways. */
    @Nullable
    static Look look(DroneEntity drone, float partialTick) {
        PortalTrip.Stage stage = drone.portalStage();
        if (!stage.portal()) {
            return null;
        }
        float way = way(stage, Mth.clamp(ticks(drone.stageTicks(), partialTick) / stage.ticks(), 0.0F, 1.0F));
        float height = height(stage);
        return new Look(way * (height + BEHIND), stage.atPort() ? Mth.lerp(Mth.clamp(way * 2.0F, 0.0F, 1.0F), SMALL, 1.0F) : 1.0F, height);
    }

    private static float ticks(int ticks, float partialTick) {
        return Math.max(0.0F, ticks - 1 + partialTick);
    }

    /** The portal over the place where the wright rests, in the port or at its work. */
    private static float height(PortalTrip.Stage stage) {
        return (float) (stage.atPort() ? PortalTrip.PORTAL_Y - 0.55D : PortalTrip.OPEN_Y);
    }

    private static boolean up(PortalTrip.Stage stage) {
        return stage == PortalTrip.Stage.RISE || stage == PortalTrip.Stage.ENTER;
    }

    /** 0 at rest, 1 behind the portal. */
    private static float way(PortalTrip.Stage stage, float part) {
        float left = up(stage) ? part : 1.0F - Mth.clamp((part - OPENS) / (1.0F - OPENS), 0.0F, 1.0F);
        return left * Mth.sqrt(left);
    }

    /** The part of the stage in which the wright is that far on its way. */
    private static float when(PortalTrip.Stage stage, float way) {
        float left = (float) Math.pow(way, 2.0D / 3.0D);
        return up(stage) ? left : OPENS + (1.0F - OPENS) * (1.0F - left);
    }

    /** Draws the portal this wright last went through, where it was then. {@code pose} is at the wright's feet. */
    static void draw(DroneEntity drone, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        PortalTrip.Stage stage = drone.openedFor();
        Vec3 at = drone.openedAt();
        if (!stage.portal() || at == null) {
            return;
        }
        float ticks = ticks(drone.openedTicks(), partialTick);
        float height = height(stage);
        float touches = when(stage, (height - TALL) / (height + BEHIND)) * stage.ticks();
        float gone = when(stage, height / (height + BEHIND)) * stage.ticks();
        float passed = Math.max(touches, gone);
        float open = Math.min(Mth.clamp(ticks / OPEN_TICKS, 0.0F, 1.0F), 1.0F - Mth.clamp((ticks - passed) / CLOSE_TICKS, 0.0F, 1.0F));
        float anim = up(stage) ? ANIM_TOUCH + (ticks - touches) * ANIM_RATE : ANIM_LENGTH - ANIM_GONE + (ticks - gone) * ANIM_RATE;
        boolean plays = anim > 0.0F && anim < ANIM_LENGTH;
        if (open <= 0.01F && !plays) {
            return;
        }
        pose.pushPose();
        pose.translate(at.x - Mth.lerp(partialTick, drone.xOld, drone.getX()), at.y - Mth.lerp(partialTick, drone.yOld, drone.getY()) + height,
                at.z - Mth.lerp(partialTick, drone.zOld, drone.getZ()));
        if (open > 0.01F) {
            VertexConsumer out = buffers.getBuffer(BenchLamp.LIGHT);
            Vector3f middle = new Vector3f();
            BenchLamp.disc(out, pose.last(), middle, RADIUS * open, POOL_ALPHA * open, TEAL);
            Vector3f end = new Vector3f(0.0F, -BEAM, 0.0F);
            for (int shell = 1; shell <= SHELLS; shell++) {
                float radius = RADIUS * 0.8F * open * shell / SHELLS;
                BenchLamp.wall(out, pose.last(), middle, radius, BEAM_ALPHA * open, end, radius, 0.0F, TEAL);
            }
        }
        DroneMesh mesh = DroneMeshes.personalPortFx();
        if (plays && mesh != null) {
            // The effects stand upright in their model; here their outside looks down, to where the wright is.
            pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
            pose.scale(FX_SCALE, FX_SCALE, FX_SCALE);
            pose.translate(-FX_X, -FX_Y, -FX_Z);
            DroneMesh.Pose bones = mesh.pose();
            mesh.animate(bones, up(stage) ? "in" : "out", anim, 1.0F);
            DroneDraw draw = new DroneDraw((drone.level().getGameTime() % 24000L + partialTick) / 20.0D);
            mesh.draw(draw, pose, bones, PartModels.FULL_BRIGHT);
            draw.flush(buffers);
        }
        pose.popPose();
    }

    /** Buffers in which nothing reaches over that height, so what has passed the portal is gone. */
    static MultiBufferSource below(MultiBufferSource buffers, float top) {
        return type -> new Below(buffers.getBuffer(type), top);
    }

    private record Below(VertexConsumer out, float top) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.out.addVertex(x, Math.min(y, this.top), z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            this.out.setColor(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.out.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            this.out.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            this.out.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            this.out.setNormal(x, y, z);
            return this;
        }
    }
}
