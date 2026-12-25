package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

import com.wrights.entity.DroneEntity;
import com.wrights.research.Ages;

/** The light under a wright that looks for ore: a cone down to the ground in the colour of its owner's age. All cones go in one batch. */
final class SurveyBeam {
    private static final float WIDE = 1.6F;

    private SurveyBeam() {
    }

    /** Like the mod's other light effects, it is off when the game's Particles setting is Minimal. */
    static boolean on(int age, ParticleStatus setting) {
        return age > 0 && setting != ParticleStatus.MINIMAL;
    }

    /** {@code pose} is at the wright's feet. */
    static void render(DroneEntity wright, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        if (!on(wright.beam(), Minecraft.getInstance().options.particles().get())) {
            return;
        }
        Vec3 from = wright.getPosition(partialTick);
        Vec3 ground = wright.level().clip(new ClipContext(from, from.add(0, -DroneEntity.BEAM_LENGTH, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.ANY, wright)).getLocation();
        float down = (float) (ground.y - from.y) + 0.03F;
        if (down > -0.2F) {
            return;
        }
        float time = wright.tickCount + partialTick;
        int rgb = Ages.color(wright.beam()) & 0xFFFFFF;
        int top = alpha(0.55F) | rgb;
        int low = alpha(0.14F + 0.05F * Mth.sin(time * 0.35F)) | rgb;
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());
        var at = pose.last();
        float turn = time * 0.06F;
        for (int side = 0; side < 4; side++) {
            float ax = Mth.cos(turn + side * Mth.HALF_PI) * WIDE;
            float az = Mth.sin(turn + side * Mth.HALF_PI) * WIDE;
            float bx = Mth.cos(turn + (side + 1) * Mth.HALF_PI) * WIDE;
            float bz = Mth.sin(turn + (side + 1) * Mth.HALF_PI) * WIDE;
            // The batch draws one side of a face only.
            quad(out, at, 0, 0, ax, az, bx, bz, down, top, low);
            quad(out, at, 0, 0, bx, bz, ax, az, down, top, low);
        }
    }

    private static void quad(VertexConsumer out, PoseStack.Pose at, float x, float z, float ax, float az, float bx, float bz, float down, int top, int low) {
        out.addVertex(at, x, 0.05F, z).setColor(top);
        out.addVertex(at, ax, down, az).setColor(low);
        out.addVertex(at, bx, down, bz).setColor(low);
        out.addVertex(at, x, 0.05F, z).setColor(top);
    }

    private static int alpha(float strength) {
        return Math.round(255 * strength) << 24;
    }
}
