package com.wrights.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;

import com.wrights.block.CrystalDisplay;
import com.wrights.block.CrystalGrowerBlockEntity;
import com.wrights.client.GrowerMotes.Body;

/**
 * The moving light on a Crystal Grower, all of it added on top of the model: the strips, the emitters and their beams, the
 * ring round the deck, the motes that build the crystal, and the glint and twinkles on it. Everything follows from the game time and takes no
 * memory. Sizes are in model pixels, with the middle of the block at 0, 0.
 */
final class GrowerLights {
    private static final int CYAN = 0x40CDE8;
    private static final int LIGHT_CYAN = 0xB8F6FF;
    private static final int VIOLET = 0xA050FF;
    private static final int LIGHT_VIOLET = 0xE0C4FF;
    private static final int GOLD = 0xFFC850;
    private static final int WHITE = 0xFFFFFF;

    /** The strip on the outside of an arm. */
    private static final float STRIP_LOW = 6.0F;
    private static final float STRIP_HIGH = 11.0F;
    private static final float STRIP_FACE = 7.47F;
    private static final float STRIP_LIGHT = 1.5F;
    /** Where a beam leaves its emitter. */
    static final float BEAM_Y = 12.1F;
    static final float BEAM_Z = 3.62F;
    /** The ring round the deck: its outer side, and the band seen from above. */
    private static final float RING_OUT = 5.23F;
    private static final float RING_IN = 4.8F;
    private static final float RING_LOW = 3.8F;
    private static final float RING_TOP = 4.17F;
    /** The crystal's body at each stage: how far its sides are from the middle, and where the body begins and ends. */
    private static final float[] HALF = {1.02F, 1.02F, 1.29F, 1.44F, 1.59F};
    private static final float[] BODY_LOW = {5.3F, 5.87F, 6.3F, 6.66F, 7.07F};
    private static final float[] BODY_HIGH = {6.2F, 7.18F, 8.59F, 9.74F, 11.07F};
    private static final float[] TOP = {6.95F, 8.24F, 10.42F, 12.2F, 14.28F};
    /** How much of the way to the next stage's size a crystal grows by itself. The rest comes with the new stage, so that can be seen. */
    private static final float SMOOTH = 0.45F;
    private static final float DONE_BREATH = 60.0F;
    /** Beyond this many blocks the glint, the twinkles and the motes are too small to see. */
    static final double FINE = 24.0;

    private GrowerLights() {
    }

    /** How much wider a crystal is than its model, that far from its stage to the next. */
    static float wider(int stage, float within) {
        return stage >= CrystalDisplay.FINISHED ? 1.0F : 1.0F + SMOOTH * within * (HALF[stage + 1] / HALF[stage] - 1.0F);
    }

    /** The same for how much taller it is, from the pad up. */
    static float taller(int stage, float within) {
        return stage >= CrystalDisplay.FINISHED ? 1.0F
                : 1.0F + SMOOTH * within * ((TOP[stage + 1] - CrystalGrowerBlockEntity.PAD) / (TOP[stage] - CrystalGrowerBlockEntity.PAD) - 1.0F);
    }

    static Body body(int stage, float within) {
        float tall = taller(stage, within);
        return new Body(HALF[stage] * wider(stage, within), up(BODY_LOW[stage], tall), up(BODY_HIGH[stage], tall), up(TOP[stage], tall));
    }

    private static float up(float y, float tall) {
        return CrystalGrowerBlockEntity.PAD + (y - CrystalGrowerBlockEntity.PAD) * tall;
    }

    /**
     * @param work how strong the lights of a growing crystal are
     * @param done how strong the lights of a finished one are
     * @param flash the glow of a new stage, up to 1 and then down to 0
     * @param motes show every so many of the motes, 0 for none
     */
    static void machine(double now, int stage, Body body, float work, float done, float flash, int motes, Camera camera, PoseStack pose, MultiBufferSource buffers) {
        if (work <= 0.0F && done <= 0.0F) {
            return;
        }
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());
        pose.pushPose();
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        float breath = done * (0.25F + 0.75F * GrowerTiming.breath(now, DONE_BREATH));
        ring(out, pose, 0.75F * work * GrowerTiming.ring(now), LIGHT_CYAN);
        ring(out, pose, 0.6F * breath, VIOLET);
        for (int arm = 0; arm < GrowerTiming.ARMS; arm++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(45.0F + arm * 90.0F));
            float phase = GrowerTiming.phase(now, arm);
            if (breath > 0.0F) {
                face(out, pose, 0.3F, STRIP_LOW, STRIP_HIGH, argb(0.75F * breath, VIOLET), argb(0.75F * breath, VIOLET));
                face(out, pose, 0.12F, STRIP_LOW + 0.25F, STRIP_HIGH - 0.25F, argb(0.8F * breath, LIGHT_VIOLET), argb(0.8F * breath, LIGHT_VIOLET));
            }
            if (work > 0.0F) {
                strip(out, pose, GrowerTiming.strip(phase), work);
                float lit = work * GrowerTiming.emitter(phase);
                if (lit > 0.0F) {
                    box(out, pose, 0.0F, 12.1F, 4.3F, 0.68F, 0.63F, 0.73F, argb(0.55F * lit, GOLD));
                }
                if (stage < CrystalDisplay.FINISHED) {
                    beam(out, pose, now, phase, body, arm, work, flash);
                    fresh(out, pose, body, work * GrowerTiming.fresh(phase));
                }
            }
            pose.popPose();
        }
        if (motes > 0 && work > 0.0F && stage < CrystalDisplay.FINISHED) {
            for (int mote = 0; mote < GrowerMotes.COUNT; mote += motes) {
                mote(out, pose, GrowerMotes.at(now, mote, body), work, camera);
            }
        }
        pose.popPose();
    }

    /** A small soft light on its way in, and a short star where it landed. */
    private static void mote(VertexConsumer out, PoseStack pose, GrowerMotes.Mote mote, float work, Camera camera) {
        pose.pushPose();
        pose.translate(mote.x(), mote.y(), mote.z());
        faceCamera(pose, camera);
        if (mote.shine() > 0.0F) {
            spot(out, pose, 0.0F, 0.0F, 0.85F, argb(0.8F * work * mote.shine(), VIOLET));
            spot(out, pose, 0.0F, 0.01F, 0.38F, argb(work * mote.shine(), LIGHT_VIOLET));
        }
        if (mote.glint() > 0.0F) {
            pose.translate(0.0F, 0.0F, 0.3F);
            star(out, pose, 1.2F * mote.glint(), argb(work * mote.glint(), LIGHT_VIOLET));
        }
        pose.popPose();
    }

    /** The side of the crystal that a pulse just built: brightest where the beam arrives, and soft up and down from there. */
    private static void fresh(VertexConsumer out, PoseStack pose, Body body, float strength) {
        if (strength <= 0.01F) {
            return;
        }
        int bright = argb(0.7F * strength, LIGHT_VIOLET);
        int clear = argb(0.0F, VIOLET);
        float half = body.half();
        float z = half + 0.03F;
        float y = body.hit();
        var at = pose.last();
        out.addVertex(at, -half, body.low(), z).setColor(clear);
        out.addVertex(at, half, body.low(), z).setColor(clear);
        out.addVertex(at, half, y, z).setColor(bright);
        out.addVertex(at, -half, y, z).setColor(bright);
        out.addVertex(at, -half, y, z).setColor(bright);
        out.addVertex(at, half, y, z).setColor(bright);
        out.addVertex(at, half, body.high(), z).setColor(clear);
        out.addVertex(at, -half, body.high(), z).setColor(clear);
    }

    /** The light on its way up: brightest in the middle, with a soft glow beside the strip. */
    private static void strip(VertexConsumer out, PoseStack pose, float up, float work) {
        if (up < 0.0F) {
            return;
        }
        float middle = Mth.lerp(up, STRIP_LOW, STRIP_HIGH);
        float low = Math.max(STRIP_LOW, middle - STRIP_LIGHT);
        float high = Math.min(STRIP_HIGH, middle + STRIP_LIGHT * 0.5F);
        face(out, pose, 0.27F, low, middle, argb(0.0F, CYAN), argb(work, LIGHT_CYAN));
        face(out, pose, 0.27F, middle, high, argb(work, LIGHT_CYAN), argb(0.0F, CYAN));
        face(out, pose, 0.6F, low, middle, argb(0.0F, CYAN), argb(0.35F * work, CYAN));
        face(out, pose, 0.6F, middle, high, argb(0.35F * work, CYAN), argb(0.0F, CYAN));
    }

    /** A patch on the outside of the strip. */
    private static void face(VertexConsumer out, PoseStack pose, float half, float low, float high, int lowColor, int highColor) {
        var at = pose.last();
        out.addVertex(at, -half, low, STRIP_FACE).setColor(lowColor);
        out.addVertex(at, half, low, STRIP_FACE).setColor(lowColor);
        out.addVertex(at, half, high, STRIP_FACE).setColor(highColor);
        out.addVertex(at, -half, high, STRIP_FACE).setColor(highColor);
    }

    private static void ring(VertexConsumer out, PoseStack pose, float strength, int rgb) {
        if (strength <= 0.01F) {
            return;
        }
        int color = argb(strength, rgb);
        var at = pose.last();
        // The corners of an eight-sided ring are a little further out than its sides.
        float outer = RING_OUT / Mth.cos(Mth.PI / 8);
        float inner = RING_IN / Mth.cos(Mth.PI / 8);
        for (int i = 0; i < 8; i++) {
            float a = Mth.TWO_PI * (i + 0.5F) / 8;
            float b = Mth.TWO_PI * (i + 1.5F) / 8;
            float ax = Mth.sin(a);
            float az = Mth.cos(a);
            float bx = Mth.sin(b);
            float bz = Mth.cos(b);
            out.addVertex(at, ax * outer, RING_LOW, az * outer).setColor(color);
            out.addVertex(at, bx * outer, RING_LOW, bz * outer).setColor(color);
            out.addVertex(at, bx * outer, RING_TOP, bz * outer).setColor(color);
            out.addVertex(at, ax * outer, RING_TOP, az * outer).setColor(color);
            out.addVertex(at, ax * outer, RING_TOP, az * outer).setColor(color);
            out.addVertex(at, bx * outer, RING_TOP, bz * outer).setColor(color);
            out.addVertex(at, bx * inner, RING_TOP, bz * inner).setColor(color);
            out.addVertex(at, ax * inner, RING_TOP, az * inner).setColor(color);
        }
    }

    /** From the emitter down to the crystal's side, however big it is by now: a bright core in a soft glow, and the pulse. */
    private static void beam(VertexConsumer out, PoseStack pose, double now, float phase, Body body, int arm, float work, float flash) {
        float toY = body.hit();
        float toZ = body.half() + 0.05F;
        float breath = 0.75F + 0.25F * Mth.sin((float) (now % 31.0) / 31.0F * Mth.TWO_PI + arm * 1.6F);
        float shot = GrowerTiming.pulse(phase) >= 0.0F ? 1.0F : 0.0F;
        float strength = work * Math.min(1.0F, (0.38F + 0.2F * shot) * breath + 0.4F * flash);
        line(out, pose, 0.0F, 1.0F, toY, toZ, 0.05F, argb(strength, LIGHT_VIOLET), argb(strength * 0.8F, LIGHT_VIOLET));
        line(out, pose, 0.0F, 1.0F, toY, toZ, 0.2F, argb(strength * 0.55F, VIOLET), argb(strength * 0.4F, VIOLET));
        float pulse = GrowerTiming.pulse(phase);
        if (pulse >= 0.0F) {
            float tail = Math.max(0.0F, pulse - 0.3F);
            float head = Math.min(1.0F, pulse + 0.08F);
            line(out, pose, tail, head, toY, toZ, 0.11F, argb(0.0F, VIOLET), argb(work, WHITE));
            line(out, pose, tail, head, toY, toZ, 0.34F, argb(0.0F, VIOLET), argb(0.7F * work, VIOLET));
        }
        float hit = GrowerTiming.hit(phase);
        float flicker = 0.18F + 0.06F * Mth.sin((float) (now % 7.0) / 7.0F * Mth.TWO_PI + arm * 2.0F);
        float glow = work * Math.min(1.0F, flicker + 0.75F * hit + 0.4F * flash);
        spot(out, pose, toY, toZ + 0.06F, 0.45F + 0.6F * hit, argb(glow, LIGHT_VIOLET));
    }

    /** Two crossed strips along the beam, from {@code a} to {@code b} of its length, seen from both sides. */
    private static void line(VertexConsumer out, PoseStack pose, float a, float b, float toY, float toZ, float half, int from, int to) {
        float y0 = Mth.lerp(a, BEAM_Y, toY);
        float z0 = Mth.lerp(a, BEAM_Z, toZ);
        float y1 = Mth.lerp(b, BEAM_Y, toY);
        float z1 = Mth.lerp(b, BEAM_Z, toZ);
        float dy = toY - BEAM_Y;
        float dz = toZ - BEAM_Z;
        float length = Mth.sqrt(dy * dy + dz * dz);
        float acrossY = -dz / length * half;
        float acrossZ = dy / length * half;
        both(out, pose, -half, y0, z0, half, y0, z0, half, y1, z1, -half, y1, z1, from, to);
        both(out, pose, 0.0F, y0 - acrossY, z0 - acrossZ, 0.0F, y0 + acrossY, z0 + acrossZ, 0.0F, y1 + acrossY, z1 + acrossZ, 0.0F, y1 - acrossY, z1 - acrossZ, from, to);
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

    /** A soft round spot on the crystal's side, bright in the middle and gone at its edge. */
    private static void spot(VertexConsumer out, PoseStack pose, float y, float z, float size, int color) {
        var at = pose.last();
        int clear = color & 0xFFFFFF;
        for (int i = 0; i < 8; i += 2) {
            float a = Mth.TWO_PI * i / 8;
            float b = a + Mth.TWO_PI / 8;
            float c = b + Mth.TWO_PI / 8;
            out.addVertex(at, 0.0F, y, z).setColor(color);
            out.addVertex(at, size * Mth.cos(a), y + size * Mth.sin(a), z).setColor(clear);
            out.addVertex(at, size * Mth.cos(b), y + size * Mth.sin(b), z).setColor(clear);
            out.addVertex(at, size * Mth.cos(c), y + size * Mth.sin(c), z).setColor(clear);
        }
    }

    private static void box(VertexConsumer out, PoseStack pose, float x, float y, float z, float w, float h, float d, int color) {
        float x0 = x - w, x1 = x + w, y0 = y - h, y1 = y + h, z0 = z - d, z1 = z + d;
        var at = pose.last();
        float[][] corners = {{x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1}, {x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0}, {x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1},
                {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0}, {x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0}, {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1}};
        for (float[] c : corners) {
            for (int i = 0; i < 12; i += 3) {
                out.addVertex(at, c[i], c[i + 1], c[i + 2]).setColor(color);
            }
        }
    }

    // ------------------------------------------------------------------ the crystal itself

    /** A narrow glint that slides up over the crystal now and then, and small stars at its edges. More of both the bigger it is. */
    static void crystal(double now, int stage, Body body, long seed, Camera camera, PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());
        pose.pushPose();
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        boolean finished = stage == CrystalDisplay.FINISHED;
        float every = finished ? 70.0F : 110.0F - 10.0F * stage;
        float slide = (float) ((now + (seed & 63)) % every) / 34.0F;
        if (slide < 1.0F) {
            glint(out, pose, body, slide, finished ? 0.85F : 0.4F + 0.1F * stage);
        }
        int stars = finished ? 6 : 1 + stage;
        for (int star = 0; star < stars; star++) {
            twinkle(out, pose, now, stage, body, seed, star, finished ? 1.0F : 0.75F, camera);
        }
        pose.popPose();
    }

    private static void glint(VertexConsumer out, PoseStack pose, Body body, float slide, float strength) {
        float half = body.half() + 0.04F;
        float low = body.low() + 0.3F;
        float room = Math.max(0.1F, body.high() - body.low() - 0.6F);
        float y = low + room * slide;
        float tall = Math.min(0.45F, room / 3.0F);
        int bright = argb(strength * Mth.sin(slide * Mth.PI), WHITE);
        int clear = bright & 0xFFFFFF;
        for (int side = 0; side < 4; side++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(45.0F + side * 90.0F));
            var at = pose.last();
            // Slanting, and joined at the corners: up on one side and down on the next.
            float a = side % 2 == 0 ? -0.25F : 0.25F;
            float low0 = Math.max(body.low(), y + a - tall);
            float low1 = Math.max(body.low(), y - a - tall);
            float high0 = Math.min(body.high(), y + a + tall);
            float high1 = Math.min(body.high(), y - a + tall);
            out.addVertex(at, -half, low0, half).setColor(clear);
            out.addVertex(at, half, low1, half).setColor(clear);
            out.addVertex(at, half, y - a, half).setColor(bright);
            out.addVertex(at, -half, y + a, half).setColor(bright);
            out.addVertex(at, -half, y + a, half).setColor(bright);
            out.addVertex(at, half, y - a, half).setColor(bright);
            out.addVertex(at, half, high1, half).setColor(clear);
            out.addVertex(at, -half, high0, half).setColor(clear);
            pose.popPose();
        }
    }

    /** A small star turned to the player. Each time round it lights up at another edge. */
    private static void twinkle(VertexConsumer out, PoseStack pose, double now, int stage, Body body, long seed, int star, float strength, Camera camera) {
        double period = 34.0 + star * 7.0;
        double turn = now / period + star * 0.37;
        float t = (float) (turn - Math.floor(turn)) * 1.8F;
        if (t >= 1.0F) {
            return;
        }
        long dice = Mth.getSeed((int) Math.floor(turn), star, (int) seed);
        float angle = 45.0F + 90.0F * (dice & 3) + (dice >> 2 & 1) * 45.0F;
        float up = (dice >> 4 & 15) / 15.0F;
        float y = Mth.lerp(up, body.low(), body.top() - 0.2F);
        float narrow = y <= body.high() ? 1.0F : 1.0F - 0.75F * (y - body.high()) / (body.top() - body.high());
        float r = body.half() * 1.2F * narrow + 0.1F;
        float grow = Mth.sin(t * Mth.PI);
        float size = (0.55F + 0.12F * stage) * grow;
        int bright = argb(strength * grow, WHITE);
        pose.pushPose();
        pose.translate(r * Mth.sin(angle * Mth.DEG_TO_RAD), y, r * Mth.cos(angle * Mth.DEG_TO_RAD));
        faceCamera(pose, camera);
        pose.translate(0.0F, 0.0F, 0.3F);
        pose.mulPose(Axis.ZP.rotationDegrees(20.0F * t));
        star(out, pose, size, bright);
        pose.popPose();
    }

    private static void faceCamera(PoseStack pose, Camera camera) {
        // The block is turned already, so take that turn out first.
        pose.mulPose(pose.last().pose().getNormalizedRotation(new org.joml.Quaternionf()).conjugate());
        pose.mulPose(camera.rotation());
    }

    /** Four thin rays, bright in the middle. It turns the pose. */
    private static void star(VertexConsumer out, PoseStack pose, float size, int bright) {
        for (int ray = 0; ray < 2; ray++) {
            pose.mulPose(Axis.ZP.rotationDegrees(90.0F));
            float thin = size * 0.13F;
            int clear = bright & 0xFFFFFF;
            both(out, pose, 0.0F, -thin, 0.0F, 0.0F, thin, 0.0F, size, 0.0F, 0.0F, size, 0.0F, 0.0F, bright, clear);
            both(out, pose, 0.0F, -thin, 0.0F, 0.0F, thin, 0.0F, -size, 0.0F, 0.0F, -size, 0.0F, 0.0F, bright, clear);
        }
    }

    private static int argb(float alpha, int rgb) {
        return Mth.clamp(Math.round(alpha * 255.0F), 0, 255) << 24 | rgb;
    }
}
