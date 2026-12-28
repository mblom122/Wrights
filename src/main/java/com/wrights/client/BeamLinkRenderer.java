package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamMode;
import com.wrights.power.BeamPath;
import com.wrights.power.PowerJoint;

/**
 * What moves and shines on a Beam Link: its four arms, which lean in on a Send link and stand out on a Receive link and fold from one
 * to the other when it changes, the soft glow round its crystal, and a beam to each link it sends to, also from a Receive link that
 * sends on. A beam is always seen. While power goes through it, it is a bright bar in a wider, clear one, both pulsing, and small white blocks
 * run along it the way the power goes. While nothing does, it is only a thin, dim line, and much smaller and dimmer blocks, further apart,
 * creep along it the way the power would go. It goes through the middle of each
 * block on its way, with square turns when the two links are not in line. While a Send link sends, small blocks of light run up its
 * arms and into its crystal, and become the beam.
 */
public class BeamLinkRenderer implements BlockEntityRenderer<BeamLinkBlockEntity> {
    private static final int CORE = 0x8FF6FF;
    private static final int SHELL = 0x5EE9FB;
    private static final int WHITE = 0xFFFFFF;
    /** The glow round the crystal, which is blue on both kinds. */
    private static final int CRYSTAL = 0x5EE9FB;
    /** Half the width of the bright bar, of the clear one round it, and of a beam with no power in it, in blocks. */
    private static final float CORE_HALF = 0.025F;
    private static final float SHELL_HALF = 0.08F;
    private static final float IDLE_HALF = 0.006F;
    private static final float IDLE_LINE = 0.45F;
    /** The same as for the white blocks below, for a beam with no power in it. They are drawn only this near the player, in blocks. */
    private static final float IDLE_BLOCK_LONG = 0.045F;
    private static final float IDLE_BLOCK_HALF = 0.018F;
    private static final float IDLE_BLOCKS_APART = 1.5F;
    private static final float IDLE_BLOCK_SPEED = 0.03F;
    private static final float IDLE_BLOCK_LIGHT = 0.7F;
    private static final float IDLE_BLOCKS_SEEN = 48.0F;
    /** How much of its width a beam gains and loses in a pulse, and how many ticks a pulse lasts. */
    private static final float PULSE_WIDTH = 0.22F;
    private static final float PULSE_TICKS = 24.0F;
    /** The white blocks: half as long and half as wide, how far apart, and how far one runs in a tick. */
    private static final float BLOCK_LONG = 0.06F;
    private static final float BLOCK_HALF = 0.045F;
    private static final float BLOCKS_APART = 0.6F;
    private static final float BLOCK_SPEED = 0.08F;
    /** The glow round a crystal: how far out it goes, in blocks, how strong it is with power, and from how far away it is drawn. */
    private static final float GLOW = 4.5F / 16.0F;
    private static final float GLOW_STRONG = 0.6F;
    private static final double GLOW_SEEN = 64.0;
    private static final int GLOW_SIDES = 16;
    /** The light round a crystal that sends, in sixteenths of a block from the middle of the foot. A speck is on its way for as long as a pulse. */
    private static final int ON_AN_ARM = 3;
    private static final int TAIL = 4;
    private static final float TAIL_STEP = 0.05F;
    /** The part of its way a speck is on the arm. The rest is from the arm's end into the crystal. */
    private static final float ON_ARM = 0.65F;
    private static final int RINGS = 2;
    private static final int RING_SIDES = 16;
    private static final float RING_HALF = 0.14F;
    /** The middle of the crystal, and its size before it is made half as high again. */
    private static final float CRYSTAL_UP = 7.1F;
    private static final float CRYSTAL_SIZE = 1.25F;
    /** How far an arm leans out on a Receive link and in on a Send link, in radians, and where its hinge is, from the middle of the foot. */
    private static final float LEAN_OUT = 0.5F;
    private static final float LEAN_IN = 0.36F;
    private static final float ARM_OUT = 1.95F / 16.0F;
    private static final float ARM_UP = 3.85F / 16.0F;

    /** From one link to another, and which way each of them faces: that is all the turns of a beam depend on. They are kept for the next picture. */
    private record Way(BlockPos way, Direction from, Direction to) {
    }

    private static final Map<Way, List<int[]>> PATHS = new HashMap<>();
    private static final int PATHS_KEPT = 4096;

    public BeamLinkRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BeamLinkBlockEntity link, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = link.getLevel();
        if (level == null) {
            return;
        }
        BlockPos pos = link.getBlockPos();
        double now = level.getGameTime() + (double) partialTick;
        // How far it is sunk into the block it sits on. The way of a beam does not change: it begins and ends that much deeper.
        float sink = sink(level, pos, link.facing());
        pose.pushPose();
        pose.translate(-link.facing().getStepX() * sink, -link.facing().getStepY() * sink, -link.facing().getStepZ() * sink);
        arms(link, pose, buffers, light, now);
        pose.popPose();
        // Kept small, so that it does not grow coarse in a world that is years old.
        float time = level.getGameTime() % 24000L + partialTick;
        float pulse = 0.5F + 0.5F * Mth.sin(time * Mth.TWO_PI / PULSE_TICKS);
        for (BlockPos target : link.targets()) {
            BlockState there = level.getBlockState(target);
            Direction facing = there.getBlock() instanceof BeamLinkBlock ? there.getValue(BeamLinkBlock.FACING) : Direction.UP;
            BlockPos way = target.subtract(pos);
            List<int[]> path = path(way, link.facing(), facing);
            List<Leg> ends = new ArrayList<>(2);
            end(ends, new BlockPos(0, 0, 0), link.facing(), sink);
            end(ends, way, facing, sink(level, target, facing));
            if (link.live(target)) {
                beam(buffers, pose, path, ends, pulse, time);
            } else {
                atRest(buffers, pose, path, ends, time, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(pos.getX(), pos.getY(), pos.getZ()).toVector3f());
            }
        }
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (eye.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < GLOW_SEEN * GLOW_SEEN) {
            boolean on = link.getBlockState().getValue(BeamLinkBlock.ACTIVE);
            pose.pushPose();
            pose.translate(-link.facing().getStepX() * sink, -link.facing().getStepY() * sink, -link.facing().getStepZ() * sink);
            // Not while its arms still fold in: there is nothing for the light to run on.
            // Nor while all that comes goes into its own block.
            if (on && link.sendsNow() && link.mode() == BeamMode.SEND && link.fold(now) >= 1.0F) {
                gather(link.facing(), pose, buffers, time, pulse);
            }
            float strong = GLOW_STRONG * (on ? 0.75F + 0.25F * pulse : 0.5F);
            glow(buffers.getBuffer(BeamLight.GLOW), pose, tip(link.facing()), CRYSTAL, strong);
            pose.popPose();
        }
    }

    private static List<int[]> path(BlockPos way, Direction from, Direction to) {
        if (PATHS.size() > PATHS_KEPT) {
            PATHS.clear();
        }
        return PATHS.computeIfAbsent(new Way(way, from, to), key -> BeamPath.corners(new int[] {way.getX(), way.getY(), way.getZ()}, steps(from), steps(to)));
    }

    /** How far a link is sunk into its block, in blocks. */
    private static float sink(Level level, BlockPos pos, Direction facing) {
        return PowerJoint.at(level, pos, facing.getOpposite()).sink() / 16.0F;
    }

    /** The piece of beam from the middle of a link's block down to its crystal, when the link is sunk. */
    private static void end(List<Leg> ends, BlockPos at, Direction facing, float sink) {
        if (sink > 0.0F) {
            Vector3f middle = new Vector3f(at.getX() + 0.5F, at.getY() + 0.5F, at.getZ() + 0.5F);
            ends.add(Leg.between(new Vector3f(facing.step()).mul(-sink).add(middle), middle));
        }
    }

    /** Where a link's tip is in its block. */
    private static Vector3f tip(Direction facing) {
        float out = BeamLinkBlock.TIP - 0.5F;
        return new Vector3f(0.5F + facing.getStepX() * out, 0.5F + facing.getStepY() * out, 0.5F + facing.getStepZ() * out);
    }

    private static int[] steps(Direction facing) {
        return new int[] {facing.getStepX(), facing.getStepY(), facing.getStepZ()};
    }

    private static void arms(BeamLinkBlockEntity link, PoseStack pose, MultiBufferSource buffers, int light, double now) {
        float lean = Mth.lerp(link.fold(now), -LEAN_OUT, LEAN_IN);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(link.facing().getRotation());
        pose.translate(0.0F, -0.5F, 0.0F);
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(90.0F * arm));
            pose.translate(ARM_OUT, ARM_UP, 0.0F);
            pose.mulPose(Axis.ZP.rotation(lean));
            // The part is modelled in its place in the block.
            pose.translate(-0.5F - ARM_OUT, -ARM_UP, -0.5F);
            PartModels.renderAsBlock(pose, buffers, PartModels.BEAM_LINK_ARM, light);
            pose.popPose();
        }
        pose.popPose();
    }

    /**
     * A beam with no power in it: a thin line, and small dim blocks that creep along it the way the power would go. The line is one bar
     * for each leg, and blocks far from the player's {@code eye} are left out, so a long beam costs no more than a short one.
     */
    private static void atRest(MultiBufferSource buffers, PoseStack pose, List<int[]> path, List<Leg> ends, float time, Vector3f eye) {
        PoseStack.Pose at = pose.last();
        VertexConsumer out = buffers.getBuffer(BeamLight.BODY);
        line(out, at, path, IDLE_HALF, argb(CORE, IDLE_LINE));
        ends.forEach(end -> bar(out, at, end, 0.0F, end.length, IDLE_HALF, argb(CORE, IDLE_LINE), false, false));
        float first = time * IDLE_BLOCK_SPEED % IDLE_BLOCKS_APART;
        float gone = 0.0F;
        for (int i = 1; i < path.size(); i++) {
            Leg leg = Leg.of(path.get(i - 1), path.get(i));
            Vector3f there = new Vector3f(eye).sub(leg.from);
            float beside = there.dot(leg.along);
            float away = there.lengthSquared() - beside * beside;
            float near = away < IDLE_BLOCKS_SEEN * IDLE_BLOCKS_SEEN ? Mth.sqrt(IDLE_BLOCKS_SEEN * IDLE_BLOCKS_SEEN - away) : 0.0F;
            float from = Math.max(0.0F, beside - near);
            float to = Math.min(leg.length, beside + near);
            for (float middle = first + Mth.ceil((gone + from - first) / IDLE_BLOCKS_APART) * IDLE_BLOCKS_APART - gone; near > 0.0F && middle < to; middle += IDLE_BLOCKS_APART) {
                bar(out, at, leg, Math.max(0.0F, middle - IDLE_BLOCK_LONG), Math.min(leg.length, middle + IDLE_BLOCK_LONG), IDLE_BLOCK_HALF, argb(CORE, IDLE_BLOCK_LIGHT), true, true);
            }
            gone += leg.length;
        }
    }

    /** One beam, from the middle of the link's block that gives to the middle of the other's. The clear bar is drawn last, over what is inside it. */
    private static void beam(MultiBufferSource buffers, PoseStack pose, List<int[]> path, List<Leg> ends, float pulse, float time) {
        PoseStack.Pose at = pose.last();
        VertexConsumer out = buffers.getBuffer(BeamLight.BODY);
        float wide = 1.0F + PULSE_WIDTH * (2.0F * pulse - 1.0F);
        line(out, at, path, CORE_HALF * wide, argb(CORE, 0.85F));
        ends.forEach(end -> bar(out, at, end, 0.0F, end.length, CORE_HALF * wide, argb(CORE, 0.85F), false, false));
        float first = time * BLOCK_SPEED % BLOCKS_APART;
        float gone = 0.0F;
        for (int i = 1; i < path.size(); i++) {
            Leg leg = Leg.of(path.get(i - 1), path.get(i));
            // The blocks keep their distance round a turn. One that is in the turn is seen in part on both sides of it.
            float middle = first + Mth.ceil((gone - BLOCK_LONG - first) / BLOCKS_APART) * BLOCKS_APART - gone;
            for (; middle - BLOCK_LONG < leg.length; middle += BLOCKS_APART) {
                float start = Math.max(0.0F, middle - BLOCK_LONG);
                float end = Math.min(leg.length, middle + BLOCK_LONG);
                if (end > start && middle + gone >= 0.0F) {
                    bar(out, at, leg, start, end, BLOCK_HALF, argb(WHITE, 1.0F), true, true);
                }
            }
            gone += leg.length;
        }
        VertexConsumer clear = buffers.getBuffer(BeamLight.SHELL);
        line(clear, at, path, SHELL_HALF * wide, argb(SHELL, 0.18F + 0.14F * pulse));
        ends.forEach(end -> bar(clear, at, end, 0.0F, end.length, SHELL_HALF * wide, argb(SHELL, 0.18F + 0.14F * pulse), false, false));
    }

    /** A bar along the whole path. Each leg fills the turn at its end, and the next one starts where that stops, so none is drawn twice. */
    private static void line(VertexConsumer out, PoseStack.Pose at, List<int[]> path, float half, int colour) {
        int last = path.size() - 1;
        for (int i = 1; i <= last; i++) {
            Leg leg = Leg.of(path.get(i - 1), path.get(i));
            bar(out, at, leg, i == 1 ? 0.0F : half, i == last ? leg.length : leg.length + half, half, colour, false, i != last);
        }
    }

    /** A straight part of a beam: where it starts, which way it goes, two directions across it, and how long it is. */
    private record Leg(Vector3f from, Vector3f along, Vector3f side, Vector3f up, float length) {
        static Leg of(int[] a, int[] b) {
            return between(new Vector3f(a[0] + 0.5F, a[1] + 0.5F, a[2] + 0.5F), new Vector3f(b[0] + 0.5F, b[1] + 0.5F, b[2] + 0.5F));
        }

        static Leg between(Vector3f a, Vector3f b) {
            Vector3f along = new Vector3f(b).sub(a);
            float length = along.length();
            along.div(length);
            Vector3f across = Math.abs(along.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
            Vector3f side = new Vector3f(along).cross(across).normalize();
            Vector3f up = new Vector3f(side).cross(along).normalize();
            return new Leg(a, along, side, up, length);
        }
    }

    private static int argb(int rgb, float alpha) {
        return Math.round(255.0F * alpha) << 24 | rgb;
    }

    /** A square bar round a leg's middle line, from {@code start} to {@code end} blocks along it, open or closed at each end. */
    private static void bar(VertexConsumer out, PoseStack.Pose at, Leg leg, float start, float end, float half, int colour, boolean startCap, boolean endCap) {
        Vector3f[] near = corners(leg, start, half);
        Vector3f[] far = corners(leg, end, half);
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            quad(out, at, colour, near[i], far[i], far[next], near[next]);
        }
        if (startCap) {
            quad(out, at, colour, near[0], near[1], near[2], near[3]);
        }
        if (endCap) {
            quad(out, at, colour, far[3], far[2], far[1], far[0]);
        }
    }

    private static Vector3f[] corners(Leg leg, float distance, float half) {
        Vector3f middle = new Vector3f(leg.along).mul(distance).add(leg.from);
        Vector3f[] corners = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            float s = i == 0 || i == 3 ? -half : half;
            float u = i < 2 ? -half : half;
            corners[i] = new Vector3f(leg.side).mul(s).add(leg.up.x * u, leg.up.y * u, leg.up.z * u).add(middle);
        }
        return corners;
    }

    private static void quad(VertexConsumer out, PoseStack.Pose at, int colour, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        out.addVertex(at, a.x, a.y, a.z).setColor(colour);
        out.addVertex(at, b.x, b.y, b.z).setColor(colour);
        out.addVertex(at, c.x, c.y, c.z).setColor(colour);
        out.addVertex(at, d.x, d.y, d.z).setColor(colour);
    }

    /** The light that runs up the arms and into a crystal that sends, and becomes its beam. */
    private static void gather(Direction facing, PoseStack pose, MultiBufferSource buffers, float time, float pulse) {
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(facing.getRotation());
        pose.translate(0.0F, -0.5F, 0.0F);
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        PoseStack.Pose at = pose.last();
        float turn = time / PULSE_TICKS;
        VertexConsumer solid = buffers.getBuffer(BeamLight.BODY);
        for (int n = 0; n < ON_AN_ARM; n++) {
            float gone = Mth.frac(turn + (float) n / ON_AN_ARM);
            for (int k = 0; k < TAIL; k++) {
                float t = gone - k * TAIL_STEP;
                if (t < 0.0F) {
                    break;
                }
                // Up the outside of the arm, and then in to the middle of the block, where the beam starts.
                boolean arms = t < ON_ARM;
                float part = arms ? t / ON_ARM : (t - ON_ARM) / (1.0F - ON_ARM);
                float far = arms ? Mth.lerp(part, 2.46F, 1.59F) : Mth.lerp(part, 1.59F, 0.15F);
                float up = arms ? Mth.lerp(part, 4.05F, 6.36F) : Mth.lerp(part, 6.36F, 8.0F);
                float half = (0.2F + 0.12F * t) * (1.0F - 0.18F * k);
                float seen = Math.min(1.0F, 8.0F * t) * (k == 0 ? 1.0F : 0.6F - 0.13F * k);
                for (int arm = 0; arm < 4; arm++) {
                    speck(solid, at, arm * Mth.HALF_PI, far, up, half, argb(k == 0 ? WHITE : CORE, seen));
                }
            }
        }
        VertexConsumer glow = buffers.getBuffer(BeamLight.GLOW);
        for (int n = 0; n < RINGS; n++) {
            float t = Mth.frac(turn + (float) n / RINGS);
            ring(glow, at, 3.4F - 2.3F * t, CRYSTAL_UP + 0.9F * t, argb(CRYSTAL, 0.75F * Mth.sin(Mth.PI * t)));
        }
        shell(glow, at, CRYSTAL_SIZE * 1.35F, argb(CRYSTAL, 0.3F + 0.2F * pulse));
        shell(glow, at, CRYSTAL_SIZE * (1.75F + 0.25F * pulse), argb(CRYSTAL, 0.12F + 0.1F * pulse));
        pose.popPose();
    }

    /** A small block of light, turned as the arm it runs up. */
    private static void speck(VertexConsumer out, PoseStack.Pose at, float angle, float far, float up, float half, int colour) {
        Vector3f away = new Vector3f(Mth.cos(angle), 0.0F, Mth.sin(angle));
        Vector3f along = new Vector3f(-away.z, 0.0F, away.x);
        Leg leg = new Leg(new Vector3f(away).mul(far).add(0.0F, up, 0.0F), along, away, new Vector3f(0.0F, 1.0F, 0.0F), 0.0F);
        bar(out, at, leg, -half, half, half, colour, true, true);
    }

    /** A flat band round the crystal, seen from inside and outside. */
    private static void ring(VertexConsumer out, PoseStack.Pose at, float far, float up, int colour) {
        for (int i = 0; i < RING_SIDES; i++) {
            float a = i * Mth.TWO_PI / RING_SIDES;
            float b = (i + 1) * Mth.TWO_PI / RING_SIDES;
            Vector3f low = new Vector3f(Mth.cos(a) * far, up - RING_HALF, Mth.sin(a) * far);
            Vector3f lowNext = new Vector3f(Mth.cos(b) * far, up - RING_HALF, Mth.sin(b) * far);
            Vector3f high = new Vector3f(low).add(0.0F, 2.0F * RING_HALF, 0.0F);
            Vector3f highNext = new Vector3f(lowNext).add(0.0F, 2.0F * RING_HALF, 0.0F);
            quad(out, at, colour, low, high, highNext, lowNext);
            quad(out, at, colour, lowNext, highNext, high, low);
        }
    }

    /** The crystal's own shape, larger and clear. */
    private static void shell(VertexConsumer out, PoseStack.Pose at, float size, int colour) {
        for (int end = -1; end <= 1; end += 2) {
            Vector3f tip = new Vector3f(0.0F, CRYSTAL_UP + end * 1.5F * size, 0.0F);
            for (int i = 0; i < 4; i++) {
                float a = i * Mth.HALF_PI;
                float b = a + end * Mth.HALF_PI;
                Vector3f first = new Vector3f(Mth.cos(a) * size, CRYSTAL_UP, Mth.sin(a) * size);
                Vector3f next = new Vector3f(Mth.cos(b) * size, CRYSTAL_UP, Mth.sin(b) * size);
                // Seen from outside only, so the far side does not shine through. Three corners, the last one twice.
                quad(out, at, colour, first, tip, next, next);
            }
        }
    }

    /** A soft round glow that always turns to the player: strongest in the middle, nothing at its rim. */
    private static void glow(VertexConsumer out, PoseStack pose, Vector3f middle, int rgb, float strong) {
        pose.pushPose();
        pose.translate(middle.x, middle.y, middle.z);
        pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        PoseStack.Pose at = pose.last();
        float[] rings = {0.0F, 0.25F, 0.6F, 1.0F};
        float[] light = {1.0F, 0.45F, 0.24F, 0.0F};
        for (int ring = 0; ring < 3; ring++) {
            float in = rings[ring] * GLOW;
            float wide = rings[ring + 1] * GLOW;
            int inside = argb(rgb, light[ring] * strong);
            int outside = argb(rgb, light[ring + 1] * strong);
            for (int i = 0; i < GLOW_SIDES; i++) {
                float a = i * Mth.TWO_PI / GLOW_SIDES;
                float b = (i + 1) * Mth.TWO_PI / GLOW_SIDES;
                out.addVertex(at, Mth.cos(a) * in, Mth.sin(a) * in, 0).setColor(inside);
                out.addVertex(at, Mth.cos(a) * wide, Mth.sin(a) * wide, 0).setColor(outside);
                out.addVertex(at, Mth.cos(b) * wide, Mth.sin(b) * wide, 0).setColor(outside);
                out.addVertex(at, Mth.cos(b) * in, Mth.sin(b) * in, 0).setColor(inside);
            }
        }
        pose.popPose();
    }

    /** Its beams are seen when the link itself is not. */
    @Override
    public boolean shouldRenderOffScreen(BeamLinkBlockEntity link) {
        return !link.targets().isEmpty();
    }

    @Override
    public int getViewDistance() {
        return 160;
    }

    @Override
    public AABB getRenderBoundingBox(BeamLinkBlockEntity link) {
        AABB box = new AABB(link.getBlockPos());
        for (BlockPos target : link.targets()) {
            box = box.minmax(new AABB(target));
        }
        return box;
    }
}
