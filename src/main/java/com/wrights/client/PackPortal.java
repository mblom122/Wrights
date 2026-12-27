package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.drone.WrightHomes.WornPack;
import com.wrights.entity.DroneEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The force field in the ring of a worn personal wrightport: where it is in the world for each wearer, how a
 * wright flies through it, and the light effects while one does. Client only, render thread only.
 */
final class PackPortal {
    /** Middle of the force field in the pack's model pixels; its outside faces model north. */
    private static final float FIELD_X = 8.0F;
    private static final float FIELD_Y = 17.35F;
    private static final float FIELD_Z = 13.8F;

    /** Up to here in {@link DroneEntity#portal} the wright lines up with the ring; from here on it flies straight in. */
    private static final float LINED_UP = 0.3F;
    /** Pixels in front of the field where the straight part starts, and behind it where it ends. */
    private static final float START_PX = 2.2F;
    private static final float END_PX = 2.0F;
    /** Part of the way where a wright's nose meets the field and where its tail has passed it. */
    private static final float TOUCH = 0.41F;
    private static final float GONE = 0.925F;
    /** The same two moments in the Blockbench animation "in", which "out" plays backwards. */
    private static final float ANIM_TOUCH = 1.5F;
    private static final float ANIM_GONE = 2.6F;
    private static final float ANIM_LENGTH = 3.0F;
    /** The first energy pixels gather a little before the nose touches the field. */
    private static final float IN_START = 0.25F;
    private static final int MAX_PLAYS = 4;

    private static final double SCAN_RANGE = 4.0D;
    private static final long FORGET_TICKS = 40L;
    /** Blocks per model pixel on a player of normal size. */
    private static final double PLAYER_PX = 0.9375D / 16.0D;

    private static final Map<Integer, Wearer> WEARERS = new HashMap<>();

    private PackPortal() {
    }

    /** The field in the world. {@code px} is blocks per model pixel, {@code outward} points away from the wearer. */
    record Field(Vec3 center, Vec3 outward, double px) {
    }

    private record Play(String animation, double started, float from, float rate) {
        float at(double seconds) {
            return this.from + (float) (seconds - this.started) * this.rate;
        }
    }

    private static final class Wearer {
        /** Field relative to the wearer's feet, with the body turned to yaw 0. */
        private Vec3 center;
        private Vec3 outward;
        private double px;
        private long seen = Long.MIN_VALUE;
        private long scanned = Long.MIN_VALUE;
        /** Wrights whose passage already has its effects, with the last tick they were here. */
        private final Map<Integer, Long> passing = new HashMap<>();
        private final List<Play> plays = new ArrayList<>();
    }

    private static Wearer wearer(LivingEntity entity) {
        long now = entity.level().getGameTime();
        if (WEARERS.size() > 16) {
            WEARERS.values().removeIf(w -> Math.abs(now - w.seen) > 100L);
        }
        return WEARERS.computeIfAbsent(entity.getId(), id -> new Wearer());
    }

    /** Notes where the pack was just drawn. {@code pose} is the pack's model space in blocks, relative to the camera. */
    static void drawn(LivingEntity entity, PoseStack pose, float partialTick) {
        Matrix4f matrix = pose.last().pose();
        Vector3f middle = matrix.transformPosition(FIELD_X / 16.0F, FIELD_Y / 16.0F, FIELD_Z / 16.0F, new Vector3f());
        Vector3f out = matrix.transformDirection(0.0F, 0.0F, -1.0F, new Vector3f());
        float scale = out.length();
        Vec3 center = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(middle.x, middle.y, middle.z)
                .subtract(feet(entity, partialTick));
        // The inventory screen draws the player too, in screen pixels: not a place in the world.
        if (scale < 1.0E-3F || center.lengthSqr() > 16.0D * scale * scale) {
            return;
        }
        float yaw = bodyYaw(entity, partialTick);
        Wearer wearer = wearer(entity);
        wearer.center = center.yRot(yaw);
        wearer.outward = new Vec3(out.x / scale, out.y / scale, out.z / scale).yRot(yaw);
        wearer.px = scale / 16.0D;
        wearer.seen = entity.level().getGameTime();
    }

    private static Field field(LivingEntity entity, float partialTick) {
        Wearer wearer = WEARERS.get(entity.getId());
        Vec3 feet = feet(entity, partialTick);
        float yaw = -bodyYaw(entity, partialTick);
        if (wearer != null && wearer.center != null && Math.abs(entity.level().getGameTime() - wearer.seen) <= 2L) {
            return new Field(feet.add(wearer.center.yRot(yaw)), wearer.outward.yRot(yaw), wearer.px);
        }
        // Not drawn (first person): where it is on a standing player.
        double px = PLAYER_PX * entity.getScale();
        Vec3 center = new Vec3(0.0D, FIELD_Y * px, (FIELD_Z - 18.0D) * px);
        return new Field(feet.add(center.yRot(yaw)), new Vec3(0.0D, 0.0D, -1.0D).yRot(yaw), px);
    }

    /** Where a wright hovers behind that wearer, as {@link com.wrights.drone.WrightHomes.WornPack#door} but smooth between two ticks. */
    static Vec3 door(LivingEntity entity, float partialTick) {
        return feet(entity, partialTick).add(new Vec3(0.0D, WornPack.DOOR_Y, -WornPack.DOOR_DEPTH).yRot(-bodyYaw(entity, partialTick)));
    }

    private static Vec3 feet(LivingEntity entity, float partialTick) {
        return new Vec3(Mth.lerp(partialTick, entity.xOld, entity.getX()), Mth.lerp(partialTick, entity.yOld, entity.getY()),
                Mth.lerp(partialTick, entity.zOld, entity.getZ()));
    }

    /** Radians. */
    private static float bodyYaw(LivingEntity entity, float partialTick) {
        return Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot) * Mth.DEG_TO_RAD;
    }

    /** Where to draw a wright on its way through a worn port. */
    record Flight(Vec3 middle, float yaw) {
    }

    /**
     * @param drone a wright with a {@link DroneEntity#packOwner()}
     * @param middle the middle of its hull where it would be drawn otherwise
     * @param yaw its yaw there
     * @return where it is on the line through the ring, or null if the wearer is not here
     */
    static Flight flight(DroneEntity drone, float inside, Vec3 middle, float yaw, float partialTick) {
        if (!(drone.level().getEntity(drone.packOwner()) instanceof LivingEntity owner)) {
            return null;
        }
        Field field = field(owner, partialTick);
        float straight = Mth.clamp((inside - LINED_UP) / (1.0F - LINED_UP), 0.0F, 1.0F);
        Vec3 onAxis = field.center().add(field.outward().scale(Mth.lerp(straight, START_PX, -END_PX) * field.px()));
        float w = Mth.clamp(inside / LINED_UP, 0.0F, 1.0F);
        w = w * w * (3.0F - 2.0F * w);
        Vec3 nose = drone.returning() ? field.outward().reverse() : field.outward();
        float ringYaw = (float) (Mth.atan2(nose.z, nose.x) * Mth.RAD_TO_DEG) - 90.0F;
        return new Flight(middle.lerp(onAxis, w), Mth.rotLerp(w, yaw, ringYaw));
    }

    /** Queues the light effects of the wrights passing this wearer's field. {@code pose} is in model pixels. */
    static void effects(LivingEntity entity, DroneDraw draw, PoseStack pose, float partialTick) {
        DroneMesh mesh = DroneMeshes.personalPortFx();
        if (mesh == null) {
            return;
        }
        Wearer wearer = wearer(entity);
        long tick = entity.level().getGameTime();
        double seconds = seconds(entity, partialTick);
        if (wearer.scanned != tick) {
            wearer.scanned = tick;
            scan(entity, wearer, tick);
            wearer.plays.removeIf(play -> play.at(seconds) > ANIM_LENGTH || play.started() > seconds + 1.0D);
        }
        for (Play play : wearer.plays) {
            DroneMesh.Pose p = mesh.pose();
            mesh.animate(p, play.animation(), Math.max(0.0F, play.at(seconds)), 1.0F);
            mesh.draw(draw, pose, p, PartModels.FULL_BRIGHT);
        }
    }

    static double seconds(LivingEntity entity, float partialTick) {
        return (entity.level().getGameTime() + (double) partialTick) / 20.0D;
    }

    private static void scan(LivingEntity entity, Wearer wearer, long tick) {
        for (DroneEntity drone : entity.level().getEntitiesOfClass(DroneEntity.class, entity.getBoundingBox().inflate(SCAN_RANGE),
                d -> d.packOwner() == entity.getId())) {
            float inside = drone.portal(1.0F);
            boolean in = drone.returning();
            // Out and in are two passages: by portal a wright can be back before the first is forgotten.
            int passage = in ? drone.getId() : ~drone.getId();
            boolean known = wearer.passing.containsKey(passage);
            if (known) {
                wearer.passing.put(passage, tick);
            } else if (in ? inside >= IN_START && inside < 1.0F : inside > 0.0F) {
                wearer.passing.put(passage, tick);
                float perPart = (ANIM_GONE - ANIM_TOUCH) / (GONE - TOUCH);
                float from = in ? ANIM_TOUCH + (inside - TOUCH) * perPart : ANIM_LENGTH - ANIM_GONE + (GONE - inside) * perPart;
                float rate = perPart * 20.0F / drone.ringTicks();
                if (wearer.plays.size() >= MAX_PLAYS) {
                    wearer.plays.remove(0);
                }
                wearer.plays.add(new Play(in ? "in" : "out", tick / 20.0D, from, rate));
            }
        }
        wearer.passing.values().removeIf(last -> tick - last > FORGET_TICKS || last > tick);
    }
}
