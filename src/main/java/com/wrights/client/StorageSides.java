package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.wrights.logistics.ChestRole;
import com.wrights.logistics.MachineAccess;
import com.wrights.logistics.SideClicks;
import com.wrights.logistics.SideTag;
import com.wrights.logistics.StorageEdits;
import com.wrights.network.StoragePayloads;

/**
 * A block with sides, as a furnace has, under the Storage tool: which side is looked at, what a click there does, and the
 * light on the sides its tags use, each in the colour of its role. A chest is the same all round and has none of this.
 */
final class StorageSides {
    /** The sides of every tagged block within this many blocks are lit. */
    private static final double NEAR = 24.0D;

    /**
     * The block looked at.
     *
     * @param face    the side looked at
     * @param machine a machine wrights know
     * @param open    whether anything goes in or out at that side
     * @param tags    the block's tags; a Storage tag for all of it is left out, since another role takes its place
     * @param several its tags are for its sides, and not one for the whole block
     */
    record Aim(BlockPos pos, Direction face, boolean machine, boolean open, List<SideTag> tags, boolean several) {
        /** What a right-click does with this role picked, or null when it is not about a side: no role, Storage, or Machine on a block that is none. */
        @Nullable
        SideClicks.Step use(@Nullable ChestRole role) {
            return role == null || role == ChestRole.STORAGE || role == ChestRole.MACHINE && !machine ? null : SideClicks.use(tags, role, face, machine, open);
        }

        SideClicks.Step attack(@Nullable ChestRole role) {
            return SideClicks.attack(tags, role, face, machine, open);
        }

        /** The number a player knows the tag by. */
        int number(int id) {
            return SideTag.number(tags, id);
        }

        @Nullable
        SideTag tag(int id) {
            return tags.stream().filter(tag -> tag.id() == id).findFirst().orElse(null);
        }
    }

    private StorageSides() {
    }

    /** The block at {@code pos} when it has sides and is the one looked at, else null. */
    @Nullable
    static Aim aim(Minecraft minecraft, BlockPos pos) {
        Level level = minecraft.level;
        if (level == null || !(minecraft.hitResult instanceof BlockHitResult hit) || !hit.getBlockPos().equals(pos) || !MachineAccess.sided(level, pos)) {
            return null;
        }
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        return new Aim(pos.immutable(), hit.getDirection(), MachineAccess.known(level, pos), MachineAccess.open(level, pos, hit.getDirection()),
                tag == null || tag.role() == ChestRole.STORAGE ? List.of() : tag.tags(), tag != null && tag.sided());
    }

    static Component names(Level level, BlockPos pos, int sides) {
        return StorageEdits.sideNames(level.getBlockState(pos), sides);
    }

    private static Component role(ChestRole role) {
        return Component.translatable(StorageTool.nameKey(role));
    }

    /** "2 Keep filled (left)", in the colour of the role. */
    static Component title(Level level, BlockPos pos, SideTag tag, int number) {
        return Component.translatable("hud.wrights.side_rule", number, role(tag.role()), names(level, pos, tag.sides())).withColor(StorageTool.color(tag.role()) & 0xFFFFFF);
    }

    /** Lights the sides that tags use while the Storage tool is out, and marks the side a click is for. */
    static void draw(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        Level level = minecraft.level;
        if (level != null && RouteAim.active()) {
            chosen(pose, buffers, camera, level);
        }
        if (level == null || !StorageTool.active() || !StorageTool.usable()) {
            return;
        }
        List<StoragePayloads.TagView> lit = new ArrayList<>();
        for (StoragePayloads.TagView tag : StorageTool.tags()) {
            if ((tag.sided() || tag.role() == ChestRole.MACHINE) && tag.pos().getCenter().distanceToSqr(camera) <= NEAR * NEAR && level.isLoaded(tag.pos())) {
                lit.add(tag);
            }
        }
        BlockPos looked = StorageTool.aimed(minecraft);
        Aim aim = looked == null || StorageTool.fixedRole(level, looked) != null ? null : aim(minecraft, looked);
        if (lit.isEmpty() && aim == null) {
            return;
        }
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        for (StoragePayloads.TagView tag : lit) {
            for (Direction side : Direction.values()) {
                List<SideTag> here = tag.tags().stream().filter(one -> one.on(side)).toList();
                for (int i = 0; i < here.size(); i++) {
                    // Several tags on one side share it, a stripe each.
                    face(pose, quads, camera, tag.pos(), side, i / (float) here.size(), (i + 1) / (float) here.size(), 0x70000000 | StorageTool.color(here.get(i).role()) & 0xFFFFFF);
                }
            }
        }
        if (aim != null) {
            // The side looked at, over whatever colours it has.
            face(pose, quads, camera, aim.pos(), aim.face(), 0F, 1F, 0x38FFFFFF);
        }
        buffers.endBatch(RenderType.debugQuads());
        VertexConsumer lines = buffers.getBuffer(OreRenderType.LINES);
        for (StoragePayloads.TagView tag : lit) {
            if (!tag.sided()) {
                continue;
            }
            for (SideTag one : tag.tags()) {
                // The bottom of a furnace on the floor cannot be seen, so its edge shows through the block.
                edges(pose, lines, camera, tag.pos(), one.sides(), StorageTool.color(one.role()), 0.5F, 0.02D);
            }
        }
        if (aim != null) {
            ChestRole role = StorageTool.pick().role();
            SideClicks.Step step = aim.use(role);
            edges(pose, lines, camera, aim.pos(), SideTag.bit(aim.face()), 0xFFFFFF, 1.0F, 0.06D);
            int sides = step == null || step.sides() == 0 ? SideTag.bit(aim.face()) : step.sides();
            edges(pose, lines, camera, aim.pos(), sides, step == null ? HoloStyle.TEXT : StorageTool.color(role), 1.0F, 0.0D);
        }
        buffers.endBatch(OreRenderType.LINES);
    }

    /** Lights the sides a route is to use, while they are chosen in the world. */
    private static void chosen(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Level level) {
        List<com.wrights.logistics.HaulRoute.End> ends = RouteAim.chosen().stream().filter(end -> end.pos().dimension().equals(level.dimension()) && level.isLoaded(end.pos().pos())).toList();
        if (ends.isEmpty()) {
            return;
        }
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        for (com.wrights.logistics.HaulRoute.End end : ends) {
            for (Direction side : Direction.values()) {
                if ((end.sides() & SideTag.bit(side)) != 0) {
                    face(pose, quads, camera, end.pos().pos(), side, 0F, 1F, 0x70000000 | HoloStyle.CYAN & 0xFFFFFF);
                }
            }
        }
        buffers.endBatch(RenderType.debugQuads());
        VertexConsumer lines = buffers.getBuffer(OreRenderType.LINES);
        ends.forEach(end -> edges(pose, lines, camera, end.pos().pos(), end.sides(), HoloStyle.CYAN, 1.0F, 0.0D));
        buffers.endBatch(OreRenderType.LINES);
    }

    private static Vec3 across(Direction side) {
        return side.getAxis().isVertical() ? new Vec3(1, 0, 0) : Vec3.atLowerCornerOf(side.getClockWise().getNormal());
    }

    private static Vec3 along(Direction side) {
        return side.getAxis().isVertical() ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
    }

    private static void face(PoseStack pose, VertexConsumer quads, Vec3 camera, BlockPos pos, Direction side, float from, float to, int color) {
        Vec3 middle = pos.getCenter().add(Vec3.atLowerCornerOf(side.getNormal()).scale(0.506D)).subtract(camera);
        Vec3 u = across(side);
        Vec3 v = along(side);
        double[][] corners = {{from, 0}, {from, 1}, {to, 1}, {to, 0}};
        for (double[] corner : corners) {
            Vec3 at = middle.add(u.scale(corner[0] - 0.5D)).add(v.scale(corner[1] - 0.5D));
            quads.addVertex(pose.last(), (float) at.x, (float) at.y, (float) at.z).setColor(color);
        }
    }

    private static void edges(PoseStack pose, VertexConsumer lines, Vec3 camera, BlockPos pos, int sides, int color, float alpha, double in) {
        for (Direction side : Direction.values()) {
            if ((sides & SideTag.bit(side)) == 0) {
                continue;
            }
            Vec3 middle = pos.getCenter().add(Vec3.atLowerCornerOf(side.getNormal()).scale(0.508D));
            Vec3 half = across(side).add(along(side)).scale(0.5D - in);
            half = new Vec3(Math.abs(half.x), Math.abs(half.y), Math.abs(half.z));
            SelectionRenderer.drawBox(pose, lines, new net.minecraft.world.phys.AABB(middle.subtract(half), middle.add(half)), camera, (color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F,
                    (color & 255) / 255F, alpha);
        }
    }
}
