package com.wrights.client;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import com.wrights.block.ModBlocks;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamMode;

/**
 * The beams of a Send Beam Link: a thin blue line to each Receive link it is joined to. While power goes through one, pulses of
 * light run along it from the Send link to the Receive link. One that carries nothing is not drawn, but for a player who holds a
 * Beam Link, who sees it faintly and so can tell what is joined to what. Only the Send link draws, and only when one of its beams
 * is in view.
 */
public class BeamLinkRenderer implements BlockEntityRenderer<BeamLinkBlockEntity> {
    private static final int BLUE = 0x3FA8FF;
    private static final int WHITE = 0xE2F6FF;
    /** Half the width of the glow and of its bright middle, in blocks. */
    private static final float WIDE = 0.045F;
    private static final float THIN = 0.014F;
    /** Blocks from one pulse to the next, and blocks a pulse runs in a tick. */
    private static final float PULSE_APART = 4.0F;
    private static final float PULSE_SPEED = 0.35F;
    /** Blocks one piece of a beam is long: short enough for the pulses to show. */
    private static final float PIECE = 0.5F;
    /** A beam is never drawn in more pieces than this. */
    private static final int MOST_PIECES = 160;

    public BeamLinkRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BeamLinkBlockEntity link, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = link.getLevel();
        if (level == null || link.mode() != BeamMode.SEND || link.targets().isEmpty()) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        boolean holds = player != null && (player.getMainHandItem().is(ModBlocks.BEAM_LINK_ITEM.get()) || player.getOffhandItem().is(ModBlocks.BEAM_LINK_ITEM.get()));
        BlockPos pos = link.getBlockPos();
        Vector3f from = tip(link.facing());
        float time = level.getGameTime() + partialTick;
        VertexConsumer out = null;
        for (BlockPos target : link.targets()) {
            boolean live = link.live(target);
            if (!live && !holds) {
                continue;
            }
            BlockState there = level.getBlockState(target);
            Vector3f to = there.getBlock() instanceof BeamLinkBlock ? tip(there.getValue(BeamLinkBlock.FACING)) : new Vector3f(0.5F, 0.5F, 0.5F);
            to.add(target.getX() - pos.getX(), target.getY() - pos.getY(), target.getZ() - pos.getZ());
            if (out == null) {
                out = buffers.getBuffer(RenderType.lightning());
            }
            if (live) {
                beam(out, pose, from, to, WIDE, BLUE, 0.30F, 0.55F, time);
                beam(out, pose, from, to, THIN, WHITE, 0.45F, 0.55F, time);
            } else {
                beam(out, pose, from, to, THIN, BLUE, 0.22F, 0.0F, time);
            }
        }
    }

    /** Where a link's tip is in its block. */
    private static Vector3f tip(Direction facing) {
        float out = BeamLinkBlock.TIP - 0.5F;
        return new Vector3f(0.5F + facing.getStepX() * out, 0.5F + facing.getStepY() * out, 0.5F + facing.getStepZ() * out);
    }

    /**
     * One beam as two crossed strips, seen from both sides, in short pieces.
     *
     * @param still how strong it is all along
     * @param pulse how much stronger it is in the middle of a pulse
     */
    private static void beam(VertexConsumer out, PoseStack pose, Vector3f from, Vector3f to, float half, int rgb, float still, float pulse, float time) {
        Vector3f along = new Vector3f(to).sub(from);
        float length = along.length();
        if (length < 0.01F) {
            return;
        }
        along.div(length);
        // Two directions across the beam.
        Vector3f across = Math.abs(along.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f side = new Vector3f(along).cross(across).normalize();
        Vector3f up = new Vector3f(side).cross(along).normalize();
        int pieces = Mth.clamp(Mth.ceil(length / PIECE), 1, MOST_PIECES);
        var at = pose.last();
        for (int turn = 0; turn < 2; turn++) {
            Vector3f wide = turn == 0 ? side : up;
            float wx = wide.x * half;
            float wy = wide.y * half;
            float wz = wide.z * half;
            for (int piece = 0; piece < pieces; piece++) {
                float a = length * piece / pieces;
                float b = length * (piece + 1) / pieces;
                int ca = colour(rgb, still, pulse, a, time);
                int cb = colour(rgb, still, pulse, b, time);
                float ax = from.x + along.x * a;
                float ay = from.y + along.y * a;
                float az = from.z + along.z * a;
                float bx = from.x + along.x * b;
                float by = from.y + along.y * b;
                float bz = from.z + along.z * b;
                out.addVertex(at, ax - wx, ay - wy, az - wz).setColor(ca);
                out.addVertex(at, bx - wx, by - wy, bz - wz).setColor(cb);
                out.addVertex(at, bx + wx, by + wy, bz + wz).setColor(cb);
                out.addVertex(at, ax + wx, ay + wy, az + wz).setColor(ca);
                // And its back.
                out.addVertex(at, ax + wx, ay + wy, az + wz).setColor(ca);
                out.addVertex(at, bx + wx, by + wy, bz + wz).setColor(cb);
                out.addVertex(at, bx - wx, by - wy, bz - wz).setColor(cb);
                out.addVertex(at, ax - wx, ay - wy, az - wz).setColor(ca);
            }
        }
    }

    /** The colour of a beam {@code along} blocks from its start: pulses run away from the Send link. */
    private static int colour(int rgb, float still, float pulse, float along, float time) {
        float wave = 0.0F;
        if (pulse > 0.0F) {
            float where = (along - time * PULSE_SPEED) / PULSE_APART;
            float inPulse = 0.5F + 0.5F * Mth.cos((where - Mth.floor(where)) * Mth.TWO_PI);
            wave = pulse * inPulse * inPulse * inPulse;
        }
        return Math.round(255.0F * Mth.clamp(still + wave, 0.0F, 1.0F)) << 24 | rgb;
    }

    /** Its beams are seen when the link itself is not. */
    @Override
    public boolean shouldRenderOffScreen(BeamLinkBlockEntity link) {
        return link.mode() == BeamMode.SEND && !link.targets().isEmpty();
    }

    @Override
    public int getViewDistance() {
        return 160;
    }

    @Override
    public AABB getRenderBoundingBox(BeamLinkBlockEntity link) {
        AABB box = new AABB(link.getBlockPos());
        if (link.mode() == BeamMode.SEND) {
            for (BlockPos target : link.targets()) {
                box = box.minmax(new AABB(target));
            }
        }
        return box;
    }
}
