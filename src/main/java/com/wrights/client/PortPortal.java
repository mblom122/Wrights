package com.wrights.client;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wrights.WrightsMod;
import com.wrights.drone.PortalTrip;
import com.wrights.entity.DroneEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The portals of a wrightport, one above the port and one where the wright works: a level pool of light like the one in
 * the Advanced Assembler's ring, with the light effects of the worn port. Those an Apex opens by itself, and those behind a player
 * who wears a port, are smaller and only the pool. The ones behind a player move with the player, so they are never in front of
 * the eyes. Each belongs to the wright that goes through it and is drawn with it, so a port without traffic costs nothing. When
 * the wright is far away already, the portal it left still closes by itself. Client only, render thread only.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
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
    /** Size of the portals an Apex opens by itself and of those behind a player, and the layers of light in them. */
    private static final float SLIP_SIZE = 0.62F;
    private static final int SLIP_SHELLS = 2;

    /** Height of a wright, and how far it goes on behind the portal. */
    private static final float TALL = 0.35F;
    private static final float BEHIND = 0.1F;
    /** Size of a wright inside the port. */
    private static final float SMALL = 0.4F;
    /** Part of a stage in which the portal opens before a wright comes out of it. */
    private static final float OPENS = 0.25F;
    private static final float OPEN_TICKS = 2.5F;
    private static final float CLOSE_TICKS = 4.0F;
    /** No portal is seen for longer. */
    private static final long LONGEST = 60L;

    /** A portal that opened: for what, where, behind whom ({@link DroneEntity#openedBehind}) and in which tick of the world. */
    private record Opened(PortalTrip.Stage stage, Vec3 at, int behind, long since) {
    }

    /** The portals to be seen, and the last picture in which their wright drew them. A wright that is quick has two. */
    private static final Map<Opened, Long> OPEN = new HashMap<>();
    private static long picture;

    private PortPortal() {
    }

    /** How to draw a wright that goes through a portal. {@code aside} is where it is seen from where it is. */
    record Look(float up, float size, float portal, Vec3 aside) {
    }

    /** Null when it is on none of these ways. */
    @Nullable
    static Look look(DroneEntity drone, float partialTick) {
        PortalTrip.Stage stage = drone.portalStage();
        if (!stage.portal()) {
            return null;
        }
        float way = way(stage, Mth.clamp((ticks(drone.stageTicks(), partialTick) - stage.before()) / stage.through(), 0.0F, 1.0F));
        float height = height(stage);
        Vec3 aside = Vec3.ZERO;
        Vec3 out = drone.openedAt();
        if (stage == PortalTrip.Stage.SLIP_OUT && out != null) {
            // It comes out beside the place it goes to, and glides over to it.
            aside = out.subtract(at(drone, partialTick)).scale(way);
        } else if (stage.pack() && drone.level().getEntity(drone.packOwner()) instanceof LivingEntity wearer) {
            aside = PackPortal.door(wearer, partialTick).subtract(at(drone, partialTick));
        }
        return new Look(way * (height + BEHIND), stage.atPort() ? Mth.lerp(Mth.clamp(way * 2.0F, 0.0F, 1.0F), SMALL, 1.0F) : 1.0F, height, aside);
    }

    private static Vec3 at(DroneEntity drone, float partialTick) {
        return new Vec3(Mth.lerp(partialTick, drone.xOld, drone.getX()), Mth.lerp(partialTick, drone.yOld, drone.getY()), Mth.lerp(partialTick, drone.zOld, drone.getZ()));
    }

    private static float ticks(int ticks, float partialTick) {
        return Math.max(0.0F, ticks - 1 + partialTick);
    }

    /** The portal over the place where the wright rests, in the port or at its work. */
    private static float height(PortalTrip.Stage stage) {
        return (float) (stage.atPort() ? PortalTrip.PORTAL_Y - 0.55D : stage.pack() ? PortalTrip.PACK_Y : stage.slips() ? PortalTrip.SLIP_Y : PortalTrip.OPEN_Y);
    }

    private static boolean small(PortalTrip.Stage stage) {
        return stage.slips() || stage.pack();
    }

    /** 0 at rest, 1 behind the portal. */
    private static float way(PortalTrip.Stage stage, float part) {
        float left = stage.in() ? part : 1.0F - Mth.clamp((part - OPENS) / (1.0F - OPENS), 0.0F, 1.0F);
        return left * Mth.sqrt(left);
    }

    /** The part of the stage in which the wright is that far on its way. */
    private static float when(PortalTrip.Stage stage, float way) {
        float left = (float) Math.pow(way, 2.0D / 3.0D);
        return stage.in() ? left : OPENS + (1.0F - OPENS) * (1.0F - left);
    }

    /** Draws the portal this wright last went through, where it was then. {@code pose} is at the wright's feet. */
    static void draw(DroneEntity drone, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        if (!drone.openedFor().portal() || drone.openedAt() == null) {
            return;
        }
        Opened portal = new Opened(drone.openedFor(), drone.openedAt(), drone.openedBehind(), drone.openedSince());
        pose.pushPose();
        Vec3 off = where(portal, drone.level(), partialTick).subtract(at(drone, partialTick));
        pose.translate(off.x, off.y, off.z);
        if (draw(portal, drone.level(), partialTick, pose, buffers)) {
            OPEN.put(portal, picture);
        }
        pose.popPose();
    }

    /** Portals whose wright is not drawn any more, as it is somewhere else by now. */
    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || OPEN.isEmpty()) {
            return;
        }
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            OPEN.clear();
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eyes = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        OPEN.entrySet().removeIf(entry -> {
            Opened portal = entry.getKey();
            if (entry.getValue() == picture) {
                return false;
            }
            pose.pushPose();
            Vec3 off = where(portal, level, partialTick).subtract(eyes);
            pose.translate(off.x, off.y, off.z);
            boolean open = draw(portal, level, partialTick, pose, buffers);
            pose.popPose();
            return !open;
        });
        picture++;
    }

    private static Vec3 where(Opened portal, Level level, float partialTick) {
        return portal.behind() >= 0 && level.getEntity(portal.behind()) instanceof LivingEntity wearer ? PackPortal.door(wearer, partialTick) : portal.at();
    }

    /** {@code pose} is where the wright rested. Whether there is still something of it to see, now or soon. */
    private static boolean draw(Opened portal, Level level, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        PortalTrip.Stage stage = portal.stage();
        long since = level.getGameTime() - portal.since();
        if (since < 0 || since > LONGEST) {
            return false;
        }
        float ticks = ticks((int) since, partialTick) - stage.before();
        float height = height(stage);
        float touches = when(stage, (height - TALL) / (height + BEHIND)) * stage.through();
        float gone = when(stage, height / (height + BEHIND)) * stage.through();
        float passed = Math.max(touches, gone);
        float open = Math.min(Mth.clamp(ticks / OPEN_TICKS, 0.0F, 1.0F), 1.0F - Mth.clamp((ticks - passed) / CLOSE_TICKS, 0.0F, 1.0F));
        float anim = stage.in() ? ANIM_TOUCH + (ticks - touches) * ANIM_RATE : ANIM_LENGTH - ANIM_GONE + (ticks - gone) * ANIM_RATE;
        boolean plays = !small(stage) && anim > 0.0F && anim < ANIM_LENGTH;
        if (open <= 0.01F && !plays) {
            return ticks < passed;
        }
        pose.pushPose();
        pose.translate(0.0F, height, 0.0F);
        float size = small(stage) ? SLIP_SIZE : 1.0F;
        int shells = small(stage) ? SLIP_SHELLS : SHELLS;
        if (open > 0.01F) {
            VertexConsumer out = buffers.getBuffer(BenchLamp.LIGHT);
            Vector3f middle = new Vector3f();
            BenchLamp.disc(out, pose.last(), middle, RADIUS * size * open, POOL_ALPHA * open, TEAL);
            Vector3f end = new Vector3f(0.0F, -BEAM * size, 0.0F);
            for (int shell = 1; shell <= shells; shell++) {
                float radius = RADIUS * 0.8F * size * open * shell / shells;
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
            mesh.animate(bones, stage.in() ? "in" : "out", anim, 1.0F);
            DroneDraw draw = new DroneDraw((level.getGameTime() % 24000L + partialTick) / 20.0D);
            mesh.draw(draw, pose, bones, PartModels.FULL_BRIGHT);
            draw.flush(buffers);
        }
        pose.popPose();
        return true;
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
