package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.wrights.power.CrystalGeneratorBlock;
import com.wrights.power.CrystalFuel;
import com.wrights.power.CrystalGeneratorBlockEntity;
import com.wrights.power.CrystalLook;
import com.wrights.power.FuelWave;
import com.wrights.power.StripPulse;

/**
 * What the game draws on a Crystal Generator: the fuel on its pedestal, the flat ring round it, and the light. The fuel stands
 * still, and looks as what it is: a cluster of amethyst shards, a small Amethyst Block on one corner, or a Resonance Crystal.
 * All is dim while nothing burns. While something does the fuel glows and a white wave rises through it, the ring turns round it
 * with its inner face lit, a ring of violet plasma runs inside it, four thin bars of light reach in to the fuel, and each of the
 * four claws over it shoots a thin violet laser down on it, as the Crystal Grower's. A pulse of light runs up the cyan strips on the four arms outside the ring, from the foot
 * of each post to the gold tip of its claw, which flashes as it arrives; between two pulses the strips are dimmer than a still
 * generator's. Stronger and faster under Resonance Overdrive.
 * <p>With an Overdrive Core fitted, a gold and violet capsule sits in each claw and a halo hangs over the ring, turning the other
 * way. While it burns, strands of light wind up round the fuel into the halo, lightning jumps from the capsules to the fuel, and
 * now and then a wave of light spreads out from the halo.
 */
public class CrystalGeneratorRenderer implements BlockEntityRenderer<CrystalGeneratorBlockEntity> {
    private static final int VIOLET = 0xC79BFF;
    private static final int PLASMA = 0xA868FF;
    private static final int HALO = 0x9A5CFF;
    private static final int BAR = 0xD8C2FF;
    private static final int WHITE = 0xF4ECFF;
    /** Where the plasma lies: level with the underside of the ring, in blocks above the floor. */
    private static final float PLASMA_HEIGHT = 15.4F / 16.0F;
    /** The plasma ring: from the middle to the middle of its tube, and half the tube's width. */
    private static final float PLASMA_RADIUS = 4.3F / 16.0F;
    private static final float PLASMA_TUBE = 0.55F / 16.0F;
    /** The soft light round the plasma reaches this far to each side of it. */
    private static final float HALO_REACH = 1.3F / 16.0F;
    /** A bar of light: from where to where, counted from the middle, and half its width. */
    private static final float BAR_FROM = 0.6F / 16.0F;
    private static final float BAR_TO = 4.6F / 16.0F;
    private static final float BAR_HALF = 0.125F / 16.0F;
    private static final int PLASMA_PIECES = 32;
    /** The shards are drawn darker than the Amethyst Block whose picture they have. */
    private static final float[] SHARD_TINT = {0.66F, 0.52F, 0.84F};
    private static final float[] NO_TINT = {1.0F, 1.0F, 1.0F};
    /** The light in the heart of a burning Resonance Crystal. */
    private static final int HEART = 0xDCFFFF;
    /** The wave and the heart are drawn in pieces no higher than this, in model pixels, a hair outside the fuel. */
    private static final float WAVE_PIECE = 0.6F;
    private static final float WAVE_LIFT = 0.02F / 16.0F;
    // The lasers, in model pixels from the middle. They have the Crystal Grower's colours and build.
    private static final int LASER = 0xA050FF;
    private static final int LASER_LIGHT = 0xE0C4FF;
    /** A shade lighter on a Resonance Crystal. */
    private static final int LASER_CRYSTAL = 0xBC84FF;
    private static final int LASER_LIGHT_CRYSTAL = 0xF0E2FF;
    private static final int PURE_WHITE = 0xFFFFFF;
    /** Where a laser leaves the gold tip of its claw. Where it lands is up to the fuel: see {@link CrystalLook}. */
    private static final float LASER_FROM_OUT = 2.5F;
    private static final float LASER_FROM_Y = 24.25F;
    /** Ticks between two pulses down a laser. */
    private static final float PULSE_EVERY = 26.0F;
    private static final float PULSE_EVERY_OVERDRIVE = 13.0F;
    // The cyan strips on the arms, in model pixels: how far from the middle the arm's face and the strip's face lie, and half its width.
    private static final int STRIP_LIGHT = 0xD8FFFF;
    private static final int STRIP_GLOW = 0x58E6FF;
    private static final float POST_FACE = 6.9F;
    private static final float POST_STRIP = 7.125F;
    private static final float CLAW_FACE = 10.3F;
    private static final float CLAW_STRIP = 10.525F;
    private static final float STRIP_HALF = 0.25F;
    /** The light lies this far outside the strip, so the two never fight for the same place. */
    private static final float STRIP_LIFT = 0.02F;
    /** The pulse is drawn in pieces no higher than this. */
    private static final float STRIP_PIECE = 0.5F;
    /** The soft light round the pulse reaches this far to each side of the strip's middle, over the arm's face. */
    private static final float STRIP_GLOW_HALF = 0.65F;
    /** The middle of a claw's gold tip, where the flash is: how far from the middle of the block, and how high. */
    private static final float TIP_OUT = 3.0F;
    private static final float TIP_Y = 24.9F;
    private static final float TIP_HALF_OUT = 0.7F;
    private static final float TIP_HALF_Y = 0.6F;
    private static final float TIP_HALF_WIDE = 0.65F;
    // What an Overdrive Core brings, in model pixels from the middle.
    private static final int DRIVE = 0xC05CFF;
    private static final int DRIVE_HOT = 0xFF7CF4;
    private static final int DRIVE_WHITE = 0xFFF0FF;
    private static final float HALO_Y = 16.0F * CrystalGeneratorBlockEntity.HALO_HEIGHT;
    private static final float HALO_OUT = 16.0F * CrystalGeneratorBlockEntity.HALO_RADIUS;
    /** The inner face of a capsule, where its lightning leaves it. */
    private static final float CAPSULE_OUT = 6.95F;
    /** The strands that wind up round the fuel: how many, in how many pieces, from where, how wide at first, and how far round they go. */
    private static final int STRANDS = 3;
    private static final int STRAND_PIECES = 18;
    private static final float STRAND_FROM = 12.2F;
    private static final float STRAND_OUT = 3.4F;
    private static final float STRAND_ROUND = 5.2F;
    /** A flash of lightning: how many pieces, how far it strays, and how many ticks it stands before the next. */
    private static final int ARC_PIECES = 7;
    private static final float ARC_STRAYS = 0.75F;
    private static final int ARC_TICKS = 3;
    /** Ticks between two waves out from the halo, how long one lasts, and how far it goes. */
    private static final int WAVE_EVERY = 50;
    private static final float WAVE_LASTS = 18.0F;
    private static final float WAVE_TO = 10.0F;
    /** Past this many blocks its strands and lightning are too small to see and are not drawn. */
    private static final double DRIVE_SEEN = 40.0;
    private static final Matrix4f UPRIGHT = new Matrix4f();
    private static final Matrix4f ON_ITS_CORNER = onItsCorner();
    /** Stands for the light of the heart where the height of the wave is asked for. */
    private static final float HEART_LIGHT = Float.NEGATIVE_INFINITY;
    // Used again for every face, so a burning generator leaves nothing to clean up each frame. Only the render thread draws.
    private static final Vector3f[] CORNER = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private static final Vector3f[] POINT = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private static final Vector3f NORMAL = new Vector3f();
    private static final Vector3f EDGE = new Vector3f();
    private static final Vector3f ALONG = new Vector3f();
    private static final float[] LIGHT = new float[4];
    private static final Direction[] SIDES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};

    public CrystalGeneratorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(CrystalGeneratorBlockEntity generator, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (generator.getLevel() == null) {
            return;
        }
        BlockState state = generator.getBlockState();
        boolean over = state.getValue(CrystalGeneratorBlock.OVERDRIVE);
        float glow = generator.glow(partialTick);
        double now = generator.getLevel().getGameTime() + (double) partialTick;
        float breath = 0.5F + 0.5F * Mth.sin((float) (now * (over ? 0.22 : 0.11)));
        CrystalFuel.Kind shown = generator.shown();

        pose.pushPose();
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(CrystalGeneratorBlock.FACING).toYRot()));

        // The ring: the one thing that turns, lit by the world, its inner face and panels by themselves.
        int around = LevelRenderer.getLightColor(generator.getLevel(), generator.getBlockPos().above());
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-generator.ring(partialTick)));
        pose.translate(-0.5F, 0.0F, -0.5F);
        shaded(pose, buffers, PartModels.CRYSTAL_GENERATOR_RING, around);
        if (state.getValue(CrystalGeneratorBlock.LIT)) {
            PartModels.render(pose, buffers, over ? PartModels.CRYSTAL_GENERATOR_RING_OVER : PartModels.CRYSTAL_GENERATOR_RING_ON, PartModels.FULL_BRIGHT, 0xFFFFFFFF);
        }
        pose.popPose();

        boolean core = generator.core();
        if (core) {
            drive(pose, buffers, generator.halo(partialTick), glow, breath, now, around);
        }

        if (shown != null) {
            fuel(pose, buffers, shown, glow, breath, over, now, around);
        }

        if (core) {
            // The parts first: this light leaves no depth, so what is drawn after it would cover it.
            if (buffers instanceof MultiBufferSource.BufferSource source) {
                source.endBatch(Sheets.cutoutBlockSheet());
            }
            VertexConsumer shine = buffers.getBuffer(BeamLight.GLOW);
            driveGlow(shine, pose, now, glow, breath);
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            if (glow > 0.01F && camera.getPosition().distanceToSqr(generator.getBlockPos().getCenter()) < DRIVE_SEEN * DRIVE_SEEN) {
                strands(shine, pose, now, glow, over);
                if (shown != null) {
                    lightning(shine, pose, now, glow, over, CrystalLook.of(shown), generator.getBlockPos().asLong(), camera);
                }
            }
        }
        if (glow > 0.01F) {
            dim(buffers, pose, glow);
            VertexConsumer out = buffers.getBuffer(RenderType.lightning());
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            strips(out, pose, now, glow, over, camera);
            if (shown != null) {
                lasers(out, pose, now, glow, over, shown, camera);
            }
            pose.translate(0.0F, PLASMA_HEIGHT, 0.0F);
            float strong = over ? 1.3F : 1.0F;
            // The plasma runs round: a wave of light goes along it.
            float run = (float) (now * (over ? 0.16 : 0.08));
            plasma(out, pose, PLASMA_TUBE * strong, run, glow * (0.55F + 0.2F * breath) * (over ? 1.0F : 0.85F));
            halo(out, pose, PLASMA_RADIUS, HALO_REACH * strong, glow * (over ? 0.24F : 0.15F) * (0.8F + 0.2F * breath), HALO);
            for (int bar = 0; bar < 4; bar++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(45.0F + bar * 90.0F));
                // Each bar flickers by itself.
                float flicker = 0.65F + 0.35F * Mth.sin((float) (now * (over ? 0.9 : 0.45) + bar * 1.7));
                float strength = glow * flicker;
                bar(out, pose, BAR_HALF * 2.0F * strong, argb(0.5F * strength, BAR));
                bar(out, pose, BAR_HALF * strong, argb(0.85F * strength, WHITE));
                pose.popPose();
            }
        }
        pose.popPose();
    }

    /** What an Overdrive Core adds to the model: the capsules in the claws, and the halo. Its violet parts breathe, faintly while nothing burns. */
    private static void drive(PoseStack pose, MultiBufferSource buffers, float turned, float glow, float breath, double now, int around) {
        float rest = 0.55F + 0.12F * (float) Math.sin(now * 0.06);
        int light = Math.round(255.0F * Mth.lerp(glow, rest, 0.85F + 0.15F * breath));
        int tint = 0xFF000000 | light << 16 | light << 8 | light;
        pose.pushPose();
        pose.translate(-0.5F, 0.0F, -0.5F);
        shaded(pose, buffers, PartModels.CRYSTAL_GENERATOR_DRIVE, around);
        PartModels.render(pose, buffers, PartModels.CRYSTAL_GENERATOR_DRIVE_LIT, PartModels.FULL_BRIGHT, tint);
        pose.popPose();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(turned));
        pose.translate(-0.5F, 0.0F, -0.5F);
        shaded(pose, buffers, PartModels.CRYSTAL_GENERATOR_HALO, around);
        PartModels.render(pose, buffers, PartModels.CRYSTAL_GENERATOR_HALO_LIT, PartModels.FULL_BRIGHT, tint);
        pose.popPose();
    }

    /** The soft light round the halo, there also while nothing burns, and the wave that spreads out from it now and then while something does. */
    private static void driveGlow(VertexConsumer out, PoseStack pose, double now, float glow, float breath) {
        pose.pushPose();
        pose.translate(0.0F, HALO_Y / 16.0F, 0.0F);
        halo(out, pose, HALO_OUT / 16.0F, 1.7F / 16.0F, Mth.lerp(glow, 0.10F + 0.05F * (float) Math.sin(now * 0.06), 0.34F + 0.12F * breath), DRIVE);
        float wave = (float) (now % WAVE_EVERY) / WAVE_LASTS;
        if (glow > 0.01F && wave < 1.0F) {
            float far = 1.0F - (1.0F - wave) * (1.0F - wave);
            halo(out, pose, Mth.lerp(far, HALO_OUT, WAVE_TO) / 16.0F, 0.9F / 16.0F, glow * 0.8F * (1.0F - wave), DRIVE_HOT);
        }
        pose.popPose();
    }

    /** Strands of light that wind up round the fuel, wider and wider, into the halo. {@code pose} is in the middle of the block. */
    private static void strands(VertexConsumer out, PoseStack pose, double now, float glow, boolean over) {
        float turned = (float) (now * (over ? 0.24 : 0.15) % Mth.TWO_PI);
        float beat = (float) (now * (over ? 0.55 : 0.35) % Mth.TWO_PI);
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        for (int strand = 0; strand < STRANDS; strand++) {
            float start = strand * Mth.TWO_PI / STRANDS - turned;
            for (int piece = 0; piece < STRAND_PIECES; piece++) {
                float a = (float) piece / STRAND_PIECES;
                float b = (float) (piece + 1) / STRAND_PIECES;
                float lightA = glow * strand(a, beat);
                float lightB = glow * strand(b, beat);
                ribbon(out, pose, start, a, b, 0.6F, argb(0.6F * lightA, DRIVE), argb(0.6F * lightB, DRIVE));
                ribbon(out, pose, start, a, b, 0.14F, argb(0.9F * lightA, DRIVE_WHITE), argb(0.9F * lightB, DRIVE_WHITE));
            }
        }
        pose.popPose();
    }

    /** How bright a strand is at a part of its way up: nothing where it starts, with beads of light that run up it. */
    private static float strand(float up, float beat) {
        return Math.min(1.0F, up * 3.0F) * (0.55F + 0.45F * Mth.sin(up * 9.0F - beat));
    }

    private static void ribbon(VertexConsumer out, PoseStack pose, float start, float a, float b, float half, int from, int to) {
        // They turn against the ring, as the halo does, and wind the way that makes them rise.
        float angleA = start + a * STRAND_ROUND;
        float angleB = start + b * STRAND_ROUND;
        float outA = Mth.lerp(a * a, STRAND_OUT, HALO_OUT - 0.5F);
        float outB = Mth.lerp(b * b, STRAND_OUT, HALO_OUT - 0.5F);
        float yA = Mth.lerp(a, STRAND_FROM, HALO_Y);
        float yB = Mth.lerp(b, STRAND_FROM, HALO_Y);
        float xa = outA * Mth.cos(angleA);
        float za = outA * Mth.sin(angleA);
        float xb = outB * Mth.cos(angleB);
        float zb = outB * Mth.sin(angleB);
        both(out, pose, xa, yA - half, za, xa, yA + half, za, xb, yB + half, zb, xb, yB - half, zb, from, to);
    }

    /**
     * Lightning from each capsule in through the halo to the fuel. A flash stands a few ticks, fading, and then another takes its
     * place or none does. Where it goes is worked out from the time, so nothing is kept. {@code pose} is in the middle of the block.
     */
    private static void lightning(VertexConsumer out, PoseStack pose, double now, float glow, boolean over, CrystalLook look, long seed, Camera camera) {
        long beat = (long) Math.floor(now / ARC_TICKS);
        float gone = (float) (now / ARC_TICKS - beat);
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        for (int claw = 0; claw < 4; claw++) {
            int key = (int) (beat * 7919L + claw * 104729L + seed * 31L);
            boolean strikes = chance(key) < (over ? 0.7F : 0.45F);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(45.0F + claw * 90.0F));
            dot(out, pose, CAPSULE_OUT, HALO_Y, strikes ? 1.9F : 1.2F, argb(glow * (strikes ? 0.8F - 0.3F * gone : 0.35F), DRIVE), camera);
            if (strikes) {
                float strength = glow * (1.0F - 0.6F * gone);
                float toOut = look.laserOut() + 0.3F;
                float toY = Mth.lerp(chance(key + 1), look.foot() + look.tall() * 0.5F, look.laserY());
                float x = CAPSULE_OUT;
                float y = HALO_Y;
                float z = 0.0F;
                for (int piece = 1; piece <= ARC_PIECES; piece++) {
                    float along = (float) piece / ARC_PIECES;
                    boolean last = piece == ARC_PIECES;
                    float nextX = Mth.lerp(along, CAPSULE_OUT, toOut);
                    float nextY = Mth.lerp(along * along, HALO_Y, toY) + (last ? 0.0F : (chance(key + 10 + piece) - 0.5F) * 2.0F * ARC_STRAYS);
                    float nextZ = last ? 0.0F : (chance(key + 30 + piece) - 0.5F) * 2.0F * ARC_STRAYS;
                    arc(out, pose, x, y, z, nextX, nextY, nextZ, 0.3F, argb(0.5F * strength, DRIVE_HOT));
                    arc(out, pose, x, y, z, nextX, nextY, nextZ, 0.09F, argb(strength, DRIVE_WHITE));
                    x = nextX;
                    y = nextY;
                    z = nextZ;
                }
                dot(out, pose, toOut + 0.1F, toY, 1.4F, argb(0.8F * strength, DRIVE_HOT), camera);
            }
            pose.popPose();
        }
        pose.popPose();
    }

    /** A piece of lightning: two crossed strips, seen from both sides. */
    private static void arc(VertexConsumer out, PoseStack pose, float ax, float ay, float az, float bx, float by, float bz, float half, int colour) {
        both(out, pose, ax, ay - half, az, ax, ay + half, az, bx, by + half, bz, bx, by - half, bz, colour, colour);
        both(out, pose, ax, ay, az - half, ax, ay, az + half, bx, by, bz + half, bx, by, bz - half, colour, colour);
    }

    /** A number from 0 to 1 that is always the same for the same key. */
    private static float chance(int key) {
        return (Mth.murmurHash3Mixer(key) >>> 8) / (float) (1 << 24);
    }

    /**
     * A part that turns, drawn with the light and shade a block has: full from above, less on its sides, least from below,
     * going smoothly from one to the next as it turns.
     */
    private static void shaded(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation id, int light) {
        shaded(pose, buffers, id, light, NO_TINT, 0.0F);
    }

    /**
     * @param tint what tinted faces are multiplied by
     * @param lift how much of the shade is taken away, 0 to 1: a part that glows is less shaded
     */
    private static void shaded(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation id, int light, float[] tint, float lift) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(id);
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        var at = pose.last();
        RandomSource random = RandomSource.create(42L);
        Vector3f normal = new Vector3f();
        Vector3f edge = new Vector3f();
        for (Direction side : SIDES) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(null, side, random, ModelData.EMPTY, null)) {
                int[] v = quad.getVertices();
                int step = v.length / 4;
                float x = Float.intBitsToFloat(v[0]);
                float y = Float.intBitsToFloat(v[1]);
                float z = Float.intBitsToFloat(v[2]);
                normal.set(Float.intBitsToFloat(v[step]) - x, Float.intBitsToFloat(v[step + 1]) - y, Float.intBitsToFloat(v[step + 2]) - z);
                edge.set(Float.intBitsToFloat(v[3 * step]) - x, Float.intBitsToFloat(v[3 * step + 1]) - y, Float.intBitsToFloat(v[3 * step + 2]) - z);
                normal.cross(edge);
                at.normal().transform(normal);
                float shade = 1.0F;
                if (normal.lengthSquared() > 1.0E-12F) {
                    normal.normalize();
                    shade = 0.6F * normal.x * normal.x + 0.8F * normal.z * normal.z + (normal.y > 0.0F ? 1.0F : 0.5F) * normal.y * normal.y;
                }
                shade += (1.0F - shade) * lift;
                float[] colour = quad.isTinted() ? tint : NO_TINT;
                out.putBulkData(at, quad, shade * colour[0], shade * colour[1], shade * colour[2], 1.0F, light, OverlayTexture.NO_OVERLAY);
            }
        }
    }

    private static ModelResourceLocation model(CrystalFuel.Kind kind) {
        return switch (kind) {
            case SHARD -> PartModels.CRYSTAL_GENERATOR_SHARDS;
            case BLOCK -> PartModels.CRYSTAL_GENERATOR_AMETHYST_BLOCK;
            case CRYSTAL -> PartModels.CRYSTAL_GENERATOR_CRYSTAL;
        };
    }

    /** How the fuel is turned from the way its model is written: only the small block is, to stand on one corner. In blocks. */
    private static Matrix4f turned(CrystalFuel.Kind kind) {
        return kind == CrystalFuel.Kind.BLOCK ? ON_ITS_CORNER : UPRIGHT;
    }

    private static Matrix4f onItsCorner() {
        float middle = (CrystalLook.PEDESTAL + CrystalLook.BLOCK_TALL / 2.0F) / 16.0F;
        return new Matrix4f().translate(0.5F, middle, 0.5F).rotateZ(CrystalLook.BLOCK_TURN_Z * Mth.DEG_TO_RAD).rotateX(CrystalLook.BLOCK_TURN_X * Mth.DEG_TO_RAD)
                .translate(-0.5F, -middle, -0.5F);
    }

    /**
     * What stands on the pedestal. It never moves. Lit by the world while it is still; while it burns it gives its own light, a
     * soft light lies round it and a white wave rises through it. A Resonance Crystal is brighter than amethyst, with a pale
     * heart. {@code pose} is in the middle of the block.
     */
    private static void fuel(PoseStack pose, MultiBufferSource buffers, CrystalFuel.Kind kind, float glow, float breath, boolean over, double now, int around) {
        CrystalLook look = CrystalLook.of(kind);
        ModelResourceLocation id = model(kind);
        Matrix4f turn = turned(kind);
        boolean crystal = kind == CrystalFuel.Kind.CRYSTAL;
        pose.pushPose();
        pose.translate(-0.5F, 0.0F, -0.5F);
        pose.pushPose();
        pose.mulPose(turn);
        shaded(pose, buffers, id, glow > 0.5F ? PartModels.FULL_BRIGHT : around, kind == CrystalFuel.Kind.SHARD ? SHARD_TINT : NO_TINT, (crystal ? 0.75F : 0.45F) * glow);
        if (buffers instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(Sheets.cutoutBlockSheet());
        }
        if (glow > 0.01F) {
            float height = (look.foot() + look.tall() / 2.0F) / 16.0F;
            float strong = crystal ? 1.3F : 1.0F;
            shell(pose, buffers, id, height, 1.22F, strong * glow * (0.30F + 0.20F * breath), VIOLET);
            if (crystal) {
                shell(pose, buffers, id, height, 1.1F, glow * (0.26F + 0.12F * breath), HEART);
            }
            if (over) {
                shell(pose, buffers, id, height, 1.5F, glow * (0.16F + 0.16F * (1.0F - breath)), WHITE);
            }
        }
        pose.popPose();
        if (glow > 0.01F) {
            VertexConsumer out = buffers.getBuffer(RenderType.lightning());
            BakedModel model = Minecraft.getInstance().getModelManager().getModel(id);
            if (crystal) {
                light(out, pose, model, turn, HEART, look, HEART_LIGHT, glow * (0.42F + 0.14F * breath));
            }
            light(out, pose, model, turn, PURE_WHITE, look, FuelWave.middle(FuelWave.phase(now, over), look.foot(), look.top()), glow * (over ? 0.95F : 0.8F));
        }
        pose.popPose();
    }

    /**
     * How strong a light is on the fuel, at a height and a way from the upright line through its middle, in model pixels. The heart
     * is brightest halfway up and near the middle; the wave is brightest at {@code wave}.
     */
    private static float strength(CrystalLook look, float wave, float height, float away) {
        if (wave != HEART_LIGHT) {
            return FuelWave.light(height, wave);
        }
        float up = Math.abs(height - look.foot() - look.tall() * 0.5F) / (look.tall() * 0.45F);
        float wide = look.half() * 1.2F;
        return up >= 1.0F || away >= wide ? 0.0F : (1.0F - up * up) * (1.0F - away / wide);
    }

    /**
     * Light laid on the faces of a model, a hair outside them: each face is cut in pieces along its height, so the light can be
     * strong at one height and gone at another. {@code pose} is where the model's own corner is; {@code turn} is how the model
     * is turned from there, and heights are counted after that turn.
     *
     * @param wave the height of the middle of the wave, or {@link #HEART_LIGHT} for the light of the heart
     */
    private static void light(VertexConsumer out, PoseStack pose, BakedModel model, Matrix4f turn, int rgb, CrystalLook look, float wave, float strength) {
        var at = pose.last();
        RandomSource random = RandomSource.create(42L);
        for (Direction side : SIDES) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(null, side, random, ModelData.EMPTY, null)) {
                int[] v = quad.getVertices();
                int step = v.length / 4;
                for (int i = 0; i < 4; i++) {
                    CORNER[i].set(Float.intBitsToFloat(v[i * step]), Float.intBitsToFloat(v[i * step + 1]), Float.intBitsToFloat(v[i * step + 2]));
                    turn.transformPosition(CORNER[i]);
                }
                CORNER[1].sub(CORNER[0], NORMAL);
                CORNER[3].sub(CORNER[0], EDGE);
                NORMAL.cross(EDGE);
                if (NORMAL.lengthSquared() < 1.0E-12F) {
                    continue;
                }
                NORMAL.normalize(WAVE_LIFT);
                // As much wider as it is lifted, so the lights of two faces meet at their edge.
                EDGE.normalize(WAVE_LIFT);
                CORNER[1].sub(CORNER[0], ALONG).normalize(WAVE_LIFT);
                CORNER[0].sub(ALONG).sub(EDGE);
                CORNER[1].add(ALONG).sub(EDGE);
                CORNER[2].add(ALONG).add(EDGE);
                CORNER[3].sub(ALONG).add(EDGE);
                int along = pieces(CORNER[1].y - CORNER[0].y);
                int across = pieces(CORNER[3].y - CORNER[0].y);
                for (int i = 0; i < along; i++) {
                    for (int j = 0; j < across; j++) {
                        float most = 0.0F;
                        for (int k = 0; k < 4; k++) {
                            Vector3f point = POINT[k];
                            place(point, CORNER, (float) (k == 1 || k == 2 ? i + 1 : i) / along, (float) (k >= 2 ? j + 1 : j) / across);
                            LIGHT[k] = strength * strength(look, wave, point.y * 16.0F, 16.0F * Mth.sqrt((point.x - 0.5F) * (point.x - 0.5F) + (point.z - 0.5F) * (point.z - 0.5F)));
                            most = Math.max(most, LIGHT[k]);
                        }
                        if (most < 0.01F) {
                            continue;
                        }
                        for (int k = 0; k < 4; k++) {
                            out.addVertex(at, POINT[k].x + NORMAL.x, POINT[k].y + NORMAL.y, POINT[k].z + NORMAL.z).setColor(argb(LIGHT[k], rgb));
                        }
                    }
                }
            }
        }
    }

    private static int pieces(float rise) {
        return Mth.clamp(Mth.ceil(Math.abs(rise) * 16.0F / WAVE_PIECE), 1, 12);
    }

    /** A point on a face: {@code u} of the way from its first corner to its second, {@code w} of the way on to its fourth and third. */
    private static void place(Vector3f point, Vector3f[] corner, float u, float w) {
        float a = (1.0F - u) * (1.0F - w);
        float b = u * (1.0F - w);
        float c = u * w;
        float d = (1.0F - u) * w;
        point.set(a * corner[0].x + b * corner[1].x + c * corner[2].x + d * corner[3].x, a * corner[0].y + b * corner[1].y + c * corner[2].y + d * corner[3].y,
                a * corner[0].z + b * corner[1].z + c * corner[2].z + d * corner[3].z);
    }

    /**
     * The strips of a burning generator are drawn dimmer than they are, so the pulse stands out: a thin dark sheet over each. It
     * comes with {@code glow} and goes with it, so a still generator's strips are as bright as ever. {@code pose} is in the
     * middle of the block.
     */
    private static void dim(MultiBufferSource buffers, PoseStack pose, float glow) {
        int dark = argb(1.0F - StripPulse.strips(glow), 0x000000);
        VertexConsumer out = buffers.getBuffer(RenderType.debugQuads());
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(45.0F + arm * 90.0F));
            sheet(out, pose, POST_FACE, POST_STRIP + STRIP_LIFT, STRIP_HALF + STRIP_LIFT, StripPulse.BOTTOM, StripPulse.POST_TOP, dark, dark);
            sheet(out, pose, CLAW_FACE, CLAW_STRIP + STRIP_LIFT, STRIP_HALF + STRIP_LIFT, StripPulse.CLAW_BOTTOM, StripPulse.TOP, dark, dark);
            pose.popPose();
        }
        pose.popPose();
        // Before the light of the pulse, which lies just outside it.
        if (buffers instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(RenderType.debugQuads());
        }
    }

    /**
     * The pulse of light that runs up the cyan strips on the four arms, all four in step: up the strip on the lower post and on up
     * the strip on the claw, a long bright head with a soft light round it and a fading tail, and a flash at the gold tip as it
     * arrives there. It fades with {@code glow} when the fire goes out. {@code pose} is in the middle of the block.
     */
    private static void strips(VertexConsumer out, PoseStack pose, double now, float glow, boolean over, Camera camera) {
        float phase = StripPulse.phase(now, over);
        float head = StripPulse.head(phase);
        float strength = glow * StripPulse.strength(over);
        float flash = strength * StripPulse.flash(phase);
        // The soft spot of light sits in the middle of the bright head.
        float middle = head - StripPulse.HEAD / 2.0F;
        float spot = strength * StripPulse.onStrip(middle);
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(45.0F + arm * 90.0F));
            strip(out, pose, POST_FACE, POST_STRIP, StripPulse.BOTTOM, StripPulse.POST_TOP, head, strength, over);
            strip(out, pose, CLAW_FACE, CLAW_STRIP, StripPulse.CLAW_BOTTOM, StripPulse.TOP, head, strength, over);
            if (spot > 0.01F) {
                float face = (middle < StripPulse.CLAW_BOTTOM ? POST_STRIP : CLAW_STRIP) + 5.0F * STRIP_LIFT;
                dot(out, pose, face, middle, over ? 2.0F : 1.6F, argb(0.55F * spot, STRIP_GLOW), camera);
            }
            if (flash > 0.01F) {
                float size = (over ? 1.25F : 1.0F) * (0.7F + 0.5F * flash);
                // The gold tip itself lights up, with a soft light round it.
                box(out, pose, TIP_OUT - TIP_HALF_OUT, TIP_Y - TIP_HALF_Y, -TIP_HALF_WIDE, TIP_OUT + TIP_HALF_OUT, TIP_Y + TIP_HALF_Y, TIP_HALF_WIDE,
                        argb(0.9F * flash, STRIP_LIGHT));
                dot(out, pose, TIP_OUT, TIP_Y, 3.2F * size, argb(0.75F * flash, STRIP_GLOW), camera);
            }
            pose.popPose();
        }
        pose.popPose();
    }

    /**
     * The light of the pulse on one strip, which lies over +x and stands from {@code low} to {@code high}: on its outer face and on
     * its two narrow sides, from the arm's face at {@code inner} out to its own at {@code outer}, and a wider soft light over the
     * arm's face to both sides of it.
     */
    private static void strip(VertexConsumer out, PoseStack pose, float inner, float outer, float low, float high, float head, float strength, boolean over) {
        var at = pose.last();
        float x = outer + 2.0F * STRIP_LIFT;
        float z = STRIP_HALF + 2.0F * STRIP_LIFT;
        float wide = STRIP_GLOW_HALF;
        float soft = over ? 0.7F : 0.5F;
        float a = low;
        while (a < high) {
            float b = Math.min(a + STRIP_PIECE, high);
            // A piece ends wherever the pulse changes: at its front, at both ends of its head, and where its tail ends.
            b = cut(a, b, head - StripPulse.HEAD - StripPulse.TAIL);
            b = cut(a, b, head - StripPulse.HEAD);
            b = cut(a, b, head);
            b = cut(a, b, head + StripPulse.FRONT);
            float lightA = strength * StripPulse.brightness(a, head);
            float lightB = strength * StripPulse.brightness(b, head);
            if (lightA > 0.004F || lightB > 0.004F) {
                int ca = argb(lightA, STRIP_LIGHT);
                int cb = argb(lightB, STRIP_LIGHT);
                sheet(out, at, inner, x, z, a, b, ca, cb);
                int ga = argb(soft * lightA, STRIP_GLOW);
                int gb = argb(soft * lightB, STRIP_GLOW);
                int clear = STRIP_GLOW;
                float gx = inner + STRIP_LIFT;
                for (int side = -1; side <= 1; side += 2) {
                    out.addVertex(at, gx, a, side * z).setColor(ga);
                    out.addVertex(at, gx, b, side * z).setColor(gb);
                    out.addVertex(at, gx, b, side * wide).setColor(clear);
                    out.addVertex(at, gx, a, side * wide).setColor(clear);
                    out.addVertex(at, gx, a, side * wide).setColor(clear);
                    out.addVertex(at, gx, b, side * wide).setColor(clear);
                    out.addVertex(at, gx, b, side * z).setColor(gb);
                    out.addVertex(at, gx, a, side * z).setColor(ga);
                }
            }
            a = b;
        }
    }

    /** Where a piece that starts at {@code a} ends: at {@code turn} if that comes before {@code b}. */
    private static float cut(float a, float b, float turn) {
        return turn > a + 1.0E-3F && turn < b ? turn : b;
    }

    /** The six faces of a box, a little outside the part they light, seen from outside. */
    private static void box(VertexConsumer out, PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1, int colour) {
        var at = pose.last();
        float l = 3.0F * STRIP_LIFT;
        x0 -= l;
        y0 -= l;
        z0 -= l;
        x1 += l;
        y1 += l;
        z1 += l;
        face(out, at, colour, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        face(out, at, colour, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        face(out, at, colour, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        face(out, at, colour, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        face(out, at, colour, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        face(out, at, colour, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
    }

    private static void face(VertexConsumer out, PoseStack.Pose at, int colour, float ax, float ay, float az, float bx, float by, float bz,
            float cx, float cy, float cz, float dx, float dy, float dz) {
        out.addVertex(at, ax, ay, az).setColor(colour);
        out.addVertex(at, bx, by, bz).setColor(colour);
        out.addVertex(at, cx, cy, cz).setColor(colour);
        out.addVertex(at, dx, dy, dz).setColor(colour);
    }

    private static void sheet(VertexConsumer out, PoseStack pose, float inner, float x, float z, float a, float b, int ca, int cb) {
        sheet(out, pose.last(), inner, x, z, a, b, ca, cb);
    }

    /** Three faces of a strip over +x, from height {@code a} to {@code b}: its outer face at {@code x} and its two narrow sides. */
    private static void sheet(VertexConsumer out, PoseStack.Pose at, float inner, float x, float z, float a, float b, int ca, int cb) {
        out.addVertex(at, x, a, -z).setColor(ca);
        out.addVertex(at, x, b, -z).setColor(cb);
        out.addVertex(at, x, b, z).setColor(cb);
        out.addVertex(at, x, a, z).setColor(ca);
        out.addVertex(at, inner, a, z).setColor(ca);
        out.addVertex(at, x, a, z).setColor(ca);
        out.addVertex(at, x, b, z).setColor(cb);
        out.addVertex(at, inner, b, z).setColor(cb);
        out.addVertex(at, inner, a, -z).setColor(ca);
        out.addVertex(at, inner, b, -z).setColor(cb);
        out.addVertex(at, x, b, -z).setColor(cb);
        out.addVertex(at, x, a, -z).setColor(ca);
    }

    /**
     * A thin laser from the gold tip of each claw down to the upper part of the fuel, wherever that is for this fuel: a bright core
     * in a soft glow that flickers, a pulse that runs down it, and a small bright spot where it lands. A shade lighter on a
     * Resonance Crystal. {@code pose} is in the middle of the block.
     */
    private static void lasers(VertexConsumer out, PoseStack pose, double now, float glow, boolean over, CrystalFuel.Kind kind, Camera camera) {
        CrystalLook look = CrystalLook.of(kind);
        float toY = look.laserY();
        float toOut = look.laserOut();
        int laser = kind == CrystalFuel.Kind.CRYSTAL ? LASER_CRYSTAL : LASER;
        int laserLight = kind == CrystalFuel.Kind.CRYSTAL ? LASER_LIGHT_CRYSTAL : LASER_LIGHT;
        float wide = over ? 1.4F : 1.0F;
        float every = over ? PULSE_EVERY_OVERDRIVE : PULSE_EVERY;
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        for (int claw = 0; claw < 4; claw++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(45.0F + claw * 90.0F));
            float flicker = 0.78F + 0.14F * Mth.sin((float) (now % 31.0) / 31.0F * Mth.TWO_PI + claw * 1.6F)
                    + 0.08F * Mth.sin((float) (now * (over ? 2.3 : 1.3)) + claw * 2.9F);
            float pulse = (float) ((now + claw * every / 4.0F) % every) / every * 1.6F;
            float strength = glow * Math.min(1.0F, (over ? 0.72F : 0.55F) * flicker + (pulse < 1.0F ? 0.15F : 0.0F));
            line(out, pose, toOut, 0.0F, 1.0F, toY, 0.07F * wide, argb(strength, laserLight), argb(strength * 0.85F, laserLight));
            line(out, pose, toOut, 0.0F, 1.0F, toY, 0.26F * wide, argb(strength * 0.55F, laser), argb(strength * 0.4F, laser));
            if (pulse < 1.0F) {
                float tail = Math.max(0.0F, pulse - 0.3F);
                float head = Math.min(1.0F, pulse + 0.08F);
                line(out, pose, toOut, tail, head, toY, 0.11F * wide, argb(0.0F, laser), argb(glow, PURE_WHITE));
                line(out, pose, toOut, tail, head, toY, 0.34F * wide, argb(0.0F, laser), argb(0.7F * glow, laser));
            }
            // Where it lands: brighter for a moment as a pulse arrives.
            float landed = pulse >= 1.0F ? Math.max(0.0F, 1.0F - (pulse - 1.0F) / 0.35F) : 0.0F;
            float spot = glow * Math.min(1.0F, (over ? 0.55F : 0.4F) * flicker + 0.6F * landed);
            dot(out, pose, toOut + 0.12F, toY, (0.5F + 0.5F * landed) * wide, argb(spot, laserLight), camera);
            dot(out, pose, toOut + 0.12F, toY, (1.0F + 0.6F * landed) * wide, argb(spot * 0.5F, laser), camera);
            dot(out, pose, LASER_FROM_OUT, LASER_FROM_Y, 0.42F * wide, argb(strength * 0.9F, laserLight), camera);
            pose.popPose();
        }
        pose.popPose();
    }

    /** Two crossed strips along a laser, from {@code a} to {@code b} of its length, seen from both sides. The laser lies over +x. */
    private static void line(VertexConsumer out, PoseStack pose, float toOut, float a, float b, float toY, float half, int from, int to) {
        float x0 = Mth.lerp(a, LASER_FROM_OUT, toOut);
        float y0 = Mth.lerp(a, LASER_FROM_Y, toY);
        float x1 = Mth.lerp(b, LASER_FROM_OUT, toOut);
        float y1 = Mth.lerp(b, LASER_FROM_Y, toY);
        float dx = toOut - LASER_FROM_OUT;
        float dy = toY - LASER_FROM_Y;
        float length = Mth.sqrt(dx * dx + dy * dy);
        float acrossX = -dy / length * half;
        float acrossY = dx / length * half;
        both(out, pose, x0, y0, -half, x0, y0, half, x1, y1, half, x1, y1, -half, from, to);
        both(out, pose, x0 - acrossX, y0 - acrossY, 0.0F, x0 + acrossX, y0 + acrossY, 0.0F, x1 + acrossX, y1 + acrossY, 0.0F, x1 - acrossX, y1 - acrossY, 0.0F, from, to);
    }

    private static void both(VertexConsumer out, PoseStack pose, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
            float dx, float dy, float dz, int from, int to) {
        var at = pose.last();
        out.addVertex(at, ax, ay, az).setColor(from);
        out.addVertex(at, bx, by, bz).setColor(from);
        out.addVertex(at, cx, cy, cz).setColor(to);
        out.addVertex(at, dx, dy, dz).setColor(to);
        out.addVertex(at, dx, dy, dz).setColor(to);
        out.addVertex(at, cx, cy, cz).setColor(to);
        out.addVertex(at, bx, by, bz).setColor(from);
        out.addVertex(at, ax, ay, az).setColor(from);
    }

    /** A soft round spot turned to the player, bright in the middle and gone at its edge. */
    private static void dot(VertexConsumer out, PoseStack pose, float x, float y, float size, int color, Camera camera) {
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        // The block is turned already, so take that turn out first.
        pose.mulPose(pose.last().pose().getNormalizedRotation(new org.joml.Quaternionf()).conjugate());
        pose.mulPose(camera.rotation());
        var at = pose.last();
        int clear = color & 0xFFFFFF;
        for (int i = 0; i < 8; i += 2) {
            float a = Mth.TWO_PI * i / 8;
            float b = a + Mth.TWO_PI / 8;
            float c = b + Mth.TWO_PI / 8;
            out.addVertex(at, 0.0F, 0.0F, 0.0F).setColor(color);
            out.addVertex(at, size * Mth.cos(a), size * Mth.sin(a), 0.0F).setColor(clear);
            out.addVertex(at, size * Mth.cos(b), size * Mth.sin(b), 0.0F).setColor(clear);
            out.addVertex(at, size * Mth.cos(c), size * Mth.sin(c), 0.0F).setColor(clear);
        }
        pose.popPose();
    }

    /** A soft light round the fuel, drawn as the fuel a little larger round its middle, which is {@code height} up. */
    private static void shell(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation id, float height, float size, float strength, int colour) {
        pose.pushPose();
        pose.translate(0.5F, height, 0.5F);
        pose.scale(size, 1.0F + (size - 1.0F) / 2.5F, size);
        pose.translate(-0.5F, -height, -0.5F);
        PartModels.renderGlow(pose, buffers, id, argb(strength, colour));
        pose.popPose();
    }

    /** The plasma: a ring with a square tube, lying flat round the crystal. A brighter wave runs along it. */
    private static void plasma(VertexConsumer out, PoseStack pose, float tube, float run, float strength) {
        var at = pose.last();
        for (int piece = 0; piece < PLASMA_PIECES; piece++) {
            float a0 = Mth.TWO_PI * piece / PLASMA_PIECES;
            float a1 = Mth.TWO_PI * (piece + 1) / PLASMA_PIECES;
            int c0 = argb(strength * (0.7F + 0.3F * Mth.sin(3.0F * a0 - run * 6.0F)), PLASMA);
            int c1 = argb(strength * (0.7F + 0.3F * Mth.sin(3.0F * a1 - run * 6.0F)), PLASMA);
            // The tube's four corners: inside, top, outside, bottom.
            for (int side = 0; side < 4; side++) {
                float r0 = PLASMA_RADIUS + (side == 0 ? -tube : side == 2 ? tube : 0.0F);
                float y0 = side == 1 ? tube : side == 3 ? -tube : 0.0F;
                int next = (side + 1) % 4;
                float r1 = PLASMA_RADIUS + (next == 0 ? -tube : next == 2 ? tube : 0.0F);
                float y1 = next == 1 ? tube : next == 3 ? -tube : 0.0F;
                out.addVertex(at, r0 * Mth.cos(a0), y0, r0 * Mth.sin(a0)).setColor(c0);
                out.addVertex(at, r1 * Mth.cos(a0), y1, r1 * Mth.sin(a0)).setColor(c0);
                out.addVertex(at, r1 * Mth.cos(a1), y1, r1 * Mth.sin(a1)).setColor(c1);
                out.addVertex(at, r0 * Mth.cos(a1), y0, r0 * Mth.sin(a1)).setColor(c1);
                out.addVertex(at, r0 * Mth.cos(a1), y0, r0 * Mth.sin(a1)).setColor(c1);
                out.addVertex(at, r1 * Mth.cos(a1), y1, r1 * Mth.sin(a1)).setColor(c1);
                out.addVertex(at, r1 * Mth.cos(a0), y1, r1 * Mth.sin(a0)).setColor(c0);
                out.addVertex(at, r0 * Mth.cos(a0), y0, r0 * Mth.sin(a0)).setColor(c0);
            }
        }
    }

    /** A soft, flat light round a ring, such as the plasma, clear at its inner and outer edge, seen from above and from below. */
    private static void halo(VertexConsumer out, PoseStack pose, float radius, float reach, float strength, int rgb) {
        var at = pose.last();
        int full = argb(strength, rgb);
        int clear = rgb;
        for (int piece = 0; piece < PLASMA_PIECES; piece++) {
            float a0 = Mth.TWO_PI * piece / PLASMA_PIECES;
            float a1 = Mth.TWO_PI * (piece + 1) / PLASMA_PIECES;
            for (int half = 0; half < 2; half++) {
                float edge = radius + (half == 0 ? -reach : reach);
                out.addVertex(at, radius * Mth.cos(a0), 0.0F, radius * Mth.sin(a0)).setColor(full);
                out.addVertex(at, edge * Mth.cos(a0), 0.0F, edge * Mth.sin(a0)).setColor(clear);
                out.addVertex(at, edge * Mth.cos(a1), 0.0F, edge * Mth.sin(a1)).setColor(clear);
                out.addVertex(at, radius * Mth.cos(a1), 0.0F, radius * Mth.sin(a1)).setColor(full);
                out.addVertex(at, radius * Mth.cos(a1), 0.0F, radius * Mth.sin(a1)).setColor(full);
                out.addVertex(at, edge * Mth.cos(a1), 0.0F, edge * Mth.sin(a1)).setColor(clear);
                out.addVertex(at, edge * Mth.cos(a0), 0.0F, edge * Mth.sin(a0)).setColor(clear);
                out.addVertex(at, radius * Mth.cos(a0), 0.0F, radius * Mth.sin(a0)).setColor(full);
            }
        }
    }

    /** A bar of light along +x, from near the crystal out to the plasma, as two crossed strips seen from both sides. */
    private static void bar(VertexConsumer out, PoseStack pose, float half, int colour) {
        var at = pose.last();
        float from = BAR_FROM;
        float to = BAR_TO;
        int clear = colour & 0xFFFFFF | (colour >>> 24) / 3 << 24;
        for (int turn = 0; turn < 2; turn++) {
            float dy = turn == 0 ? half : 0.0F;
            float dz = turn == 0 ? 0.0F : half;
            for (int side = 0; side < 2; side++) {
                float s = side == 0 ? 1.0F : -1.0F;
                out.addVertex(at, from, -dy * s, -dz * s).setColor(colour);
                out.addVertex(at, to, -dy * s, -dz * s).setColor(clear);
                out.addVertex(at, to, dy * s, dz * s).setColor(clear);
                out.addVertex(at, from, dy * s, dz * s).setColor(colour);
            }
        }
    }

    private static int argb(float alpha, int rgb) {
        return Math.round(255.0F * Mth.clamp(alpha, 0.0F, 1.0F)) << 24 | rgb;
    }

    /** It reaches a block above the one that holds it, and the wave from an Overdrive Core a little past its sides. */
    @Override
    public AABB getRenderBoundingBox(CrystalGeneratorBlockEntity generator) {
        return new AABB(generator.getBlockPos()).expandTowards(0.0, 1.0, 0.0).inflate(0.25, 0.0, 0.25);
    }
}
