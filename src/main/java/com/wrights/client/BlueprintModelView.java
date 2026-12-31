package com.wrights.client;

import com.wrights.platform.client.Draw;
import java.util.List;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import com.wrights.platform.client.Mesh;
import com.wrights.platform.client.Layers;
import com.wrights.platform.client.Paint;
import com.wrights.platform.client.Passing;
import com.wrights.platform.client.Scene;

public final class BlueprintModelView {
    /** Enough for every card that shows at once. */
    private static final int KEPT = 16;
    /** The meshes used last, newest first. */
    private static final java.util.ArrayDeque<Baked> BAKED = new java.util.ArrayDeque<>();

    private record Baked(List<WrightsClientState.Ghost> ghosts, Mesh mesh) {
    }

    private BlueprintModelView() {
    }

    public static void render(GuiGraphics graphics, int x, int y, int width, int height, List<WrightsClientState.Ghost> ghosts, int sizeX, int sizeY, int sizeZ, float yaw, float pitch) {
        render(graphics, x, y, width, height, ghosts, sizeX, sizeY, sizeZ, yaw, pitch, false, 0, 0, 0);
    }

    /**
     * @param showFrame when true, draws the AABB wireframe and a marker at the pivot block
     * @param pivotX pivot block coords relative to the preview origin (0..size-1)
     */
    public static void render(
            GuiGraphics graphics,
            int x,
            int y,
            int width,
            int height,
            List<WrightsClientState.Ghost> ghosts,
            int sizeX,
            int sizeY,
            int sizeZ,
            float yaw,
            float pitch,
            boolean showFrame,
            int pivotX,
            int pivotY,
            int pivotZ) {
        if (ghosts == null || ghosts.isEmpty() || width < 8 || height < 8) {
            return;
        }
        // Fit/center from the real ghost AABB so a stale or mismatched sizeX/Y/Z cannot shift
        // the mesh relative to the wireframe (one side clipped, opposite side empty).
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (WrightsClientState.Ghost ghost : ghosts) {
            minX = Math.min(minX, ghost.x());
            minY = Math.min(minY, ghost.y());
            minZ = Math.min(minZ, ghost.z());
            maxX = Math.max(maxX, ghost.x());
            maxY = Math.max(maxY, ghost.y());
            maxZ = Math.max(maxZ, ghost.z());
        }
        // Unit cubes occupy [min, max+1]; fall back to caller sizes only if needed.
        if (minX > maxX) {
            minX = 0;
            maxX = Math.max(0, sizeX - 1);
            minY = 0;
            maxY = Math.max(0, sizeY - 1);
            minZ = 0;
            maxZ = Math.max(0, sizeZ - 1);
        }
        float x0 = minX;
        float y0 = minY;
        float z0 = minZ;
        float x1 = maxX + 1.0F;
        float y1 = maxY + 1.0F;
        float z1 = maxZ + 1.0F;
        float cx = (x0 + x1) * 0.5F;
        float cy = (y0 + y1) * 0.5F;
        float cz = (z0 + z1) * 0.5F;
        float sx = Math.max(1.0F, x1 - x0);
        float sy = Math.max(1.0F, y1 - y0);
        float sz = Math.max(1.0F, z1 - z0);
        // Circumscribed sphere so corners stay inside the panel while spinning.
        float radius = 0.5F * (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        float span = Math.max(sx, Math.max(sy, sz));

        float scale = Math.min(width, height) * 0.48F / Math.max(0.5F, radius);
        // Always inside the blocks that are shown.
        int px = Math.max(minX, Math.min(maxX, pivotX));
        int py = Math.max(minY, Math.min(maxY, pivotY));
        int pz = Math.max(minZ, Math.min(maxZ, pivotZ));

        Draw.flush(graphics);
        WrightsUi.clip(graphics, x, y, x + width, y + height);
        Scene.draw(graphics, x, y, width, height, Scene.Light.MODEL, (pose, buffers) -> {
            pose.translate(x + width / 2.0D, y + height / 2.0D, Scene.near(250.0F));
            pose.scale(scale, -scale, scale);
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.translate(-cx, -cy, -cz);
            meshFor(ghosts).draw(pose);
            if (showFrame) {
                frame(pose, buffers, x0, y0, z0, x1, y1, z1, Math.max(0.012F, span * 0.004F), px + 0.5F, py + 0.5F, pz + 0.5F);
            }
        });
        graphics.disableScissor();
    }

    /**
     * Draws the blocks where the pose already is, one block per unit, without a box or scissor around them.
     * The mesh is only built again when {@code ghosts} is another list.
     */
    static void renderHere(PoseStack pose, List<WrightsClientState.Ghost> ghosts) {
        meshFor(ghosts).draw(pose);
    }

    /** Thin solid beams in the place of lines, which would drift: yellow round the blocks and blue at the anchor, as holograms in the world have them. */
    private static void frame(PoseStack pose, MultiBufferSource.BufferSource buffers, float x0, float y0, float z0, float x1, float y1, float z1, float thick, float mx, float my, float mz) {
        int place = com.wrights.WrightsClientConfig.placeEdgeRgb();
        beams(pose, buffers, x0, y0, z0, x1, y1, z1, thick, com.wrights.WrightsClientConfig.channel(place, 16), com.wrights.WrightsClientConfig.channel(place, 8),
                com.wrights.WrightsClientConfig.channel(place, 0), 0.85F);
        // Fixed pin size — must not track mesh span / Ctrl+scroll yaw.
        float arm = 0.85F;
        float pin = 0.55F;
        float pinThick = Math.max(thick, 0.02F);
        float ar = WrightsUi.anchorR();
        float ag = WrightsUi.anchorG();
        float ab = WrightsUi.anchorB();
        beams(pose, buffers, mx - arm, my, mz, mx + arm, my, mz, pinThick, ar, ag, ab, 1.0F);
        beams(pose, buffers, mx, my - arm, mz, mx, my + arm, mz, pinThick, ar, ag, ab, 1.0F);
        beams(pose, buffers, mx, my, mz - arm, mx, my, mz + arm, pinThick, ar, ag, ab, 1.0F);
        // Wire cube only in the menu — solid fill is reserved for the world look/anchor tweak glow.
        beams(pose, buffers, mx - pin, my - pin, mz - pin, mx + pin, my + pin, mz + pin, pinThick, ar, ag, ab, 1.0F);
    }

    /** Twelve AABB edges as thin beams, or a single segment when only one edge is passed. */
    private static void beams(PoseStack pose, MultiBufferSource.BufferSource buffers, float x0, float y0, float z0, float x1, float y1, float z1, float thick, float red, float green, float blue, float alpha) {
        // Full box when all three axes span; otherwise one beam between the two points.
        boolean box = Math.abs(x1 - x0) > 1.0E-4F && Math.abs(y1 - y0) > 1.0E-4F && Math.abs(z1 - z0) > 1.0E-4F;
        PoseStack.Pose at = pose.last();
        VertexConsumer out = buffers.getBuffer(Layers.QUADS);
        if (box) {
            beam(out, at, x0, y0, z0, x1, y0, z0, thick, red, green, blue, alpha);
            beam(out, at, x1, y0, z0, x1, y0, z1, thick, red, green, blue, alpha);
            beam(out, at, x1, y0, z1, x0, y0, z1, thick, red, green, blue, alpha);
            beam(out, at, x0, y0, z1, x0, y0, z0, thick, red, green, blue, alpha);
            beam(out, at, x0, y1, z0, x1, y1, z0, thick, red, green, blue, alpha);
            beam(out, at, x1, y1, z0, x1, y1, z1, thick, red, green, blue, alpha);
            beam(out, at, x1, y1, z1, x0, y1, z1, thick, red, green, blue, alpha);
            beam(out, at, x0, y1, z1, x0, y1, z0, thick, red, green, blue, alpha);
            beam(out, at, x0, y0, z0, x0, y1, z0, thick, red, green, blue, alpha);
            beam(out, at, x1, y0, z0, x1, y1, z0, thick, red, green, blue, alpha);
            beam(out, at, x1, y0, z1, x1, y1, z1, thick, red, green, blue, alpha);
            beam(out, at, x0, y0, z1, x0, y1, z1, thick, red, green, blue, alpha);
        } else {
            beam(out, at, x0, y0, z0, x1, y1, z1, thick, red, green, blue, alpha);
        }
        buffers.endBatch(Layers.QUADS);
    }

    /** Thin rectangular beam from A to B in local block space. */
    private static void beam(
            VertexConsumer buffer,
            PoseStack.Pose at,
            float ax,
            float ay,
            float az,
            float bx,
            float by,
            float bz,
            float thick,
            float red,
            float green,
            float blue,
            float alpha) {
        float dx = bx - ax;
        float dy = by - ay;
        float dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-4F) {
            return;
        }
        dx /= len;
        dy /= len;
        dz /= len;
        // Pick a helper axis that is not parallel to the edge (Y fails for verticals).
        float hx;
        float hy;
        float hz;
        if (Math.abs(dy) < 0.9F) {
            hx = 0.0F;
            hy = 1.0F;
            hz = 0.0F;
        } else {
            hx = 1.0F;
            hy = 0.0F;
            hz = 0.0F;
        }
        // Perpendicular pair for the beam cross-section.
        float px = hy * dz - hz * dy;
        float py = hz * dx - hx * dz;
        float pz = hx * dy - hy * dx;
        float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (pl < 1.0E-4F) {
            return;
        }
        px = px / pl * thick * 0.5F;
        py = py / pl * thick * 0.5F;
        pz = pz / pl * thick * 0.5F;
        float qx = dy * pz - dz * py;
        float qy = dz * px - dx * pz;
        float qz = dx * py - dy * px;
        // 8 corners of the beam prism.
        float x00 = ax - px - qx;
        float y00 = ay - py - qy;
        float z00 = az - pz - qz;
        float x01 = ax - px + qx;
        float y01 = ay - py + qy;
        float z01 = az - pz + qz;
        float x10 = ax + px - qx;
        float y10 = ay + py - qy;
        float z10 = az + pz - qz;
        float x11 = ax + px + qx;
        float y11 = ay + py + qy;
        float z11 = az + pz + qz;
        float X00 = bx - px - qx;
        float Y00 = by - py - qy;
        float Z00 = bz - pz - qz;
        float X01 = bx - px + qx;
        float Y01 = by - py + qy;
        float Z01 = bz - pz + qz;
        float X10 = bx + px - qx;
        float Y10 = by + py - qy;
        float Z10 = bz + pz - qz;
        float X11 = bx + px + qx;
        float Y11 = by + py + qy;
        float Z11 = bz + pz + qz;
        coloredQuad(buffer, at, x00, y00, z00, x10, y10, z10, X10, Y10, Z10, X00, Y00, Z00, red, green, blue, alpha);
        coloredQuad(buffer, at, x01, y01, z01, X01, Y01, Z01, X11, Y11, Z11, x11, y11, z11, red, green, blue, alpha);
        coloredQuad(buffer, at, x00, y00, z00, X00, Y00, Z00, X01, Y01, Z01, x01, y01, z01, red, green, blue, alpha);
        coloredQuad(buffer, at, x10, y10, z10, x11, y11, z11, X11, Y11, Z11, X10, Y10, Z10, red, green, blue, alpha);
        coloredQuad(buffer, at, x00, y00, z00, x01, y01, z01, x11, y11, z11, x10, y10, z10, red, green, blue, alpha);
        coloredQuad(buffer, at, X00, Y00, Z00, X10, Y10, Z10, X11, Y11, Z11, X01, Y01, Z01, red, green, blue, alpha);
    }

    private static void coloredQuad(
            VertexConsumer buffer,
            PoseStack.Pose at,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float red, float green, float blue, float alpha) {
        buffer.addVertex(at, x0, y0, z0).setColor(red, green, blue, alpha);
        buffer.addVertex(at, x1, y1, z1).setColor(red, green, blue, alpha);
        buffer.addVertex(at, x2, y2, z2).setColor(red, green, blue, alpha);
        buffer.addVertex(at, x3, y3, z3).setColor(red, green, blue, alpha);
    }

    /** Every block stays on its real coordinate. The mesh is built once so turning it stays cheap. */
    private static Mesh meshFor(List<WrightsClientState.Ghost> ghosts) {
        for (Baked baked : BAKED) {
            if (baked.ghosts == ghosts) {
                BAKED.remove(baked);
                BAKED.addFirst(baked);
                return baked.mesh;
            }
        }
        BAKED.addFirst(new Baked(ghosts, build(ghosts)));
        while (BAKED.size() > KEPT) {
            BAKED.removeLast().mesh.close();
        }
        return BAKED.getFirst().mesh;
    }

    /** Water and lava have no block model, so the preview draws the fluid texture as a cube. */
    static void renderFluid(PoseStack pose, MultiBufferSource buffer, BlockState state) {
        FluidState fluid = state.getFluidState();
        if (fluid.isEmpty()) {
            return;
        }
        Paint.Fluid look = Paint.fluid(fluid);
        if (look == null) {
            return;
        }
        TextureAtlasSprite sprite = look.picture();
        int tint = look.tint();
        int alpha = state.is(Blocks.WATER) ? 170 : (tint >>> 24) == 0 ? 255 : (tint >>> 24);
        int red = (tint >> 16) & 255;
        int green = (tint >> 8) & 255;
        int blue = tint & 255;
        float top = state.is(Blocks.LAVA) ? 1.0F : 0.9F;
        VertexConsumer consumer = buffer.getBuffer(Layers.CLEAR_BLOCKS);
        Matrix4f matrix = pose.last().pose();
        float u0 = sprite.getU(0.0F);
        float u1 = sprite.getU(1.0F);
        float v0 = sprite.getV(0.0F);
        float v1 = sprite.getV(1.0F);
        quad(consumer, matrix, 0, top, 1, 1, top, 1, 1, top, 0, 0, top, 0, u0, v0, u1, v1, red, green, blue, alpha, 0, 1, 0);
        quad(consumer, matrix, 0, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, u0, v0, u1, v1, red, green, blue, alpha, 0, -1, 0);
        quad(consumer, matrix, 0, 0, 1, 0, top, 1, 1, top, 1, 1, 0, 1, u0, v0, u1, v1, red, green, blue, alpha, 0, 0, 1);
        quad(consumer, matrix, 1, 0, 0, 1, top, 0, 0, top, 0, 0, 0, 0, u0, v0, u1, v1, red, green, blue, alpha, 0, 0, -1);
        quad(consumer, matrix, 1, 0, 1, 1, top, 1, 1, top, 0, 1, 0, 0, u0, v0, u1, v1, red, green, blue, alpha, 1, 0, 0);
        quad(consumer, matrix, 0, 0, 0, 0, top, 0, 0, top, 1, 0, 0, 1, u0, v0, u1, v1, red, green, blue, alpha, -1, 0, 0);
    }

    private static void quad(VertexConsumer consumer, Matrix4f matrix,
            float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3,
            float u0, float v0, float u1, float v1, int red, int green, int blue, int alpha, float nx, float ny, float nz) {
        vertex(consumer, matrix, x0, y0, z0, u0, v1, red, green, blue, alpha, nx, ny, nz);
        vertex(consumer, matrix, x1, y1, z1, u0, v0, red, green, blue, alpha, nx, ny, nz);
        vertex(consumer, matrix, x2, y2, z2, u1, v0, red, green, blue, alpha, nx, ny, nz);
        vertex(consumer, matrix, x3, y3, z3, u1, v1, red, green, blue, alpha, nx, ny, nz);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, float x, float y, float z,
            float u, float v, int red, int green, int blue, int alpha, float nx, float ny, float nz) {
        consumer.addVertex(matrix, x, y, z)
                .setColor(red, green, blue, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(nx, ny, nz);
    }

    private static Mesh build(List<WrightsClientState.Ghost> ghosts) {
        return Mesh.of(buffers -> {
            PoseStack pose = new PoseStack();
            for (WrightsClientState.Ghost ghost : ghosts) {
                BlockState state = Block.stateById(ghost.stateId());
                if (state.isAir()) {
                    continue;
                }
                float alpha = ghost.a() <= 0.0F ? 1.0F : Math.min(1.0F, ghost.a());
                MultiBufferSource output = buffers;
                if (alpha < 0.996F || ghost.r() < 0.996F || ghost.g() < 0.996F || ghost.b() < 0.996F) {
                    output = type -> new TintConsumer(buffers.getBuffer(alpha < 0.996F ? Layers.faded(type) : type), Math.round(alpha * 255.0F), ghost.r(), ghost.g(), ghost.b());
                }
                pose.pushPose();
                pose.translate(ghost.x(), ghost.y(), ghost.z());
                if (state.getBlock() instanceof LiquidBlock) {
                    renderFluid(pose, output, state);
                } else if (state.getRenderShape() != RenderShape.INVISIBLE) {
                    Paint.block(state, pose, output, LightTexture.FULL_BRIGHT);
                }
                pose.popPose();
            }
        });
    }

    /** Multiplies baked vertex color by the ghost tint and forces a packed alpha. */
    private static final class TintConsumer extends Passing {
        private final int alpha;
        private final float redMul;
        private final float greenMul;
        private final float blueMul;

        private TintConsumer(VertexConsumer out, int alpha, float redMul, float greenMul, float blueMul) {
            super(out);
            this.alpha = alpha;
            this.redMul = redMul;
            this.greenMul = greenMul;
            this.blueMul = blueMul;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int ignored) {
            return super.setColor(Math.min(255, Math.round(red * redMul)), Math.min(255, Math.round(green * greenMul)), Math.min(255, Math.round(blue * blueMul)), alpha);
        }
    }
}
